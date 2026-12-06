-- ZERO v2.33.0: Multi-reminders, multi-files/PDF, templates, synced preferences,
-- task assignees, comments/activity, viewer role, Web Push, and private .ics feeds.

-- 1. Shared task fields & Viewer/Editor role columns
create or replace function zero_private.shared_fields(task jsonb) returns jsonb
language sql immutable set search_path = '' as $$
  select coalesce(jsonb_object_agg(key, value), '{}')
  from jsonb_each(task)
  where key = any(array[
    'id', 'parentTaskId', 'title', 'description', 'priority', 'isCompleted', 'completedAt',
    'dueDate', 'isAllDay', 'recurrenceRule', 'recurrenceAnchor', 'firstStep', 'estimatedMinutes',
    'sortOrder', 'createdAt', 'updatedAt', 'isDeleted', 'projectStartMonth',
    'assigneeId', 'assigneeName'
  ])
$$;

alter table zero_private.members
  add column if not exists role text not null default 'editor' check (role in ('editor', 'viewer'));

alter table zero_private.invites
  add column if not exists role text not null default 'editor' check (role in ('editor', 'viewer'));

create or replace function zero_private.task_can_edit(viewer uuid, task_id text) returns boolean
language sql stable set search_path = '' as $$
  select exists (
    select 1
    from zero_private.task_access(viewer) a
    where a.task = task_id
      and (
        a.owner_id = viewer
        or exists (
          select 1
          from zero_private.members m
          where m.person = viewer
            and m.project = any(a.grants)
            and m.role = 'editor'
        )
      )
  )
$$;

-- 2. Enforce viewer read-only access in write_task
create or replace function zero_private.write_task(viewer uuid, item jsonb, changes jsonb) returns void
language plpgsql set search_path = '' as $$
declare
  ident text := item->>'id';
  requested text := item->>'project';
  previous jsonb := nullif(item->'before', 'null');
  edited jsonb := nullif(item->'after', 'null');
  storage uuid;
  owner uuid;
  permitted uuid[];
  parent_store uuid;
  parent_owner uuid;
  parent_grants uuid[];
  canonical jsonb;
  current_row jsonb;
  merged jsonb;
  common jsonb;
  overlay jsonb;
  parent_id text := edited->>'parentTaskId';
  actual_parent text;
  masked boolean := false;
  base_id text;
  series_parent text;
  overlay_kind text;
  affected uuid[];
begin
  if edited is not null and (jsonb_typeof(edited->'title') is distinct from 'string' or trim(edited->>'title') = '') then
    raise exception 'zero_invalid';
  end if;

  select a.store, a.owner_id, a.grants, r.body
    into storage, owner, permitted, canonical
    from zero_private.task_access(viewer) a
    join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
    where a.task = ident;

  actual_parent := canonical->>'parentTaskId';
  masked := owner is not null and owner <> viewer and actual_parent is not null and not exists(
    select from zero_private.task_access(viewer) a where a.store = storage and a.task = actual_parent
  );

  if canonical is not null and previous is not null and edited is not null and
     parent_id is not distinct from (previous->>'parentTaskId') then
    parent_id := case when not masked then actual_parent end;
  end if;

  if parent_id is not null then
    select a.store, a.owner_id, a.grants
      into parent_store, parent_owner, parent_grants
      from zero_private.task_access(viewer) a
      where a.task = parent_id;
    if parent_store is null or (storage is not null and storage <> parent_store) then
      raise exception 'zero_scope';
    end if;
    if parent_owner <> viewer and not zero_private.task_can_edit(viewer, parent_id) then
      raise exception 'zero_access';
    end if;
  end if;

  if canonical is null then
    if edited is null then return; end if;
    if previous is not null then raise exception 'zero_conflict'; end if;
    storage := parent_store;
    owner := parent_owner;
    permitted := parent_grants;
    if ident ~ '^zr1:[0-9]+:.' then
      base_id := regexp_replace(ident, '^zr1:[0-9]+:', '');
      select a.store, a.owner_id, a.grants, r.body->>'parentTaskId'
        into storage, owner, permitted, series_parent
        from zero_private.task_access(viewer) a
        join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
        where a.task = base_id or (a.task ~ '^zr1:[0-9]+:.' and regexp_replace(a.task, '^zr1:[0-9]+:', '') = base_id)
        order by (a.task = base_id) desc, a.task limit 1;
      if not found then
        storage := parent_store; owner := parent_owner; permitted := parent_grants;
      elsif parent_store is not null and storage <> parent_store then
        raise exception 'zero_scope';
      elsif owner <> viewer and not zero_private.task_can_edit(viewer, base_id) then
        raise exception 'zero_access';
      elsif owner <> viewer and parent_id is distinct from series_parent then
        if parent_id is not null or exists(select from zero_private.task_access(viewer) a where a.store = storage and a.task = series_parent) then
          raise exception 'zero_scope';
        end if;
        masked := true;
        actual_parent := series_parent;
      end if;
    end if;
    storage := coalesce(storage, viewer);
    owner := coalesce(owner, viewer);
    if exists(select from zero_private.records r where (r.scope, r.kind, r.id) = (storage, 'tasks', ident)) then
      raise exception 'zero_scope';
    end if;
  else
    if owner <> viewer then
      if not zero_private.task_can_edit(viewer, ident) then
        raise exception 'zero_access';
      end if;
      if (edited is null or coalesce((edited->>'isDeleted')::boolean, false) or
          parent_id is distinct from (case when not masked then actual_parent end)) and exists(
        select from zero_private.projects p where p.storage_scope = storage and p.root_task = ident
      ) then
        raise exception 'zero_scope';
      end if;
      if edited is not null and parent_id is distinct from (case when not masked then actual_parent end) and
         (parent_id is null or not (permitted && parent_grants)) then
        raise exception 'zero_scope';
      end if;
    end if;
  end if;

  if requested is not null and not (requested = any(coalesce(permitted, '{}')::text[])) then
    raise exception 'zero_access';
  end if;

  overlay_kind := 'overlay:' || storage::text;
  if canonical is not null then
    if storage = viewer then
      current_row := canonical;
    else
      select r.body into overlay from zero_private.records r where (r.scope, r.kind, r.id) = (viewer, overlay_kind, ident);
      current_row := zero_private.shared_fields(canonical) || coalesce(overlay, '{}');
    end if;
    if masked then current_row := current_row || '{"parentTaskId":null}'; end if;
    if previous is null and ident ~ '^zr1:[0-9]+:.' and exists(
      select from jsonb_array_elements(changes) c
      where c->>'kind' = 'tasks'
        and c->'after'->>'parentTaskId' = ident
        and nullif(c->'before', 'null') is null
        and not exists(select from zero_private.records r where (r.scope, r.kind, r.id) = (storage, 'tasks', c->>'id'))
    ) then
      raise exception 'zero_conflict';
    end if;
  end if;

  merged := zero_private.merge_record(previous, edited, current_row);
  if merged is not distinct from current_row then return; end if;

  if masked and merged is not null then
    merged := merged || jsonb_build_object('parentTaskId', actual_parent);
  end if;

  if merged->>'parentTaskId' is distinct from actual_parent and merged->>'parentTaskId' is not null then
    if exists(
      with recursive ancestry(id) as (
        select merged->>'parentTaskId'
        union
        select r.body->>'parentTaskId'
        from ancestry t
        join zero_private.records r on (r.scope, r.kind, r.id) = (storage, 'tasks', t.id)
      )
      select from ancestry where id = ident
    ) then
      raise exception 'zero_scope';
    end if;
  end if;

  common := case when merged is not null then zero_private.shared_fields(merged) end;
  if common is distinct from (case when canonical is not null then zero_private.shared_fields(canonical) end) then
    select a.grants into affected from zero_private.task_access(owner) a where a.store = storage and a.task = ident;
  end if;

  if storage = viewer then
    perform zero_private.save_record(storage, 'tasks', ident, merged);
  else
    if common is distinct from (case when canonical is not null then zero_private.shared_fields(canonical) end) then
      perform zero_private.save_record(storage, 'tasks', ident, case when common is not null then
        (coalesce(canonical, '{}') - array(select jsonb_object_keys(zero_private.shared_fields(canonical)))) || common end);
    end if;
    perform zero_private.save_record(viewer, overlay_kind, ident, case when merged is not null then merged - array(select jsonb_object_keys(common)) end);
  end if;

  if common is distinct from (case when canonical is not null then zero_private.shared_fields(canonical) end) then
    perform zero_private.bump(g.id) from (
      select unnest(affected) as id
      union
      select unnest(a.grants) from zero_private.task_access(owner) a where a.store = storage and a.task = ident
    ) g where g.id <> storage;
  end if;
end $$;

-- 3. Role-aware invitations & sharing management
drop function if exists public.zero_invite(text, text);
drop function if exists public.zero_send_invitation(text, text);
drop function if exists public.zero_invite_person(text, uuid);

create or replace function public.zero_invite(task_id text, recipient text, invite_role text default 'editor') returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  storage uuid;
  target uuid;
  invitation uuid;
  clean_role text := coalesce(nullif(lower(trim(invite_role)), ''), 'editor');
begin
  perform pg_advisory_xact_lock(20817, 5);
  if clean_role not in ('editor', 'viewer') then raise exception 'zero_invalid'; end if;
  if not exists(select from auth.users u join zero_private.profiles f on f.person = u.id where lower(u.email) = lower(trim(recipient)) and u.email_confirmed_at is not null) then
    raise exception 'zero_recipient';
  end if;
  select a.store into storage
    from zero_private.task_access(viewer) a
    join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
    where a.owner_id = viewer and a.task = task_id and not coalesce((r.body->>'isDeleted')::boolean, false);
  if storage is null then raise exception 'zero_scope'; end if;
  select id into target from zero_private.projects where owner_id = viewer and root_task = task_id;
  if target is null then
    insert into zero_private.projects(owner_id, root_task, storage_scope) values (viewer, task_id, storage) returning id into target;
    insert into zero_private.members(project, person, role) values (target, viewer, 'editor');
  end if;
  insert into zero_private.invites(project, email, role) values (target, lower(trim(recipient)), clean_role)
    on conflict(project, email) do update set token = gen_random_uuid(), expires_at = now() + interval '7 days', accepted_by = null, role = clean_role
    returning token into invitation;
  return invitation;
end $$;

create or replace function public.zero_send_invitation(task_id text, recipient text, invite_role text default 'editor') returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  target uuid;
  address text := lower(trim(recipient));
  clean_role text := coalesce(nullif(lower(trim(invite_role)), ''), 'editor');
begin
  perform pg_advisory_xact_lock(20817, 5);
  if clean_role not in ('editor', 'viewer') then raise exception 'zero_invalid'; end if;
  if not exists(select from auth.users u join zero_private.profiles f on f.person = u.id where lower(u.email) = address and u.email_confirmed_at is not null) then
    raise exception 'zero_recipient';
  end if;
  select p.id into target
    from zero_private.projects p
    join zero_private.records r on (r.scope, r.kind, r.id) = (p.storage_scope, 'tasks', p.root_task)
    where p.owner_id = viewer and p.root_task = task_id and not coalesce((r.body->>'isDeleted')::boolean, false);
  if target is not null then
    if exists(select from zero_private.members m join auth.users u on u.id = m.person where m.project = target and lower(u.email) = address) then
      return false;
    end if;
    if exists(select from zero_private.invites i where i.project = target and i.email = address and i.accepted_by is null and i.expires_at > now()) then
      update zero_private.invites set role = clean_role where project = target and email = address and accepted_by is null;
      return true;
    end if;
  end if;
  perform public.zero_invite(task_id, address, clean_role);
  return not exists(select from auth.users u where u.id = viewer and lower(u.email) = address);
end $$;

create or replace function public.zero_invite_person(task_id text, recipient_id uuid, invite_role text default 'editor') returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  address text;
begin
  select u.email into address
    from auth.users u
    join zero_private.profiles p on u.id = p.person
    where p.person = recipient_id and p.nickname is not null and u.email_confirmed_at is not null and u.id <> viewer;
  if address is null then raise exception 'zero_recipient'; end if;
  return public.zero_send_invitation(task_id, address, invite_role);
end $$;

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
  insert into zero_private.members(project, person, role)
    values (entry.project, viewer, entry.role)
    on conflict(project, person) do update set role = excluded.role;
  if exists(select a.task from zero_private.task_access(viewer) a group by a.task having count(*) > 1) then
    raise exception 'zero_conflict';
  end if;
  update zero_private.invites set accepted_by = viewer where token = invitation;
  perform zero_private.bump(entry.project);
  return entry.project;
end $$;

create or replace function public.zero_task_sharing(task_id text) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  access_row record;
  owner_name text;
  roster jsonb := '[]';
begin
  select a.* into access_row
    from zero_private.task_access(viewer) a
    join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
    where a.task = task_id and not coalesce((r.body->>'isDeleted')::boolean, false);
  if not found then raise exception 'zero_scope'; end if;
  select coalesce(p.nickname, u.email) into owner_name
    from auth.users u
    left join zero_private.profiles p on p.person = u.id
    where u.id = access_row.owner_id;
  with sources as (
    select p.id, p.root_task, r.body->>'title' as title
    from zero_private.projects p
    join zero_private.records r on (r.scope, r.kind, r.id) = (p.storage_scope, 'tasks', p.root_task)
    where p.id = any(access_row.grants)
  ), entries as (
    select s.root_task, s.title, m.grant_id as handle, coalesce(f.nickname, u.email) as name, false as pending, m.role
    from sources s
    join zero_private.members m on m.project = s.id and m.person <> access_row.owner_id
    join auth.users u on u.id = m.person
    left join zero_private.profiles f on f.person = m.person
    where access_row.owner_id = viewer or m.person = viewer or zero_private.task_can_edit(viewer, task_id)
    union all
    select s.root_task, s.title, i.token, coalesce(f.nickname, i.email), true, i.role
    from sources s
    join zero_private.invites i on i.project = s.id and i.expires_at > now() and i.accepted_by is null
    left join auth.users u on lower(u.email) = i.email
    left join zero_private.profiles f on f.person = u.id
    where access_row.owner_id = viewer
      and not exists(select from zero_private.members m where m.project = s.id and m.person = u.id)
  )
  select coalesce(jsonb_agg(jsonb_build_object(
    'handle', handle, 'name', name, 'pending', pending,
    'source', root_task, 'sourceTitle', title, 'role', role
  ) order by (root_task = task_id) desc, pending, lower(name), root_task, handle), '[]')
    into roster from entries;
  return jsonb_build_object('owner', owner_name, 'canManage', access_row.owner_id = viewer, 'entries', roster);
end $$;

create or replace function public.zero_update_member_role(task_id text, handle uuid, role text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  target uuid;
  clean_role text := lower(trim(zero_update_member_role.role));
begin
  perform pg_advisory_xact_lock(20817, 5);
  if clean_role not in ('editor', 'viewer') then raise exception 'zero_invalid'; end if;
  select p.id into target from zero_private.projects p where p.root_task = task_id and p.owner_id = viewer;
  if target is null then raise exception 'zero_scope'; end if;
  update zero_private.members m
    set role = clean_role
    where m.project = target and m.grant_id = handle and m.person <> viewer;
  if not found then
    update zero_private.invites i
      set role = clean_role
      where i.project = target and i.token = handle and i.accepted_by is null;
  end if;
  perform zero_private.bump(target);
  return public.zero_task_sharing(task_id);
end $$;

-- 4. Comments helper & updated zero_sync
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

create or replace function public.zero_sync(changes jsonb default '[]', known jsonb default '{}')
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  viewer uuid := zero_private.caller();
  track_sharing boolean := known ? '_sharing';
  base_known jsonb := known - '_sharing';
  lost text[];
  item jsonb;
  category text;
  ident text;
  previous jsonb;
  edited jsonb;
  current_row jsonb;
  merged jsonb;
  versions jsonb;
  rows_json jsonb;
  pending jsonb;
  answer jsonb;
  shared_projects uuid[];
  role_sig text;
  stamp text;
  shared_tasks jsonb := '[]';
  readonly_tasks jsonb := '[]';
begin
  perform pg_advisory_xact_lock(20817, 5);

  if jsonb_array_length(changes) > 0 then
    select array_agg(k) into lost
      from jsonb_object_keys(base_known) k
      where k <> viewer::text
        and not exists (
          select from zero_private.members m where m.person = viewer and m.project::text = k
        );
    if lost is not null then
      changes := zero_private.after_revocation(viewer, changes, lost);
    end if;
  end if;

  for item in select value from jsonb_array_elements(changes) loop
    category := item->>'kind';
    ident := item->>'id';
    previous := nullif(item->'before', 'null');
    edited := nullif(item->'after', 'null');
    if category is null
       or category not in (
         'tasks', 'folders', 'tags', 'tagPlaces', 'taskTagCrossRefs',
         'taskAttachments', 'focusSessions', 'calendarEvents',
         'taskFiles', 'taskTemplates', 'syncedPreferences', 'taskComments'
       )
       or coalesce(ident, '') = ''
       or (edited is not null and jsonb_typeof(edited) <> 'object') then
      raise exception 'zero_invalid';
    end if;
    if edited is not null and ident is distinct from (
      case category
        when 'taskAttachments' then edited->>'taskId'
        when 'taskTagCrossRefs' then octet_length(edited->>'taskId')::text || ':' || (edited->>'taskId') || (edited->>'tagId')
        else edited->>'id'
      end
    ) then
      raise exception 'zero_invalid';
    end if;
    if category = 'tasks' then
      perform zero_private.write_task(viewer, item, changes);
    elsif category = 'taskComments' then
      perform zero_private.write_comment(viewer, item);
    else
      select r.body into current_row
        from zero_private.records r
        where (r.scope, r.kind, r.id) = (viewer, category, ident);
      merged := zero_private.merge_record(previous, edited, current_row);
      if merged is distinct from current_row then
        perform zero_private.save_record(viewer, category, ident, merged);
      end if;
    end if;
  end loop;

  select coalesce(jsonb_object_agg(s.id, coalesce(v.revision, 0)), '{}') into versions
    from (select viewer id union select project from zero_private.members m where m.person = viewer) s
    left join zero_private.versions v on v.scope = s.id;

  if versions = base_known and changes = '[]' then
    answer := jsonb_build_object('versions', versions);
  else
    with visible as materialized (select * from zero_private.task_access(viewer)),
    output as (
      select r.kind, r.id, null::uuid as project, r.body
        from zero_private.records r
        where r.scope = viewer and r.kind not in ('tasks', 'taskComments') and r.kind not like 'overlay:%'
      union all
      select 'tasks', a.task, a.grants[1],
        (case when a.store = viewer then r.body else zero_private.shared_fields(r.body) || coalesce(o.body, '{}') end)
        || case
          when a.owner_id <> viewer and r.body->>'parentTaskId' is not null and parent.task is null
            then '{"parentTaskId":null}'::jsonb
          else '{}'::jsonb
        end
        from visible a
        join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
        left join visible parent on parent.store = a.store and parent.task = r.body->>'parentTaskId'
        left join zero_private.records o on a.store <> viewer and (o.scope, o.kind, o.id) = (viewer, 'overlay:' || a.store::text, a.task)
      union all
      select 'taskComments', r.id, a.grants[1], r.body
        from visible a
        join zero_private.records r on r.scope = a.store and r.kind = 'taskComments' and r.body->>'taskId' = a.task
    )
    select coalesce(jsonb_agg(to_jsonb(output) order by kind, id), '[]') into rows_json from output;
    answer := jsonb_build_object('versions', versions, 'rows', rows_json);
  end if;

  select coalesce(jsonb_agg(
    jsonb_build_object('token', i.token, 'title', r.body->>'title', 'sender', coalesce(profile.nickname, sender.email), 'role', i.role)
    order by i.expires_at, i.token
  ), '[]'::jsonb) into pending
    from auth.users me
    join zero_private.invites i on i.email = lower(me.email)
    join zero_private.projects p on p.id = i.project
    join auth.users sender on sender.id = p.owner_id
    left join zero_private.profiles profile on profile.person = sender.id
    join zero_private.records r on (r.scope, r.kind, r.id) = (p.storage_scope, 'tasks', p.root_task)
    where me.id = viewer
      and i.accepted_by is null
      and i.expires_at > now()
      and not coalesce((r.body->>'isDeleted')::boolean, false)
      and not exists (select from zero_private.members m where m.project = p.id and m.person = me.id);

  answer := answer || jsonb_build_object('invitations', pending);

  if track_sharing then
    select coalesce(array_agg(p.id order by p.id), '{}'::uuid[]) into shared_projects
      from zero_private.members mine
      join zero_private.projects p on p.id = mine.project
      where mine.person = viewer and exists (
        select from zero_private.members other where other.project = p.id and other.person <> p.owner_id
      );

    select coalesce(string_agg(m.project::text || ':' || m.role, ',' order by m.project), '') into role_sig
      from zero_private.members m where m.person = viewer;

    stamp := md5(shared_projects::text || '|' || role_sig);
    if answer ? 'rows' or known->>'_sharing' is distinct from stamp then
      if cardinality(shared_projects) > 0 then
        select coalesce(jsonb_agg(a.task order by a.task), '[]') into shared_tasks
          from zero_private.task_access(viewer) a where a.grants && shared_projects;
      end if;
      select coalesce(jsonb_agg(a.task order by a.task), '[]') into readonly_tasks
        from zero_private.task_access(viewer) a
        where a.owner_id <> viewer and not zero_private.task_can_edit(viewer, a.task);
      answer := answer || jsonb_build_object('sharedTaskIds', shared_tasks, 'readOnlyTaskIds', readonly_tasks);
    end if;
    answer := jsonb_set(answer, '{versions,_sharing}', to_jsonb(stamp));
  end if;

  return answer;
end $$;

-- 5. Web Push subscriptions & due notification query
create table if not exists zero_private.push_subscriptions (
  id uuid primary key default gen_random_uuid(),
  person uuid not null references auth.users on delete cascade,
  endpoint text not null unique,
  p256dh text not null,
  auth text not null,
  user_agent text not null default '',
  updated_at timestamptz not null default now()
);
alter table zero_private.push_subscriptions enable row level security;
revoke all on zero_private.push_subscriptions from public, anon, authenticated;

create table if not exists zero_private.push_sent (
  dedupe_key text primary key,
  sent_at timestamptz not null default now()
);
alter table zero_private.push_sent enable row level security;
revoke all on zero_private.push_sent from public, anon, authenticated;

create or replace function public.zero_register_push(
  sub_endpoint text,
  sub_p256dh text,
  sub_auth text,
  sub_user_agent text default ''
) returns boolean
language plpgsql security definer set search_path = '' as $$
declare viewer uuid := zero_private.caller();
begin
  if coalesce(trim(sub_endpoint), '') = '' or coalesce(trim(sub_p256dh), '') = '' or coalesce(trim(sub_auth), '') = '' then
    raise exception 'zero_invalid';
  end if;
  insert into zero_private.push_subscriptions(person, endpoint, p256dh, auth, user_agent, updated_at)
    values (viewer, trim(sub_endpoint), trim(sub_p256dh), trim(sub_auth), left(coalesce(sub_user_agent, ''), 240), now())
    on conflict (endpoint) do update set
      person = viewer,
      p256dh = excluded.p256dh,
      auth = excluded.auth,
      user_agent = excluded.user_agent,
      updated_at = now();
  return true;
end $$;

create or replace function public.zero_unregister_push(sub_endpoint text) returns boolean
language plpgsql security definer set search_path = '' as $$
declare viewer uuid := zero_private.caller();
begin
  delete from zero_private.push_subscriptions where person = viewer and endpoint = trim(sub_endpoint);
  return true;
end $$;

create or replace function public.zero_internal_due_pushes(window_minutes integer default 5) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  now_ms bigint := (extract(epoch from now()) * 1000)::bigint;
  low_ms bigint := now_ms - greatest(1, window_minutes) * 60000;
  high_ms bigint := now_ms + 60000;
  items jsonb;
begin
  with targets as (
    select distinct person from zero_private.push_subscriptions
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
      from zero_private.push_subscriptions ps where ps.person = d.person
    )
  )), '[]'::jsonb) into items from all_due d;
  return items;
end $$;

create or replace function public.zero_internal_mark_pushes(keys text[]) returns void
language plpgsql security definer set search_path = '' as $$
begin
  insert into zero_private.push_sent(dedupe_key)
  select unnest(keys)
  on conflict (dedupe_key) do nothing;
  delete from zero_private.push_sent where sent_at < now() - interval '14 days';
end $$;

create or replace function public.zero_internal_prune_pushes(endpoints text[]) returns void
language plpgsql security definer set search_path = '' as $$
begin
  delete from zero_private.push_subscriptions where endpoint = any(endpoints);
end $$;

-- 6. Private .ics calendar subscription feeds
create table if not exists zero_private.calendar_feeds (
  person uuid primary key references auth.users on delete cascade,
  token text not null unique,
  created_at timestamptz not null default now()
);
alter table zero_private.calendar_feeds enable row level security;
revoke all on zero_private.calendar_feeds from public, anon, authenticated;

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
  feed_token := encode(gen_random_bytes(32), 'hex');
  insert into zero_private.calendar_feeds(person, token, created_at)
    values (viewer, feed_token, now())
    on conflict (person) do update set token = excluded.token, created_at = now();
  return feed_token;
end $$;

create or replace function public.zero_internal_calendar_feed(feed_token text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  owner_id uuid;
  tasks_json jsonb;
  events_json jsonb;
begin
  select f.person into owner_id from zero_private.calendar_feeds f where f.token = trim(feed_token);
  if owner_id is null then return null; end if;

  with visible as materialized (select * from zero_private.task_access(owner_id))
  select coalesce(jsonb_agg(
    case when a.store = owner_id then r.body else zero_private.shared_fields(r.body) || coalesce(o.body, '{}') end
  ), '[]'::jsonb) into tasks_json
  from visible a
  join zero_private.records r on (r.scope, r.kind, r.id) = (a.store, 'tasks', a.task)
  left join zero_private.records o on a.store <> owner_id and (o.scope, o.kind, o.id) = (owner_id, 'overlay:' || a.store::text, a.task)
  where not coalesce((r.body->>'isDeleted')::boolean, false)
    and not coalesce((r.body->>'isCompleted')::boolean, false);

  select coalesce(jsonb_agg(r.body), '[]'::jsonb) into events_json
  from zero_private.records r
  where r.scope = owner_id and r.kind = 'calendarEvents'
    and not coalesce((r.body->>'isDeleted')::boolean, false);

  return jsonb_build_object('tasks', tasks_json, 'calendarEvents', events_json);
end $$;

-- 7. Permissions
revoke all on function
  zero_private.task_can_edit(uuid, text),
  zero_private.write_comment(uuid, jsonb),
  public.zero_internal_due_pushes(integer),
  public.zero_internal_mark_pushes(text[]),
  public.zero_internal_prune_pushes(text[]),
  public.zero_internal_calendar_feed(text)
  from public, anon, authenticated;

grant execute on function
  public.zero_internal_due_pushes(integer),
  public.zero_internal_mark_pushes(text[]),
  public.zero_internal_prune_pushes(text[]),
  public.zero_internal_calendar_feed(text)
  to service_role;

revoke all on function
  public.zero_invite(text, text, text),
  public.zero_send_invitation(text, text, text),
  public.zero_invite_person(text, uuid, text),
  public.zero_join(uuid),
  public.zero_task_sharing(text),
  public.zero_update_member_role(text, uuid, text),
  public.zero_sync(jsonb, jsonb),
  public.zero_register_push(text, text, text, text),
  public.zero_unregister_push(text),
  public.zero_calendar_feed(boolean)
  from public, anon;

grant execute on function
  public.zero_invite(text, text, text),
  public.zero_send_invitation(text, text, text),
  public.zero_invite_person(text, uuid, text),
  public.zero_join(uuid),
  public.zero_task_sharing(text),
  public.zero_update_member_role(text, uuid, text),
  public.zero_sync(jsonb, jsonb),
  public.zero_register_push(text, text, text, text),
  public.zero_unregister_push(text),
  public.zero_calendar_feed(boolean)
  to authenticated;
