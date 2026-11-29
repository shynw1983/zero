-- Legacy invite links and in-app invitations share the same email-bound grant.
create index invites_pending_recipient on zero_private.invites(email,expires_at)
  where accepted_by is null;

create function public.zero_send_invitation(task_id text,recipient text) returns boolean
language plpgsql security definer set search_path = '' as $$
declare viewer uuid:=zero_private.caller(); target uuid; address text:=lower(trim(recipient));
begin
  perform pg_advisory_xact_lock(20817,5);
  if not exists(select from zero_private.testers t where t.email=address) then raise exception 'zero_recipient'; end if;
  select p.id into target from zero_private.projects p join zero_private.records r
    on (r.scope,r.kind,r.id)=(p.storage_scope,'tasks',p.root_task)
    where p.owner_id=viewer and p.root_task=task_id and not coalesce((r.body->>'isDeleted')::boolean,false);
  if target is not null then
    if exists(select from zero_private.members m join auth.users u on u.id=m.person
              where m.project=target and lower(u.email)=address) then return false; end if;
    if exists(select from zero_private.invites i where i.project=target and i.email=address
              and i.accepted_by is null and i.expires_at>now()) then return true; end if;
  end if;
  -- This performs the ownership and active-task check on the first send as well.
  perform public.zero_invite(task_id,address);
  return not exists(select from auth.users u where u.id=viewer and lower(u.email)=address);
end $$;

-- Piggyback on the regular foreground sync, including its revision-only replies.
alter function public.zero_sync(jsonb,jsonb) set schema zero_private;
revoke all on function zero_private.zero_sync(jsonb,jsonb) from public,anon,authenticated;
create function public.zero_sync(changes jsonb default '[]',known jsonb default '{}') returns jsonb
language plpgsql security definer set search_path = '' as $$
declare snapshot jsonb; pending jsonb;
begin
  snapshot:=zero_private.zero_sync(changes,known);
  select coalesce(jsonb_agg(jsonb_build_object('token',i.token,'title',r.body->>'title','sender',sender.email)
    order by i.expires_at,i.token),'[]'::jsonb) into pending
    from auth.users me join zero_private.invites i on i.email=lower(me.email)
    join zero_private.projects p on p.id=i.project
    join auth.users sender on sender.id=p.owner_id
    join zero_private.records r on (r.scope,r.kind,r.id)=(p.storage_scope,'tasks',p.root_task)
    where me.id=auth.uid() and i.accepted_by is null and i.expires_at>now()
      and not coalesce((r.body->>'isDeleted')::boolean,false)
      and not exists(select from zero_private.members m where m.project=p.id and m.person=me.id);
  return snapshot||jsonb_build_object('invitations',pending);
end $$;

revoke all on function public.zero_sync(jsonb,jsonb),public.zero_send_invitation(text,text) from public,anon;
grant execute on function public.zero_sync(jsonb,jsonb),public.zero_send_invitation(text,text) to authenticated;
