-- Use transaction time for queue tests. Calendar examples use fixed local dates.
begin;
create function pg_temp.ms(stamp timestamptz) returns bigint language sql immutable as $$
  select (extract(epoch from stamp)*1000)::bigint
$$;
do $$
declare sample record; expected bigint;
begin
  for sample in select * from (values
    ('2026-03-07 09:00-05','FREQ=DAILY','America/New_York','2026-03-08 09:00-04'),
    ('2026-10-31 01:30-04','FREQ=DAILY','America/New_York','2026-11-01 01:30-04'),
    ('2026-12-01 09:00+09','FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR','Asia/Tokyo','2026-12-14 09:00+09'),
    ('2026-01-31 10:00+00','FREQ=MONTHLY;BYMONTHDAY=-1','UTC','2026-02-28 10:00+00'),
    ('2024-02-29 10:00+00','FREQ=YEARLY','UTC','2025-02-28 10:00+00')
  ) e(anchor,rule,zone,target) loop
    expected := pg_temp.ms(sample.target::timestamptz);
    if (select array_agg(v) from zero_private.event_push_starts(pg_temp.ms(sample.anchor::timestamptz),sample.rule,
        sample.zone,expected-60000,expected+60000) v) is distinct from array[expected]
      then raise exception 'missing occurrence % %', sample.rule, sample.target; end if;
  end loop;
  expected := pg_temp.ms('2026-12-07 09:00+09');
  if exists(select from zero_private.event_push_starts(pg_temp.ms('2026-12-01 09:00+09'),
      'FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR','Asia/Tokyo',expected,expected))
    then raise exception 'off-week occurrence'; end if;
end $$;

insert into auth.users(id,email,email_confirmed_at) values
 ('ed623330-0000-4000-8000-000000000001','delivery@example.test',now());
insert into zero_private.profiles(person,nickname) values ('ed623330-0000-4000-8000-000000000001','delivery');
do $$
declare
  person_id uuid := 'ed623330-0000-4000-8000-000000000001';
  first_receipt uuid := gen_random_uuid(); retry_receipt uuid := gen_random_uuid();
  due_at bigint := pg_temp.ms(now()-interval '59 minutes');
  claimed jsonb; sent_key text; retry_key text; event_start bigint := pg_temp.ms(now()-interval '2 days 10 minutes');
begin
  perform set_config('request.jwt.claim.sub',person_id::text,true);
  perform public.zero_register_bound_push('https://web.push.apple.com/first','test','test','','UTC');
  perform public.zero_register_bound_push('https://web.push.apple.com/second','test','test','','Asia/Tokyo');
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','zr1:7:a','after',
    jsonb_build_object('id','zr1:7:a','title','Fixture','reminderAt',due_at,'extraReminders',
      jsonb_build_array(pg_temp.ms(now()-interval '61 minutes'),pg_temp.ms(now()+interval '1 minute'))))));
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','calendarEvents','id','series','after',
    jsonb_build_object('id','series','title','Daily','startMillis',event_start,'reminderMinutesBefore',15,'recurrenceRule','FREQ=DAILY'))));
  claimed := public.zero_internal_claim_pushes(first_receipt);
  if jsonb_array_length(claimed)<>4 or (select count(*) from jsonb_array_elements(claimed) v
      where v->>'kind'='event' and (v->>'triggerAt')::bigint=event_start+172800000-900000)<>2
    then raise exception 'incorrect catch-up or recurring targets %',claimed; end if;
  if public.zero_internal_claim_pushes(retry_receipt)<>'[]' then raise exception 'overlapping claims'; end if;
  select v->>'dedupeKey' into sent_key from jsonb_array_elements(claimed) v where v->>'kind'='task'
    and v->'subscriptions'->0->>'endpoint'='https://web.push.apple.com/first';
  select v->>'dedupeKey' into retry_key from jsonb_array_elements(claimed) v where v->>'kind'='task' and v->>'dedupeKey'<>sent_key;
  perform public.zero_internal_finish_pushes(first_receipt,array(select v->>'dedupeKey' from jsonb_array_elements(claimed) v
    where v->>'dedupeKey'<>retry_key),'{}');
  update zero_private.push_sent set lease_until=now()-interval '1 second' where dedupe_key=retry_key;
  claimed := public.zero_internal_claim_pushes(retry_receipt);
  if jsonb_array_length(claimed)<>1 or claimed->0->>'dedupeKey' is distinct from retry_key then raise exception 'retry targets'; end if;
  perform public.zero_internal_finish_pushes(first_receipt,'{}',array[retry_key]);
  if (select count(*) from zero_private.push_subscriptions where person=person_id)<>2 then raise exception 'stale receipt'; end if;
  perform public.zero_internal_finish_pushes(retry_receipt,'{}',array[retry_key]);
  if (select count(*) from zero_private.push_subscriptions where person=person_id)<>1
    or not exists(select from zero_private.push_sent where dedupe_key=sent_key and receipt is null)
    then raise exception 'incorrect endpoint pruning or success marker'; end if;
  delete from zero_private.push_sent where dedupe_key=sent_key;
  insert into zero_private.push_sent(dedupe_key) values ('task:'||person_id||':zr1:7:a:'||due_at);
  if public.zero_internal_due_pushes()<>'[]' then raise exception 'legacy marker ignored'; end if;
  if has_function_privilege('authenticated','public.zero_internal_claim_pushes(uuid,integer)','EXECUTE')
    or has_function_privilege('anon','public.zero_internal_finish_pushes(uuid,text[],text[])','EXECUTE')
    then raise exception 'delivery RPC permissions'; end if;
end $$;
rollback;
