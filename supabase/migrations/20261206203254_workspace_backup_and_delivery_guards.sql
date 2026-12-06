create or replace function public.zero_join(invitation uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  entry zero_private.invites;
begin
  perform pg_advisory_xact_lock(20817, 5);
  select i.* into entry
    from zero_private.invites i
    join auth.users u on lower(u.email) = i.email
    where i.token = invitation and u.id = viewer and i.expires_at > now();
  if not found or (entry.accepted_by is not null and entry.accepted_by <> viewer) then
    raise exception 'zero_invitation';
  end if;
  if not exists(
    select from zero_private.projects p
    join zero_private.records r on (r.scope, r.kind, r.id) = (p.storage_scope, 'tasks', p.root_task)
    where p.id = entry.project and not coalesce((r.body->>'isDeleted')::boolean, false)
  ) then
    raise exception 'zero_invitation';
  end if;
  if entry.accepted_by = viewer then
    if exists(select from zero_private.members where project = entry.project and person = viewer) then
      return entry.project;
    end if;
    raise exception 'zero_invitation';
  end if;
  insert into zero_private.members(project, person, role)
    values (entry.project, viewer, entry.role)
    on conflict(project, person) do nothing;
  if exists(select a.task from zero_private.task_access(viewer) a group by a.task having count(*) > 1) then
    raise exception 'zero_conflict';
  end if;
  update zero_private.invites set accepted_by = viewer where token = invitation;
  perform zero_private.bump(entry.project);
  return entry.project;
end $$;

create or replace function zero_private.write_comment(viewer uuid, item jsonb) returns void
language plpgsql set search_path = '' as $$
declare
  ident text := item->>'id';
  previous jsonb := nullif(item->'before', 'null');
  edited jsonb := nullif(item->'after', 'null');
  task_id text := edited->>'taskId';
  storage uuid;
  owner uuid;
  permitted uuid[];
  current_row jsonb;
  merged jsonb;
begin
  if task_id is null then
    select r.scope, r.body->>'taskId', r.body
      into storage, task_id, current_row
      from zero_private.records r
      join zero_private.task_access(viewer) a on a.store = r.scope and a.task = r.body->>'taskId'
      where r.kind = 'taskComments' and r.id = ident;
    if task_id is null then return; end if;
  end if;

  select a.store, a.owner_id, a.grants
    into storage, owner, permitted
    from zero_private.task_access(viewer) a
    where a.task = task_id;

  if storage is null then raise exception 'zero_scope'; end if;
  -- Older clients can omit shared activity when restoring a personal backup.
  -- Explicit user deletes are represented by isDeleted, never a missing record.
  if edited is null and cardinality(permitted) > 0 then return; end if;
  if owner <> viewer and not zero_private.task_can_edit(viewer, task_id) then
    if previous is not null or edited is null or coalesce((edited->>'isDeleted')::boolean, false) then
      raise exception 'zero_access';
    end if;
  end if;

  select r.body into current_row
    from zero_private.records r
    where (r.scope, r.kind, r.id) = (storage, 'taskComments', ident);

  merged := zero_private.merge_record(previous, edited, current_row);
  if merged is distinct from current_row then
    perform zero_private.save_record(storage, 'taskComments', ident, merged);
    perform zero_private.bump(g) from unnest(permitted) g where g <> storage;
  end if;
end $$;

create or replace function public.zero_calendar_feed(rotate boolean default false) returns text
language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  feed_token text;
begin
  if not rotate then
    select f.token into feed_token from zero_private.calendar_feeds f where f.person = viewer;
    if feed_token is not null then return feed_token; end if;
  end if;
  feed_token := encode(extensions.gen_random_bytes(32), 'hex');
  insert into zero_private.calendar_feeds(person, token, created_at)
    values (viewer, feed_token, now())
    on conflict (person) do update set
      token = case when rotate then excluded.token else calendar_feeds.token end,
      created_at = case when rotate then excluded.created_at else calendar_feeds.created_at end
    returning token into feed_token;
  return feed_token;
end $$;

create or replace function public.zero_internal_calendar_feed(feed_token text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  feed_owner uuid;
  tasks_json jsonb;
  events_json jsonb;
begin
  select f.person into feed_owner from zero_private.calendar_feeds f where f.token = trim(feed_token);
  if feed_owner is null then return null; end if;

  with visible as materialized (select * from zero_private.task_access(feed_owner))
  select coalesce(jsonb_agg(
    case when a.store = feed_owner then r.body else zero_private.shared_fields(r.body) || coalesce(o.body, '{}') end
  ), '[]'::jsonb) into tasks_json
  from visible a
  join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
  left join zero_private.records o on a.store <> feed_owner and (o.scope, o.kind, o.id) = (feed_owner, 'overlay:' || a.store::text, a.task)
  where not coalesce((r.body->>'isDeleted')::boolean, false)
    and not coalesce((r.body->>'isCompleted')::boolean, false);

  select coalesce(jsonb_agg(r.body), '[]'::jsonb) into events_json
  from zero_private.records r
  where r.scope = feed_owner and r.kind = 'calendarEvents'
    and not coalesce((r.body->>'isDeleted')::boolean, false);

  return jsonb_build_object('tasks', tasks_json, 'calendarEvents', events_json);
end $$;

create or replace function zero_private.valid_push_endpoint(endpoint text) returns boolean
language sql immutable strict set search_path = '' as $$
  select length(endpoint) <= 4096
    and endpoint !~ '[[:space:][:cntrl:]#\\]'
    and endpoint ~* '^https://(fcm\.googleapis\.com|updates\.push\.services\.mozilla\.com|([a-z0-9-]+\.)+push\.apple\.com|([a-z0-9-]+\.)+notify\.windows\.com)(:443)?/[^/].*$'
$$;
revoke all on function zero_private.valid_push_endpoint(text) from public, anon, authenticated;

-- Existing registrations predate the device-side account check. They become
-- eligible only after the new client explicitly registers the current device.
alter table zero_private.push_subscriptions add column account_bound boolean not null default false;

create function zero_private.register_push(
  sub_endpoint text,
  sub_p256dh text,
  sub_auth text,
  sub_user_agent text,
  bound boolean
) returns boolean
language plpgsql set search_path = '' as $$
declare viewer uuid := zero_private.caller();
begin
  if not coalesce(zero_private.valid_push_endpoint(sub_endpoint), false) or coalesce(trim(sub_p256dh), '') = '' or coalesce(trim(sub_auth), '') = '' then
    raise exception 'zero_invalid';
  end if;
  insert into zero_private.push_subscriptions(person, endpoint, p256dh, auth, user_agent, account_bound, updated_at)
    values (viewer, trim(sub_endpoint), trim(sub_p256dh), trim(sub_auth), left(coalesce(sub_user_agent, ''), 240), bound, now())
    on conflict (endpoint) do update set
      person = viewer,
      p256dh = excluded.p256dh,
      auth = excluded.auth,
      user_agent = excluded.user_agent,
      account_bound = excluded.account_bound,
      updated_at = now();
  return true;
end $$;
revoke all on function zero_private.register_push(text,text,text,text,boolean) from public, anon, authenticated;

create or replace function public.zero_register_push(sub_endpoint text, sub_p256dh text, sub_auth text, sub_user_agent text default '')
returns boolean language sql security definer set search_path = '' as $$
  select zero_private.register_push(sub_endpoint,sub_p256dh,sub_auth,sub_user_agent,false)
$$;

create function public.zero_register_bound_push(sub_endpoint text, sub_p256dh text, sub_auth text, sub_user_agent text default '')
returns boolean language sql security definer set search_path = '' as $$
  select zero_private.register_push(sub_endpoint,sub_p256dh,sub_auth,sub_user_agent,true)
$$;
revoke all on function public.zero_register_bound_push(text,text,text,text) from public, anon;
grant execute on function public.zero_register_bound_push(text,text,text,text) to authenticated;

create or replace function public.zero_internal_due_pushes(window_minutes integer default 5) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  now_ms bigint := (extract(epoch from now()) * 1000)::bigint;
  low_ms bigint := now_ms - greatest(1, window_minutes) * 60000;
  high_ms bigint := now_ms + 60000;
  items jsonb;
begin
  with targets as (
    select distinct person from zero_private.push_subscriptions where account_bound
  ),
  due_tasks as (
    select
      t.person,
      r.id as item_id,
      'task' as kind,
      r.body->>'title' as title,
      rem.ts as trigger_ms,
      'task:' || t.person::text || ':' || r.id || ':' || rem.ts::text as dedupe_key
    from targets t
    join zero_private.task_access(t.person) a on true
    join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
    left join zero_private.records o on a.store <> t.person and (o.scope, o.kind, o.id) = (t.person, 'overlay:' || a.store::text, a.task)
    cross join lateral (
      select (merged_body->>'reminderAt')::bigint as ts
      from (select case when a.store = t.person then r.body else zero_private.shared_fields(r.body) || coalesce(o.body, '{}') end as merged_body) mb
      where (merged_body->>'reminderAt') ~ '^[0-9]+$'
      union
      select x::bigint as ts
      from (select case when a.store = t.person then r.body else zero_private.shared_fields(r.body) || coalesce(o.body, '{}') end as merged_body) mb,
           jsonb_array_elements_text(coalesce(mb.merged_body->'extraReminders', '[]'::jsonb)) x
      where x ~ '^[0-9]+$'
    ) rem
    where not coalesce((r.body->>'isDeleted')::boolean, false)
      and not coalesce((r.body->>'isCompleted')::boolean, false)
      and rem.ts between low_ms and high_ms
      and not exists (select 1 from zero_private.push_sent s where s.dedupe_key = 'task:' || t.person::text || ':' || r.id || ':' || rem.ts::text)
  ),
  due_events as (
    select
      t.person,
      r.id as item_id,
      'event' as kind,
      r.body->>'title' as title,
      ((r.body->>'startMillis')::bigint - ((r.body->>'reminderMinutesBefore')::bigint * 60000)) as trigger_ms,
      'event:' || t.person::text || ':' || r.id || ':' || (r.body->>'startMillis') as dedupe_key
    from targets t
    join zero_private.records r on r.scope = t.person and r.kind = 'calendarEvents'
    where not coalesce((r.body->>'isDeleted')::boolean, false)
      and (r.body->>'startMillis') ~ '^[0-9]+$'
      and (r.body->>'reminderMinutesBefore') ~ '^[0-9]+$'
      and ((r.body->>'startMillis')::bigint - ((r.body->>'reminderMinutesBefore')::bigint * 60000)) between low_ms and high_ms
      and not exists (select 1 from zero_private.push_sent s where s.dedupe_key = 'event:' || t.person::text || ':' || r.id || ':' || (r.body->>'startMillis'))
  ),
  all_due as (
    select * from due_tasks
    union all
    select * from due_events
  )
  select coalesce(jsonb_agg(jsonb_build_object(
    'dedupeKey', d.dedupe_key,
    'kind', d.kind,
    'itemId', d.item_id,
    'title', d.title,
    'triggerAt', d.trigger_ms,
    'subscriptions', (
      select jsonb_agg(jsonb_build_object('endpoint', ps.endpoint, 'p256dh', ps.p256dh, 'auth', ps.auth))
      from zero_private.push_subscriptions ps where ps.person = d.person and ps.account_bound
    )
  )), '[]'::jsonb) into items from all_due d;
  return items;
end $$;
