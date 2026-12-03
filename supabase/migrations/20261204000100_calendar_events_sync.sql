-- Allow calendarEvents kind in public.zero_sync for cross-device ZERO calendar event sync.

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
  stamp text;
  shared_tasks jsonb := '[]';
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
       or category not in ('tasks', 'folders', 'tags', 'tagPlaces', 'taskTagCrossRefs', 'taskAttachments', 'focusSessions', 'calendarEvents')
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
        where r.scope = viewer and r.kind <> 'tasks' and r.kind not like 'overlay:%'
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
    )
    select coalesce(jsonb_agg(to_jsonb(output) order by kind, id), '[]') into rows_json from output;
    answer := jsonb_build_object('versions', versions, 'rows', rows_json);
  end if;

  select coalesce(jsonb_agg(
    jsonb_build_object('token', i.token, 'title', r.body->>'title', 'sender', coalesce(profile.nickname, sender.email))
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

    stamp := md5(shared_projects::text);
    if answer ? 'rows' or known->>'_sharing' is distinct from stamp then
      if cardinality(shared_projects) > 0 then
        select coalesce(jsonb_agg(a.task order by a.task), '[]') into shared_tasks
          from zero_private.task_access(viewer) a where a.grants && shared_projects;
      end if;
      answer := answer || jsonb_build_object('sharedTaskIds', shared_tasks);
    end if;
    answer := jsonb_set(answer, '{versions,_sharing}', to_jsonb(stamp));
  end if;

  return answer;
end $$;

revoke all on function public.zero_sync(jsonb, jsonb) from public, anon;
grant execute on function public.zero_sync(jsonb, jsonb) to authenticated;
