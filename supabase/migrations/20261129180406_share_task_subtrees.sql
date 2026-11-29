-- A project grants access to a branch. Existing projects already store their own
-- task records. New invitations reference the current storage in place, so neither
-- parent links, offline IDs, earlier invitations nor personal overlays need moving.
alter table zero_private.projects add column storage_scope uuid;
update zero_private.projects set storage_scope=id;
alter table zero_private.projects alter column storage_scope set not null;
create unique index projects_owner_task on zero_private.projects(owner_id, root_task);
create index records_task_parent on zero_private.records(scope, (body->>'parentTaskId')) where kind='tasks';

create function zero_private.task_access(viewer uuid)
returns table(store uuid, task text, owner_id uuid, grants uuid[])
language sql stable set search_path = '' as $$
  with recursive subscriptions as (
    select p.* from zero_private.projects p join zero_private.members m on m.project=p.id
    where m.person=viewer
  ), reachable(project,store,owner_id,task) as (
    select p.id,p.storage_scope,p.owner_id,r.id from subscriptions p
    join zero_private.records r on r.scope=p.storage_scope and r.kind='tasks'
    where p.id=p.storage_scope or (not coalesce((r.body->>'isDeleted')::boolean,false) and (r.id=p.root_task
       or (r.id ~ '^zr1:[0-9]+:.' and r.body->>'parentTaskId' is null
           and regexp_replace(r.id,'^zr1:[0-9]+:','')=regexp_replace(p.root_task,'^zr1:[0-9]+:','')
           and exists(select from zero_private.records root where (root.scope,root.kind,root.id)=(p.storage_scope,'tasks',p.root_task)
                      and root.body->>'parentTaskId' is null))))
    union
    select b.project,b.store,b.owner_id,r.id from reachable b join zero_private.records r
      on r.scope=b.store and r.kind='tasks' and r.body->>'parentTaskId'=b.task and not coalesce((r.body->>'isDeleted')::boolean,false)
  ), sources as (
    select project,store,owner_id,task from reachable
    union all
    select null::uuid,viewer,viewer,r.id from zero_private.records r where r.scope=viewer and r.kind='tasks'
  )
  select store,task,owner_id,coalesce(array_agg(project order by (project=store) desc,project)
    filter(where project is not null),'{}'::uuid[]) from sources group by store,task,owner_id
$$;

create or replace function public.zero_invite(task_id text, recipient text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare viewer uuid:=zero_private.caller(); storage uuid; target uuid; invitation uuid;
begin
  perform pg_advisory_xact_lock(20817,5);
  if not exists(select from zero_private.testers where email=lower(trim(recipient))) then raise exception 'zero_recipient'; end if;
  select a.store into storage from zero_private.task_access(viewer) a join zero_private.records r
    on (r.scope,r.kind,r.id)=(a.store,'tasks',a.task)
    where a.owner_id=viewer and a.task=task_id and not coalesce((r.body->>'isDeleted')::boolean,false);
  if storage is null then raise exception 'zero_scope'; end if;
  select id into target from zero_private.projects where owner_id=viewer and root_task=task_id;
  if target is null then
    insert into zero_private.projects(owner_id,root_task,storage_scope) values(viewer,task_id,storage) returning id into target;
    insert into zero_private.members values(target,viewer);
  end if;
  insert into zero_private.invites(project,email) values(target,lower(trim(recipient)))
    on conflict(project,email) do update set token=gen_random_uuid(),expires_at=now()+interval '7 days',accepted_by=null
    returning token into invitation;
  return invitation;
end $$;

create or replace function public.zero_join(invitation uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare viewer uuid:=zero_private.caller(); entry zero_private.invites;
begin
  perform pg_advisory_xact_lock(20817,5);
  select i.* into entry from zero_private.invites i join auth.users u on lower(u.email)=i.email
    where i.token=invitation and u.id=viewer and i.expires_at>now();
  if not found or (entry.accepted_by is not null and entry.accepted_by<>viewer) then raise exception 'zero_invitation'; end if;
  if not exists(select from zero_private.projects p join zero_private.records r on
    (r.scope,r.kind,r.id)=(p.storage_scope,'tasks',p.root_task) where p.id=entry.project
    and not coalesce((r.body->>'isDeleted')::boolean,false)) then raise exception 'zero_invitation'; end if;
  insert into zero_private.members values(entry.project,viewer) on conflict do nothing;
  -- Nested and overlapping invitations point to the same records. Different
  -- owners' tasks with the same ID still cannot coexist on a single client.
  if exists(select a.task from zero_private.task_access(viewer) a group by a.task having count(*)>1) then
    raise exception 'zero_conflict';
  end if;
  update zero_private.invites set accepted_by=viewer where token=invitation;
  return entry.project;
end $$;

-- Apply updates against the same projected task the client read. Private fields
-- belong to each account, and only the owner sees a parent outside the grant.
create function zero_private.write_task(viewer uuid, item jsonb, changes jsonb) returns void
language plpgsql set search_path = '' as $$
declare
  ident text:=item->>'id'; requested text:=item->>'project';
  previous jsonb:=nullif(item->'before','null'); edited jsonb:=nullif(item->'after','null');
  storage uuid; owner uuid; permitted uuid[]; parent_store uuid; parent_owner uuid; parent_grants uuid[];
  canonical jsonb; current_row jsonb; merged jsonb; common jsonb; overlay jsonb;
  parent_id text:=edited->>'parentTaskId'; actual_parent text; masked boolean:=false;
  base_id text; series_parent text; overlay_kind text; affected uuid[];
begin
  if edited is not null and (jsonb_typeof(edited->'title') is distinct from 'string' or trim(edited->>'title')='') then
    raise exception 'zero_invalid';
  end if;
  select a.store,a.owner_id,a.grants,r.body into storage,owner,permitted,canonical
    from zero_private.task_access(viewer) a join zero_private.records r on (r.scope,r.kind,r.id)=(a.store,'tasks',a.task)
    where a.task=ident;
  actual_parent:=canonical->>'parentTaskId';
  masked:=owner is not null and owner<>viewer and actual_parent is not null and not exists(
    select from zero_private.task_access(viewer) a where a.store=storage and a.task=actual_parent);
  -- A second invitation can reveal a formerly hidden parent while a device is
  -- offline. An unchanged parent in its edit should keep the current hierarchy.
  if canonical is not null and previous is not null and edited is not null and
     parent_id is not distinct from (previous->>'parentTaskId') then
    parent_id:=case when not masked then actual_parent end;
  end if;
  if parent_id is not null then
    select a.store,a.owner_id,a.grants into parent_store,parent_owner,parent_grants from zero_private.task_access(viewer) a where a.task=parent_id;
    if parent_store is null or (storage is not null and storage<>parent_store) then raise exception 'zero_scope'; end if;
  end if;
  if canonical is null then
    if edited is null then return; end if;
    if previous is not null then raise exception 'zero_conflict'; end if;
    storage:=parent_store; owner:=parent_owner; permitted:=parent_grants;
    if ident ~ '^zr1:[0-9]+:.' then
      base_id:=regexp_replace(ident,'^zr1:[0-9]+:','');
      select a.store,a.owner_id,a.grants,r.body->>'parentTaskId' into storage,owner,permitted,series_parent
        from zero_private.task_access(viewer) a join zero_private.records r on (r.scope,r.kind,r.id)=(a.store,'tasks',a.task)
        where a.task=base_id or (a.task ~ '^zr1:[0-9]+:.' and regexp_replace(a.task,'^zr1:[0-9]+:','')=base_id)
        order by (a.task=base_id) desc,a.task limit 1;
      if not found then storage:=parent_store; owner:=parent_owner; permitted:=parent_grants;
      elsif parent_store is not null and storage<>parent_store then raise exception 'zero_scope';
      elsif owner<>viewer and parent_id is distinct from series_parent then
        if parent_id is not null or exists(select from zero_private.task_access(viewer) a where a.store=storage and a.task=series_parent)
          then raise exception 'zero_scope'; end if;
        masked:=true; actual_parent:=series_parent;
      end if;
    end if;
    storage:=coalesce(storage,viewer); owner:=coalesce(owner,viewer);
    -- A grant to one branch never allows replacing another branch's record.
    if exists(select from zero_private.records r where (r.scope,r.kind,r.id)=(storage,'tasks',ident)) then raise exception 'zero_scope'; end if;
  else
    if owner<>viewer then
      if (edited is null or coalesce((edited->>'isDeleted')::boolean,false) or
          parent_id is distinct from (case when not masked then actual_parent end)) and exists(
        select from zero_private.projects p where p.storage_scope=storage and p.root_task=ident) then raise exception 'zero_scope'; end if;
      if edited is not null and parent_id is distinct from (case when not masked then actual_parent end) and
        (parent_id is null or not (permitted && parent_grants)) then raise exception 'zero_scope'; end if;
    end if;
  end if;
  if requested is not null and not (requested=any(coalesce(permitted,'{}')::text[])) then raise exception 'zero_access'; end if;

  overlay_kind:='overlay:'||storage::text;
  if canonical is not null then
    if storage=viewer then current_row:=canonical;
    else
      select r.body into overlay from zero_private.records r where (r.scope,r.kind,r.id)=(viewer,overlay_kind,ident);
      current_row:=zero_private.shared_fields(canonical)||coalesce(overlay,'{}');
    end if;
    if masked then current_row:=current_row||'{"parentTaskId":null}'; end if;
    if previous is null and ident ~ '^zr1:[0-9]+:.' and exists(select from jsonb_array_elements(changes) c
      where c->>'kind'='tasks' and c->'after'->>'parentTaskId'=ident and nullif(c->'before','null') is null
      and not exists(select from zero_private.records r where (r.scope,r.kind,r.id)=(storage,'tasks',c->>'id'))) then raise exception 'zero_conflict'; end if;
  end if;
  merged:=zero_private.merge_record(previous,edited,current_row);
  if merged is not distinct from current_row then return; end if;
  if masked and merged is not null then merged:=merged||jsonb_build_object('parentTaskId',actual_parent); end if;
  if merged->>'parentTaskId' is distinct from actual_parent and merged->>'parentTaskId' is not null then
    if exists(with recursive ancestry(id) as (
      select merged->>'parentTaskId' union select r.body->>'parentTaskId' from ancestry t
        join zero_private.records r on (r.scope,r.kind,r.id)=(storage,'tasks',t.id)
    ) select from ancestry where id=ident) then raise exception 'zero_scope'; end if;
  end if;
  common:=case when merged is not null then zero_private.shared_fields(merged) end;
  if common is distinct from (case when canonical is not null then zero_private.shared_fields(canonical) end) then
    select a.grants into affected from zero_private.task_access(owner) a where a.store=storage and a.task=ident;
  end if;
  if storage=viewer then
    perform zero_private.save_record(storage,'tasks',ident,merged);
  else
    if common is distinct from (case when canonical is not null then zero_private.shared_fields(canonical) end) then
      -- Private-storage records carry the owner's personal fields in their body.
      perform zero_private.save_record(storage,'tasks',ident,case when common is not null then
        (coalesce(canonical,'{}') - array(select jsonb_object_keys(zero_private.shared_fields(canonical)))) || common end);
    end if;
    perform zero_private.save_record(viewer,overlay_kind,ident,case when merged is not null then merged-array(select jsonb_object_keys(common)) end);
  end if;
  if common is distinct from (case when canonical is not null then zero_private.shared_fields(canonical) end) then
    -- Notify grants covering the old or new location, including a move out
    -- of a branch. Unrelated private edits do not advance a recipient's cursor.
    perform zero_private.bump(g.id) from (
      select unnest(affected) as id union
      select unnest(a.grants) from zero_private.task_access(owner) a where a.store=storage and a.task=ident
    ) g where g.id<>storage;
  end if;
end $$;

create or replace function public.zero_sync(changes jsonb default '[]', known jsonb default '{}')
returns jsonb language plpgsql security definer set search_path = '' as $$
declare viewer uuid:=zero_private.caller(); item jsonb; category text; ident text; previous jsonb;
  edited jsonb; current_row jsonb; merged jsonb; versions jsonb; rows_json jsonb;
begin
  perform pg_advisory_xact_lock(20817,5);
  for item in select value from jsonb_array_elements(changes) loop
    category:=item->>'kind'; ident:=item->>'id'; previous:=nullif(item->'before','null'); edited:=nullif(item->'after','null');
    if category is null or category not in ('tasks','folders','tags','tagPlaces','taskTagCrossRefs','taskAttachments','focusSessions')
      or coalesce(ident,'')='' or (edited is not null and jsonb_typeof(edited)<>'object') then raise exception 'zero_invalid'; end if;
    if edited is not null and ident is distinct from (case category when 'taskAttachments' then edited->>'taskId'
      when 'taskTagCrossRefs' then octet_length(edited->>'taskId')::text||':'||(edited->>'taskId')||(edited->>'tagId')
      else edited->>'id' end) then raise exception 'zero_invalid'; end if;
    if category='tasks' then perform zero_private.write_task(viewer,item,changes);
    else
      select r.body into current_row from zero_private.records r where (r.scope,r.kind,r.id)=(viewer,category,ident);
      merged:=zero_private.merge_record(previous,edited,current_row);
      if merged is distinct from current_row then perform zero_private.save_record(viewer,category,ident,merged); end if;
    end if;
  end loop;
  select coalesce(jsonb_object_agg(s.id,coalesce(v.revision,0)),'{}') into versions
    from (select viewer id union select project from zero_private.members m where m.person=viewer) s
    left join zero_private.versions v on v.scope=s.id;
  if versions=known and changes='[]' then return jsonb_build_object('versions',versions); end if;
  with visible as materialized (select * from zero_private.task_access(viewer)), output as (
    select r.kind,r.id,null::uuid as project,r.body from zero_private.records r
      where r.scope=viewer and r.kind<>'tasks' and r.kind not like 'overlay:%'
    union all
    select 'tasks',a.task,a.grants[1],
      (case when a.store=viewer then r.body else zero_private.shared_fields(r.body)||coalesce(o.body,'{}') end)
      || case when a.owner_id<>viewer and r.body->>'parentTaskId' is not null and parent.task is null
        then '{"parentTaskId":null}'::jsonb else '{}'::jsonb end
    from visible a join zero_private.records r on (r.scope,r.kind,r.id)=(a.store,'tasks',a.task)
    left join visible parent on parent.store=a.store and parent.task=r.body->>'parentTaskId'
    left join zero_private.records o on a.store<>viewer and (o.scope,o.kind,o.id)=(viewer,'overlay:'||a.store::text,a.task)
  ) select coalesce(jsonb_agg(to_jsonb(output) order by kind,id),'[]') into rows_json from output;
  return jsonb_build_object('versions',versions,'rows',rows_json);
end $$;

revoke all on function zero_private.task_access(uuid),zero_private.write_task(uuid,jsonb,jsonb) from public,anon,authenticated;
