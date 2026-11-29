-- ZERO's five-seat pilot. All application tables are private to the RPCs below.
create schema zero_private;
revoke all on schema zero_private from public, anon, authenticated;

create table zero_private.testers (
  seat smallint primary key check (seat between 1 and 5),
  email text not null unique check (email = lower(trim(email)) and email <> '')
);
create table zero_private.projects (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users,
  root_task text not null
);
create table zero_private.members (
  project uuid not null references zero_private.projects on delete cascade,
  person uuid not null references auth.users on delete cascade,
  primary key(project, person)
);
create table zero_private.invites (
  token uuid primary key default gen_random_uuid(),
  project uuid not null references zero_private.projects on delete cascade,
  email text not null,
  expires_at timestamptz not null default now() + interval '7 days',
  accepted_by uuid references auth.users,
  unique(project,email)
);
create table zero_private.records (
  scope uuid not null,
  kind text not null,
  id text not null,
  body jsonb not null,
  primary key(scope,kind,id)
);
create table zero_private.versions (scope uuid primary key, revision bigint not null);

alter table zero_private.testers enable row level security;
alter table zero_private.projects enable row level security;
alter table zero_private.members enable row level security;
alter table zero_private.invites enable row level security;
alter table zero_private.records enable row level security;
alter table zero_private.versions enable row level security;

create function zero_private.caller() returns uuid language plpgsql stable set search_path = '' as $$
#variable_conflict use_variable
declare person uuid := auth.uid();
begin
  if not exists (select from auth.users u join zero_private.testers t on t.email=lower(u.email)
                 where u.id=person and u.email_confirmed_at is not null) then
    raise exception 'zero_access' using errcode='42501';
  end if;
  return person;
end $$;

create function zero_private.bump(target uuid) returns void language sql set search_path = '' as $$
  insert into zero_private.versions values(target,1)
  on conflict(scope) do update set revision=zero_private.versions.revision+1
$$;

create function zero_private.shared_fields(task jsonb) returns jsonb language sql immutable set search_path = '' as $$
  select coalesce(jsonb_object_agg(key,value),'{}') from jsonb_each(task)
  where key = any(array['id','parentTaskId','title','description','priority','isCompleted','completedAt',
    'dueDate','isAllDay','recurrenceRule','recurrenceAnchor','firstStep','estimatedMinutes',
    'sortOrder','createdAt','updatedAt','isDeleted','projectStartMonth'])
$$;

create function zero_private.save_record(target uuid, category text, ident text, payload jsonb)
returns void language plpgsql set search_path = '' as $$
begin
  if payload is null then
    delete from zero_private.records where (scope,kind,id)=(target,category,ident);
  else
    insert into zero_private.records values(target,category,ident,payload)
    on conflict(scope,kind,id) do update set body=excluded.body;
  end if;
  perform zero_private.bump(target);
end $$;

-- Compare original field values, so independent edits merge and retries are idempotent.
create function zero_private.merge_record(previous jsonb, edited jsonb, current_row jsonb)
returns jsonb language plpgsql immutable set search_path = '' as $$
declare merged jsonb:=current_row; field text;
begin
  if current_row is not distinct from edited or previous is not distinct from current_row then return edited; end if;
  if previous is null or edited is null or current_row is null then raise exception 'zero_conflict'; end if;
  for field in select jsonb_object_keys(previous || edited) loop
    if previous->field is not distinct from edited->field then continue; end if;
    if field='updatedAt' then
      merged:=merged || jsonb_build_object(field,greatest(current_row->field,edited->field));
    elsif current_row->field is not distinct from previous->field or current_row->field is not distinct from edited->field then
      merged:=merged - field;
      if edited ? field then merged:=merged || jsonb_build_object(field,edited->field); end if;
    else raise exception 'zero_conflict';
    end if;
  end loop;
  return merged;
end $$;

create function public.zero_sync(changes jsonb default '[]', known jsonb default '{}')
returns jsonb language plpgsql security definer set search_path = '' as $$
#variable_conflict use_variable
declare person uuid:=zero_private.caller(); scope_id uuid; parent_scope uuid; category text; ident text;
  item jsonb; previous jsonb; edited jsonb; current_row jsonb; merged jsonb; common jsonb;
  overlay jsonb; series_id text; versions jsonb; rows_json jsonb; root_id text;
begin
  -- Serialize short beta transactions, including invite acceptance and sharing.
  perform pg_advisory_xact_lock(20817,5);
  for item in select value from jsonb_array_elements(changes) loop
    category:=item->>'kind'; ident:=item->>'id';
    previous:=nullif(item->'before','null'); edited:=nullif(item->'after','null');
    if category is null or category not in ('tasks','folders','tags','tagPlaces','taskTagCrossRefs','taskAttachments','focusSessions')
       or coalesce(ident,'')='' or (edited is not null and jsonb_typeof(edited)<>'object') then raise exception 'zero_invalid'; end if;
    if edited is not null and ident is distinct from (case category
        when 'taskAttachments' then edited->>'taskId'
        when 'taskTagCrossRefs' then (octet_length(edited->>'taskId')::text || ':' || (edited->>'taskId') || (edited->>'tagId'))
        else edited->>'id' end) then raise exception 'zero_invalid'; end if;
    scope_id:=person;
    if category='tasks' then
      select r.scope into scope_id from zero_private.records r where r.kind='tasks' and r.id=ident
        and (r.scope=person or exists(select from zero_private.members m where m.person=person and m.project=r.scope));
      if edited is not null and (jsonb_typeof(edited->'title') is distinct from 'string' or
         length(trim(edited->>'title'))=0) then raise exception 'zero_invalid'; end if;
      if scope_id is null and item->>'project' is not null then
        select m.project into scope_id from zero_private.members m
          where m.person=person and m.project::text=item->>'project';
        if not found then raise exception 'zero_access'; end if;
      end if;
      if edited->>'parentTaskId' is not null then
        select r.scope into parent_scope from zero_private.records r where r.kind='tasks' and r.id=edited->>'parentTaskId'
          and (r.scope=person or exists(select from zero_private.members m where m.person=person and m.project=r.scope));
        if parent_scope is null or (scope_id is not null and scope_id<>parent_scope) then raise exception 'zero_scope'; end if;
        scope_id:=coalesce(scope_id,parent_scope);
      end if;
      series_id:=case when ident ~ '^zr1:[0-9]+:.' then regexp_replace(ident,'^zr1:[0-9]+:','') end;
      if scope_id is null and edited->>'parentTaskId' is null and series_id is not null then
        select p.id into scope_id from zero_private.projects p join zero_private.members m on m.project=p.id
          where m.person=person and regexp_replace(p.root_task,'^zr1:[0-9]+:','')=series_id;
      end if;
      scope_id:=coalesce(scope_id,person);
      if item->>'project' is not null and scope_id::text<>item->>'project' then raise exception 'zero_access'; end if;
    end if;
    select r.body into current_row from zero_private.records r where (r.scope,r.kind,r.id)=(scope_id,category,ident);
    if scope_id<>person then
      select p.root_task into strict root_id from zero_private.projects p where p.id=scope_id;
      if edited is not null and ((edited->>'parentTaskId' is null) <> (root_id=ident or coalesce(series_id=regexp_replace(root_id,'^zr1:[0-9]+:',''),false))) then raise exception 'zero_scope'; end if;
      if root_id=ident and (edited is null or coalesce((edited->>'isDeleted')::boolean,false)) and
          not exists(select from zero_private.projects p where p.id=scope_id and p.owner_id=person) then raise exception 'zero_access'; end if;
      select body into overlay from zero_private.records where (scope,kind,id)=(person,'overlay:'||scope_id::text,ident);
      if current_row is not null then current_row:=current_row || coalesce(overlay,'{}'); end if;
    end if;
    -- An independently generated second copy of the same recurring tree must
    -- not append duplicate children. A replay contains only already-saved IDs.
    if category='tasks' and ident ~ '^zr1:[0-9]+:.' and previous is null and current_row is not null and
       exists(select from jsonb_array_elements(changes) c where c->>'kind'='tasks'
        and c->'after'->>'parentTaskId'=ident and nullif(c->'before','null') is null and
        not exists(select from zero_private.records r where (r.scope,r.kind,r.id)=(scope_id,'tasks',c->>'id'))) then
      raise exception 'zero_conflict';
    end if;
    merged:=zero_private.merge_record(previous,edited,current_row);
    if current_row is not distinct from merged then continue; end if;
    if scope_id=person then perform zero_private.save_record(person,category,ident,merged);
    else
      common:=case when merged is null then null else zero_private.shared_fields(merged) end;
      if zero_private.shared_fields(current_row) is distinct from common then
        perform zero_private.save_record(scope_id,category,ident,common);
      end if;
      perform zero_private.save_record(person,'overlay:'||scope_id::text,ident,
        case when merged is null then null else merged - array(select jsonb_object_keys(common)) end);
    end if;
  end loop;
  -- A parent move must not form a cycle, even if two offline moves were valid separately.
  if exists (select from jsonb_array_elements(changes) c where c->>'kind'='tasks' and
       (c->'before'->>'parentTaskId' is distinct from c->'after'->>'parentTaskId')) then
    if exists (with recursive chain as (
      select r.scope,r.id,r.body->>'parentTaskId' as parent,array[r.id] as path,false as cycle
      from zero_private.records r where r.kind='tasks' and r.id in
        (select c->>'id' from jsonb_array_elements(changes) c where c->>'kind'='tasks')
        and (r.scope=person or exists(select from zero_private.members m where m.project=r.scope and m.person=person))
      union all select c.scope,r.id,r.body->>'parentTaskId',c.path||r.id,r.id=any(c.path)
        from chain c join zero_private.records r on (r.scope,r.kind,r.id)=(c.scope,'tasks',c.parent)
        where not c.cycle
    ) select from chain where cycle) then raise exception 'zero_scope'; end if;
  end if;
  select coalesce(jsonb_object_agg(s.id,coalesce(v.revision,0)),'{}') into versions
    from (select person id union select project from zero_private.members m where m.person=person) s
    left join zero_private.versions v on v.scope=s.id;
  if versions=known and changes='[]' then return jsonb_build_object('versions',versions); end if;
  select coalesce(jsonb_agg(jsonb_build_object('kind',r.kind,'id',r.id,
    'project',case when r.scope<>person then r.scope end,
    'body',r.body || coalesce(o.body,'{}'))),'[]') into rows_json
    from zero_private.records r left join zero_private.records o on r.scope<>person and
      (o.scope,o.kind,o.id)=(person,'overlay:'||r.scope::text,r.id)
    where (r.scope=person and r.kind not like 'overlay:%')
       or exists(select from zero_private.members m where m.project=r.scope and m.person=person);
  return jsonb_build_object('versions',versions,'rows',rows_json);
end $$;

create function public.zero_invite(task_id text, recipient text) returns uuid
language plpgsql security definer set search_path = '' as $$
#variable_conflict use_variable
declare person uuid:=zero_private.caller(); target uuid; row_data record; shared jsonb; invitation uuid;
begin
  perform pg_advisory_xact_lock(20817,5);
  if not exists(select from zero_private.testers where email=lower(trim(recipient))) then raise exception 'zero_recipient'; end if;
  select id into target from zero_private.projects where owner_id=person and root_task=task_id;
  if target is null then
    if not exists(select from zero_private.records where (scope,kind,id)=(person,'tasks',task_id)
      and body->>'parentTaskId' is null and not coalesce((body->>'isDeleted')::boolean,false)) then raise exception 'zero_scope'; end if;
    insert into zero_private.projects(owner_id,root_task) values(person,task_id) returning id into target;
    insert into zero_private.members values(target,person);
    for row_data in with recursive tree as (
      select id,body from zero_private.records where (scope,kind,id)=(person,'tasks',task_id)
      union select r.id,r.body from zero_private.records r join tree on r.body->>'parentTaskId'=tree.id
        where r.scope=person and r.kind='tasks' and not coalesce((r.body->>'isDeleted')::boolean,false)
    ) select * from tree loop
      shared:=zero_private.shared_fields(row_data.body);
      perform zero_private.save_record(target,'tasks',row_data.id,shared);
      perform zero_private.save_record(person,'overlay:'||target::text,row_data.id,row_data.body - array(select jsonb_object_keys(shared)));
      perform zero_private.save_record(person,'tasks',row_data.id,null);
    end loop;
  end if;
  if not exists(select from zero_private.records where (scope,kind,id)=(target,'tasks',task_id)
    and not coalesce((body->>'isDeleted')::boolean,false)) then raise exception 'zero_scope'; end if;
  insert into zero_private.invites(project,email) values(target,lower(trim(recipient)))
    on conflict(project,email) do update set token=gen_random_uuid(),expires_at=now()+interval '7 days',accepted_by=null
    returning token into invitation;
  return invitation;
end $$;

create function public.zero_join(invitation uuid) returns uuid language plpgsql security definer set search_path = '' as $$
#variable_conflict use_variable
declare person uuid:=zero_private.caller(); entry zero_private.invites;
begin
  perform pg_advisory_xact_lock(20817,5);
  select i.* into entry from zero_private.invites i join auth.users u on lower(u.email)=i.email
    where i.token=invitation and u.id=person and i.expires_at>now();
  if not found or (entry.accepted_by is not null and entry.accepted_by<>person) then raise exception 'zero_invitation'; end if;
  if not exists(select from zero_private.projects p join zero_private.records r on
    (r.scope,r.kind,r.id)=(p.id,'tasks',p.root_task) where p.id=entry.project
    and not coalesce((r.body->>'isDeleted')::boolean,false)) then raise exception 'zero_invitation'; end if;
  if exists(select from zero_private.records a join zero_private.records b on b.kind='tasks' and b.id=a.id
      where a.scope=entry.project and a.kind='tasks' and b.scope<>entry.project
      and (b.scope=person or exists(select from zero_private.members m where m.person=person and m.project=b.scope))) then
    raise exception 'zero_conflict';
  end if;
  insert into zero_private.members values(entry.project,person) on conflict do nothing;
  update zero_private.invites set accepted_by=person where token=invitation;
  return entry.project;
end $$;

revoke all on all functions in schema zero_private from public, anon, authenticated;
revoke all on function public.zero_sync(jsonb,jsonb),public.zero_invite(text,text),public.zero_join(uuid) from public, anon;
grant execute on function public.zero_sync(jsonb,jsonb),public.zero_invite(text,text),public.zero_join(uuid) to authenticated;
