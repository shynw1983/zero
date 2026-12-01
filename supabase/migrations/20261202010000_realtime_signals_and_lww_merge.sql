-- Server-side field-level LWW merge & privacy-preserving Realtime sync signals.
-- Safe to apply in Supabase Dashboard SQL Editor or via `supabase db push`.

create table if not exists public.zero_sync_signals (
  scope uuid primary key,
  revision bigint not null default 0,
  updated_at timestamptz not null default now()
);

alter table public.zero_sync_signals enable row level security;

revoke all on public.zero_sync_signals from public, anon, authenticated;
grant select on public.zero_sync_signals to authenticated;

drop policy if exists "members watch own or shared scopes" on public.zero_sync_signals;
create policy "members watch own or shared scopes"
  on public.zero_sync_signals
  for select
  to authenticated
  using (
    scope = auth.uid()
    or exists (
      select 1
      from zero_private.members m
      where m.person = auth.uid()
        and m.project = scope
    )
  );

insert into public.zero_sync_signals(scope, revision, updated_at)
select v.scope, v.revision, now()
from zero_private.versions v
on conflict (scope) do update
  set revision = greatest(public.zero_sync_signals.revision, excluded.revision);

do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
     and not exists (
       select 1
       from pg_publication_tables
       where pubname = 'supabase_realtime'
         and schemaname = 'public'
         and tablename = 'zero_sync_signals'
     ) then
    alter publication supabase_realtime add table public.zero_sync_signals;
  end if;
end $$;

create or replace function zero_private.bump(target uuid) returns void
language plpgsql set search_path = '' as $$
declare
  next_rev bigint;
begin
  insert into zero_private.versions(scope, revision) values (target, 1)
  on conflict (scope) do update set revision = zero_private.versions.revision + 1
  returning revision into next_rev;

  insert into public.zero_sync_signals(scope, revision, updated_at)
  values (target, next_rev, now())
  on conflict (scope) do update
    set revision = excluded.revision,
        updated_at = excluded.updated_at;
end $$;

-- Field-level merge with LWW (updatedAt) resolution when two devices edit the same field.
-- Raises 'zero_conflict' only when timestamps are missing or strictly tied.
create or replace function zero_private.merge_record(previous jsonb, edited jsonb, current_row jsonb)
returns jsonb language plpgsql immutable set search_path = '' as $$
declare
  merged jsonb := current_row;
  field text;
  edited_ts bigint := case
    when edited is not null and jsonb_typeof(edited->'updatedAt') = 'number'
      then (edited->>'updatedAt')::bigint
  end;
  current_ts bigint := case
    when current_row is not null and jsonb_typeof(current_row->'updatedAt') = 'number'
      then (current_row->>'updatedAt')::bigint
  end;
begin
  if current_row is not distinct from edited or previous is not distinct from current_row then
    return edited;
  end if;

  if previous is null and edited is not null and current_row is not null then
    if edited_ts is not null and current_ts is not null then
      if edited_ts > current_ts then return edited; end if;
      if edited_ts < current_ts then return current_row; end if;
    end if;
    raise exception 'zero_conflict';
  end if;

  if previous is null or edited is null or current_row is null then
    raise exception 'zero_conflict';
  end if;

  for field in select jsonb_object_keys(previous || edited) loop
    if previous->field is not distinct from edited->field then
      continue;
    end if;
    if field = 'updatedAt' then
      merged := merged || jsonb_build_object(field, greatest(current_row->field, edited->field));
    elsif current_row->field is not distinct from previous->field
       or current_row->field is not distinct from edited->field then
      merged := merged - field;
      if edited ? field then
        merged := merged || jsonb_build_object(field, edited->field);
      end if;
    elsif edited_ts is not null and current_ts is not null and edited_ts > current_ts then
      merged := merged - field;
      if edited ? field then
        merged := merged || jsonb_build_object(field, edited->field);
      end if;
    elsif edited_ts is not null and current_ts is not null and edited_ts < current_ts then
      continue;
    else
      raise exception 'zero_conflict';
    end if;
  end loop;
  return merged;
end $$;
