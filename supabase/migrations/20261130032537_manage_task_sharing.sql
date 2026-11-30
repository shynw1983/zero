-- A fresh membership has its own handle. A delayed removal cannot undo a later re-invitation.
alter table zero_private.members add column grant_id uuid not null default gen_random_uuid();

create function public.zero_task_sharing(task_id text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare viewer uuid:=zero_private.caller(); access_row record; owner_name text; roster jsonb:='[]';
begin
  select a.* into access_row from zero_private.task_access(viewer) a
    join zero_private.records r on (r.scope,r.kind,r.id)=(a.store,'tasks',a.task)
    where a.task=task_id and not coalesce((r.body->>'isDeleted')::boolean,false);
  if not found then raise exception 'zero_scope'; end if;
  select coalesce(p.nickname,u.email) into owner_name from auth.users u left join zero_private.profiles p on p.person=u.id
    where u.id=access_row.owner_id;
  if access_row.owner_id=viewer then
    with sources as (
      select p.id,p.root_task,r.body->>'title' as title from zero_private.projects p
      join zero_private.records r on (r.scope,r.kind,r.id)=(p.storage_scope,'tasks',p.root_task)
      where p.id=any(access_row.grants) and p.owner_id=viewer
    ), entries as (
      select s.root_task,s.title,m.grant_id as handle,coalesce(f.nickname,u.email) as name,false as pending
      from sources s join zero_private.members m on m.project=s.id and m.person<>viewer
      join auth.users u on u.id=m.person left join zero_private.profiles f on f.person=m.person
      union all
      select s.root_task,s.title,i.token,coalesce(f.nickname,i.email),true
      from sources s join zero_private.invites i on i.project=s.id and i.expires_at>now() and i.accepted_by is null
      left join auth.users u on lower(u.email)=i.email left join zero_private.profiles f on f.person=u.id
      where not exists(select from zero_private.members m where m.project=s.id and m.person=u.id)
    )
    select coalesce(jsonb_agg(jsonb_build_object('handle',handle,'name',name,'pending',pending,
        'source',root_task,'sourceTitle',title) order by (root_task=task_id) desc,pending,lower(name),root_task,handle),'[]')
      into roster from entries;
  end if;
  return jsonb_build_object('owner',owner_name,'canManage',access_row.owner_id=viewer,'entries',roster);
end $$;

create function public.zero_remove_task_access(task_id text,handle uuid,pending boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare viewer uuid:=zero_private.caller(); target uuid; removed uuid;
begin
  perform pg_advisory_xact_lock(20817,5);
  select p.id into target from zero_private.projects p where p.root_task=task_id and p.owner_id=viewer;
  if target is null then raise exception 'zero_scope'; end if;
  if pending then
    delete from zero_private.invites i where i.project=target and i.token=handle and i.accepted_by is null;
  else
    delete from zero_private.members m where m.project=target and m.grant_id=handle and m.person<>viewer
      returning m.person into removed;
    if removed is not null then
      delete from zero_private.invites i where i.project=target and (i.accepted_by=removed or
        i.email=(select lower(u.email) from auth.users u where u.id=removed));
    end if;
  end if;
  -- A stale pending handle cannot remove a membership that was accepted meanwhile.
  return public.zero_task_sharing(task_id);
end $$;

-- A device can return with offline edits after losing a grant. Keep unrelated edits
-- and redirect overlapping grants to the same underlying task before the normal merge.
create function zero_private.after_revocation(viewer uuid, changes jsonb, lost text[]) returns jsonb
language sql stable set search_path='' as $$
  with recursive visible as materialized (select * from zero_private.task_access(viewer)),
  batch as materialized (
    select x.item,x.ord,x.item->>'id' as id,x.item->>'kind' as kind,
      x.item->'after'->>'parentTaskId' as parent,x.item->>'project'=any(lost) as stale,
      nullif(x.item->'before','null') is null as fresh
    from jsonb_array_elements(changes) with ordinality x(item,ord)
  ), lost_tasks(id) as (
    select b.id from batch b left join visible v on v.task=b.id
      where b.kind='tasks' and (
        (b.stale and not exists(select from zero_private.projects p
           where p.id::text=b.item->>'project' and p.storage_scope=v.store))
        or (b.fresh and b.parent is not null and not exists(select from visible a where a.task=b.parent)
          and not exists(select from batch n where n.kind='tasks' and n.id=b.parent and n.fresh))
        or (b.fresh and b.id ~ '^zr1:[0-9]+:.' and not exists(select from visible a
          where regexp_replace(a.task,'^zr1:[0-9]+:','')=regexp_replace(b.id,'^zr1:[0-9]+:',''))
          and not exists(select from batch n where n.kind='tasks' and n.id=regexp_replace(b.id,'^zr1:[0-9]+:','') and n.fresh)))
    union
    select b.id from batch b join lost_tasks t on b.parent=t.id where b.kind='tasks' and b.fresh
  )
  select coalesce(jsonb_agg(case when b.kind='tasks' and b.stale
      then b.item||jsonb_build_object('project',v.grants[1]) else b.item end order by b.ord),'[]')
    from batch b left join visible v on b.kind='tasks' and v.task=b.id
    where b.kind<>'tasks' or not exists(select from lost_tasks t where t.id=b.id)
$$;

alter function public.zero_sync(jsonb,jsonb) rename to sync_inbox;
alter function public.sync_inbox(jsonb,jsonb) set schema zero_private;
revoke all on function zero_private.sync_inbox(jsonb,jsonb),zero_private.after_revocation(uuid,jsonb,text[]) from public,anon,authenticated;
create function public.zero_sync(changes jsonb default '[]',known jsonb default '{}') returns jsonb
language plpgsql security definer set search_path='' as $$
declare viewer uuid:=zero_private.caller(); lost text[];
begin
  if jsonb_array_length(changes)>0 then
    perform pg_advisory_xact_lock(20817,5);
    select array_agg(k) into lost from jsonb_object_keys(known) k where k<>viewer::text
      and not exists(select from zero_private.members m where m.person=viewer and m.project::text=k);
    if lost is not null then changes:=zero_private.after_revocation(viewer,changes,lost); end if;
  end if;
  return zero_private.sync_inbox(changes,known);
end $$;
revoke all on function public.zero_sync(jsonb,jsonb),public.zero_task_sharing(text),public.zero_remove_task_access(text,uuid,boolean) from public,anon;
grant execute on function public.zero_sync(jsonb,jsonb),public.zero_task_sharing(text),public.zero_remove_task_access(text,uuid,boolean) to authenticated;
