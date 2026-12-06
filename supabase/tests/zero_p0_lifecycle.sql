-- Synthetic users and all P0 account lifecycle / sync mutations roll back together.
begin;
insert into auth.users(id, email, email_confirmed_at) values
  ('85be6f49-037d-47f9-a215-100000000001', 'zero-p0-a@example.test', now()),
  ('85be6f49-037d-47f9-a215-100000000002', 'zero-p0-b@example.test', now());
insert into zero_private.profiles(person, nickname) values
  ('85be6f49-037d-47f9-a215-100000000001', 'P0Alpha'),
  ('85be6f49-037d-47f9-a215-100000000002', 'P0Beta');
set local role authenticated;
do $$
declare
  a uuid := '85be6f49-037d-47f9-a215-100000000001';
  b uuid := '85be6f49-037d-47f9-a215-100000000002';
  token uuid;
  synced jsonb;
  i integer;
begin
  perform set_config('request.jwt.claim.sub', a::text, true);

  -- 1. Nickname validation, uniqueness, and successful update
  begin
    perform public.zero_update_nickname('bad@name');
    raise exception 'accepted invalid nickname';
  exception when others then
    if sqlerrm <> 'zero_nickname_invalid' then raise; end if;
  end;
  begin
    perform public.zero_update_nickname('p0beta');
    raise exception 'accepted duplicate nickname';
  exception when others then
    if sqlerrm <> 'zero_nickname_taken' then raise; end if;
  end;
  if public.zero_update_nickname('  P0AlphaUpdated  ') <> 'P0AlphaUpdated' then
    raise exception 'nickname update mismatch';
  end if;

  -- 2. Flattened zero_sync + _sharing + invitations + member self-leave
  perform public.zero_sync('[{"kind":"tasks","id":"proj","after":{"id":"proj","title":"Shared Project"}}]');
  perform public.zero_invite_person('proj', b);

  perform set_config('request.jwt.claim.sub', b::text, true);
  synced := public.zero_sync('[]', '{"_sharing":""}');
  if jsonb_array_length(synced->'invitations') <> 1 then
    raise exception 'missing pending invitation';
  end if;
  if (synced->'invitations'->0->>'sender') <> 'P0AlphaUpdated' then
    raise exception 'updated nickname not reflected in invitation sender';
  end if;
  token := (synced->'invitations'->0->>'token')::uuid;
  perform public.zero_join(token);
  synced := public.zero_sync('[]', '{"_sharing":""}');
  if synced->'sharedTaskIds' is distinct from '["proj"]'::jsonb then
    raise exception 'sharedTaskIds mismatch after join';
  end if;

  -- Member leaves shared branch; owner cannot leave own task
  if not public.zero_leave_task_access('proj') then
    raise exception 'leave returned false';
  end if;
  synced := public.zero_sync('[]', synced->'versions');
  if synced->'sharedTaskIds' is distinct from '[]'::jsonb then
    raise exception 'sharedTaskIds not cleared after leave';
  end if;
  begin
    perform public.zero_join(token);
    raise exception 'rejoined with stale token after leaving';
  exception when others then
    if sqlerrm <> 'zero_invitation' then raise; end if;
  end;

  -- 3. Recipient lookup rate limiting (20 allowed, 21st raises zero_rate_limit)
  for i in 1..20 loop
    if (public.zero_find_recipient('P0AlphaUpdated')->>'id')::uuid <> a then
      raise exception 'lookup mismatch';
    end if;
  end loop;
  begin
    perform public.zero_find_recipient('P0AlphaUpdated');
    raise exception 'rate limit not enforced';
  exception when others then
    if sqlerrm <> 'zero_rate_limit' then raise; end if;
  end;

  -- 4. PostgREST HTTP mode: missed lookups commit hits and trigger 429 on the 21st
  perform set_config('request.jwt.claim.sub', a::text, true);
  perform set_config('request.method', 'POST', true);
  for i in 1..20 loop
    synced := public.zero_find_recipient('nonexistent-user-' || i);
    if synced is distinct from jsonb_build_object('message', 'zero_recipient')
       or current_setting('response.status', true) <> '400' then
      raise exception 'expected HTTP 400 zero_recipient on missed lookup %', i;
    end if;
  end loop;
  synced := public.zero_find_recipient('nonexistent-user-21');
  if synced is distinct from jsonb_build_object('message', 'zero_rate_limit')
     or current_setting('response.status', true) <> '429' then
    raise exception 'expected HTTP 429 zero_rate_limit on 21st lookup';
  end if;
  perform set_config('request.method', '', true);
  perform set_config('response.status', '', true);

  -- 5. Owner cannot leave own project, but can delete account cleanly
  begin
    perform public.zero_leave_task_access('proj');
    raise exception 'owner allowed to leave own project';
  exception when others then
    if sqlerrm <> 'zero_scope' then raise; end if;
  end;
  if not public.zero_delete_account() then
    raise exception 'delete account returned false';
  end if;
end $$;
-- The client calls the deletion RPC. Only the fixture administrator may inspect auth.users.
reset role;
do $$ begin
  if exists (select from auth.users where id = '85be6f49-037d-47f9-a215-100000000001') then
    raise exception 'auth user still exists after delete';
  end if;
end $$;
rollback;
