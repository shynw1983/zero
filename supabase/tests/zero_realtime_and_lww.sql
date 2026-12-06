-- Local test database only. Verifies field-level LWW merge and public.zero_sync_signals RLS.
begin;
insert into auth.users(id, email, email_confirmed_at) values
  ('00000000-0000-4000-8000-000000000101', 'lww-a@example.test', now()),
  ('00000000-0000-4000-8000-000000000102', 'lww-b@example.test', now());
insert into zero_private.profiles(person, nickname)
  select id, split_part(email, '@', 1) from auth.users
  where email in ('lww-a@example.test', 'lww-b@example.test');

set local role authenticated;
do $$
declare
  a uuid := '00000000-0000-4000-8000-000000000101';
  b uuid := '00000000-0000-4000-8000-000000000102';
  base jsonb := '{"id":"t1","title":"Draft","priority":4,"updatedAt":1000}';
  res jsonb;
  sig_rev bigint;
  b_count int;
  project_scope uuid;
  invite_token uuid;
begin
  perform set_config('request.jwt.claim.sub', a::text, true);
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','t1','after',base)), '{}');

  select revision into sig_rev from public.zero_sync_signals where scope = a;
  if sig_rev is null or sig_rev < 1 then
    raise exception 'expected zero_sync_signals row for scope a';
  end if;

  -- Device 1 updates title at t=2000
  perform public.zero_sync(jsonb_build_array(jsonb_build_object(
    'kind','tasks','id','t1','before',base,
    'after','{"id":"t1","title":"Newer Server","priority":4,"updatedAt":2000}'::jsonb
  )), '{}');

  -- Device 2 offline edit at t=1500 touches same field (title) AND another field (priority):
  -- title must stay "Newer Server", priority merges to 1!
  res := public.zero_sync(jsonb_build_array(jsonb_build_object(
    'kind','tasks','id','t1','before',base,
    'after','{"id":"t1","title":"Stale Device","priority":1,"updatedAt":1500}'::jsonb
  )), '{}');
  if (select r->'body'->>'title' from jsonb_array_elements(res->'rows') r where r->>'id'='t1') <> 'Newer Server' then
    raise exception 'older LWW edit overwrote newer title';
  end if;
  if (select (r->'body'->>'priority')::int from jsonb_array_elements(res->'rows') r where r->>'id'='t1') <> 1 then
    raise exception 'independent priority field failed to merge';
  end if;

  -- Newer LWW edit at t=3000 wins over t=2000
  res := public.zero_sync(jsonb_build_array(jsonb_build_object(
    'kind','tasks','id','t1','before',base,
    'after','{"id":"t1","title":"Latest Device","priority":1,"updatedAt":3000}'::jsonb
  )), '{}');
  if (select r->'body'->>'title' from jsonb_array_elements(res->'rows') r where r->>'id'='t1') <> 'Latest Device' then
    raise exception 'newer LWW edit failed to win';
  end if;

  -- Exact timestamp tie on same field must still raise zero_conflict
  begin
    perform public.zero_sync(jsonb_build_array(jsonb_build_object(
      'kind','tasks','id','t1','before',base,
      'after','{"id":"t1","title":"Tie Device","priority":1,"updatedAt":3000}'::jsonb
    )), '{}');
    raise exception 'tied timestamp conflict missed';
  exception when others then
    if sqlerrm <> 'zero_conflict' then raise; end if;
  end;

  -- RLS check: user b cannot read user a's signal row
  perform set_config('request.jwt.claim.sub', b::text, true);
  select count(*) into b_count from public.zero_sync_signals where scope = a;
  if b_count <> 0 then
    raise exception 'RLS leaked zero_sync_signals across users';
  end if;

  perform set_config('request.jwt.claim.sub', a::text, true);
  perform public.zero_invite_person('t1', b, 'viewer');
  invite_token := (public.zero_task_sharing('t1')->'entries'->0->>'handle')::uuid;
  perform set_config('request.jwt.claim.sub', b::text, true);
  project_scope := public.zero_join(invite_token);
  if not exists(select from public.zero_sync_signals where scope = project_scope)
    then raise exception 'member cannot read shared signal'; end if;
  if exists(select from public.zero_sync_signals where scope = a)
    then raise exception 'membership exposed the owner private signal'; end if;
  perform public.zero_leave_task_access('t1');
  if exists(select from public.zero_sync_signals where scope = project_scope)
    then raise exception 'departing member retained shared signal access'; end if;
end $$;
rollback;
