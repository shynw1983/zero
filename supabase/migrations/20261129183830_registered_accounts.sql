create table zero_private.profiles (
  person uuid primary key references auth.users on delete cascade,
  nickname text check (nickname=btrim(nickname) and char_length(nickname) between 1 and 32 and nickname !~ '[@[:cntrl:]]')
);
alter table zero_private.profiles enable row level security;
revoke all on zero_private.profiles from public,anon,authenticated;
create unique index profiles_nickname on zero_private.profiles(lower(nickname));

-- Preserve the existing registered accounts and their old-client sync during upgrade.
-- New registrations only get a profile when their verified owner chooses a nickname.
insert into zero_private.profiles(person) select u.id from auth.users u
  join zero_private.testers t on lower(u.email)=t.email where u.email_confirmed_at is not null;

create function zero_private.verified_account() returns uuid language plpgsql stable set search_path='' as $$
declare viewer uuid:=auth.uid();
begin
  if not exists(select from auth.users u where u.id=viewer and u.email is not null and u.email_confirmed_at is not null) then
    raise exception 'zero_access' using errcode='42501';
  end if;
  return viewer;
end $$;
create or replace function zero_private.caller() returns uuid language plpgsql stable set search_path='' as $$
declare viewer uuid:=zero_private.verified_account();
begin
  if not exists(select from zero_private.profiles p where p.person=viewer) then raise exception 'zero_profile_required' using errcode='42501'; end if;
  return viewer;
end $$;

create function public.zero_profile() returns jsonb language plpgsql security definer stable set search_path='' as $$
declare viewer uuid:=zero_private.verified_account();
begin
  return jsonb_build_object('nickname',(select p.nickname from zero_private.profiles p where p.person=viewer));
end $$;

create function public.zero_register_profile(nickname text) returns text language plpgsql security definer set search_path='' as $$
declare viewer uuid:=zero_private.verified_account(); chosen text:=btrim(nickname); registered text;
begin
  if chosen is null or char_length(chosen) not between 1 and 32 or chosen ~ '[@[:cntrl:]]' then raise exception 'zero_nickname_invalid'; end if;
  insert into zero_private.profiles as p(person,nickname) values(viewer,chosen)
    on conflict(person) do update set nickname=coalesce(p.nickname,excluded.nickname)
    returning p.nickname into registered;
  return registered;
exception when unique_violation then raise exception 'zero_nickname_taken';
end $$;

create function public.zero_find_recipient(lookup text) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare viewer uuid:=zero_private.caller(); found_profile jsonb;
begin
  select jsonb_build_object('id',p.person,'nickname',p.nickname) into found_profile
    from zero_private.profiles p join auth.users u on u.id=p.person
    where p.person<>viewer and p.nickname is not null and u.email_confirmed_at is not null
      and (lower(p.nickname)=lower(trim(lookup)) or lower(u.email)=lower(trim(lookup)));
  if found_profile is null then raise exception 'zero_recipient'; end if;
  return found_profile;
end $$;

create or replace function public.zero_invite(task_id text, recipient text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare viewer uuid:=zero_private.caller(); storage uuid; target uuid; invitation uuid;
begin
  perform pg_advisory_xact_lock(20817,5);
  if not exists(select from auth.users u join zero_private.profiles f on f.person=u.id where lower(u.email)=lower(trim(recipient)) and u.email_confirmed_at is not null) then raise exception 'zero_recipient'; end if;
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

create or replace function public.zero_send_invitation(task_id text,recipient text) returns boolean
language plpgsql security definer set search_path = '' as $$
declare viewer uuid:=zero_private.caller(); target uuid; address text:=lower(trim(recipient));
begin
  perform pg_advisory_xact_lock(20817,5);
  if not exists(select from auth.users u join zero_private.profiles f on f.person=u.id where lower(u.email)=address and u.email_confirmed_at is not null) then raise exception 'zero_recipient'; end if;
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

create function public.zero_invite_person(task_id text,recipient_id uuid) returns boolean
language plpgsql security definer set search_path='' as $$
declare viewer uuid:=zero_private.caller(); address text;
begin
  select u.email into address from auth.users u join zero_private.profiles p on u.id=p.person
    where p.person=recipient_id and p.nickname is not null and u.email_confirmed_at is not null and u.id<>viewer;
  if address is null then raise exception 'zero_recipient'; end if;
  return public.zero_send_invitation(task_id,address);
end $$;

create or replace function public.zero_sync(changes jsonb default '[]',known jsonb default '{}') returns jsonb
language plpgsql security definer set search_path = '' as $$
declare snapshot jsonb; pending jsonb;
begin
  snapshot:=zero_private.zero_sync(changes,known);
  select coalesce(jsonb_agg(jsonb_build_object('token',i.token,'title',r.body->>'title','sender',coalesce(profile.nickname,sender.email))
    order by i.expires_at,i.token),'[]'::jsonb) into pending
    from auth.users me join zero_private.invites i on i.email=lower(me.email)
    join zero_private.projects p on p.id=i.project
    join auth.users sender on sender.id=p.owner_id
    left join zero_private.profiles profile on profile.person=sender.id
    join zero_private.records r on (r.scope,r.kind,r.id)=(p.storage_scope,'tasks',p.root_task)
    where me.id=auth.uid() and i.accepted_by is null and i.expires_at>now()
      and not coalesce((r.body->>'isDeleted')::boolean,false)
      and not exists(select from zero_private.members m where m.project=p.id and m.person=me.id);
  return snapshot||jsonb_build_object('invitations',pending);
end $$;

revoke all on function zero_private.verified_account() from public,anon,authenticated;
revoke all on function public.zero_profile(),public.zero_register_profile(text),public.zero_find_recipient(text),public.zero_invite_person(text,uuid) from public,anon;
grant execute on function public.zero_profile(),public.zero_register_profile(text),public.zero_find_recipient(text),public.zero_invite_person(text,uuid) to authenticated;
