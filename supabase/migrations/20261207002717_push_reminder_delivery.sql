-- Each target calendar follows the device's local dates, including DST.
alter table zero_private.push_subscriptions add column time_zone text not null default 'UTC';
alter table zero_private.push_sent add column receipt uuid, add column lease_until timestamptz;

create function public.zero_register_bound_push(sub_endpoint text, sub_p256dh text, sub_auth text,
  sub_user_agent text, sub_time_zone text) returns boolean
language plpgsql security definer set search_path = '' as $$
begin
  if not exists (select from pg_timezone_names where name = sub_time_zone) then raise exception 'zero_invalid'; end if;
  perform zero_private.register_push(sub_endpoint, sub_p256dh, sub_auth, sub_user_agent, true);
  update zero_private.push_subscriptions set time_zone = sub_time_zone
    where endpoint = trim(sub_endpoint) and person = auth.uid();
  return true;
end $$;
revoke all on function public.zero_register_bound_push(text,text,text,text,text) from public, anon;
grant execute on function public.zero_register_bound_push(text,text,text,text,text) to authenticated;

-- Inspect only the local dates inside the trigger window, even for old series.
create function zero_private.event_push_starts(anchor_ms bigint, rule text, zone text, lo bigint, hi bigint)
returns setof bigint language plpgsql stable set search_path = '' as $$
declare
  anchor timestamp := to_timestamp(anchor_ms / 1000.0) at time zone zone;
  anchor_day date := anchor::date;
  day date := (to_timestamp(lo / 1000.0) at time zone zone)::date;
  last_day date := (to_timestamp(hi / 1000.0) at time zone zone)::date;
  parts jsonb;
  freq text;
  step integer;
  iso_days text[] := array['MO','TU','WE','TH','FR','SA','SU'];
  month_step integer;
  month_end integer;
  target_day integer;
  candidate bigint;
  wall_time timestamp;
  instant timestamptz;
  earlier timestamptz;
  matches boolean;
begin
  if anchor_ms between lo and hi then return next anchor_ms; end if;
  if rule is null or rule = '' or hi <= anchor_ms then return; end if;
  select jsonb_object_agg(split_part(p,'=',1), split_part(p,'=',2)) into parts
    from unnest(string_to_array(regexp_replace(upper(rule),'^RRULE:', ''),';')) p where strpos(p,'=') > 1;
  freq := parts->>'FREQ';
  step := case when parts->>'INTERVAL' ~ '^[0-9]{1,9}$' then greatest(1,(parts->>'INTERVAL')::integer) else 1 end;
  while day <= last_day loop
    if day > anchor_day then
      month_step := (extract(year from day)::integer - extract(year from anchor_day)::integer) * 12
        + extract(month from day)::integer - extract(month from anchor_day)::integer;
      month_end := extract(day from date_trunc('month',day::timestamp) + interval '1 month - 1 day')::integer;
      target_day := case when freq = 'MONTHLY' and parts->>'BYMONTHDAY' = '-1' then month_end
        when freq = 'MONTHLY' and parts->>'BYMONTHDAY' ~ '^([1-9]|[12][0-9]|3[01])$'
          then least(month_end,(parts->>'BYMONTHDAY')::integer)
        else least(month_end,extract(day from anchor_day)::integer) end;
      matches := case freq
        when 'DAILY' then (day - anchor_day) % step = 0
        when 'WEEKLY' then ((day - anchor_day + extract(isodow from anchor_day)::integer - 1) / 7) % step = 0
          and case when coalesce(parts->>'BYDAY','') <> '' then
            iso_days[extract(isodow from day)::integer] = any(string_to_array(parts->>'BYDAY',','))
            else extract(isodow from day) = extract(isodow from anchor_day) end
        when 'MONTHLY' then month_step > 0 and month_step % step = 0 and extract(day from day) = target_day
        when 'YEARLY' then month_step > 0 and month_step % (12::bigint * step) = 0 and extract(day from day) = target_day
        else false end;
      if matches then
        wall_time := day + anchor::time;
        instant := wall_time at time zone zone;
        -- During a fall-back overlap Android and JavaScript use the first occurrence.
        earlier := ((wall_time - interval '1 day') at time zone zone) + interval '24 hours';
        if earlier < instant and (earlier at time zone zone) = wall_time then instant := earlier; end if;
        candidate := (extract(epoch from instant) * 1000)::bigint;
        if candidate between lo and hi then return next candidate; end if;
      end if;
    end if;
    day := day + 1;
  end loop;
end $$;
revoke all on function zero_private.event_push_starts(bigint,text,text,bigint,bigint) from public, anon, authenticated;

create or replace function public.zero_internal_due_pushes(window_minutes integer default 60) returns jsonb
language sql stable security definer set search_path = '' as $$
  with bounds as (
    select (extract(epoch from now())*1000)::bigint as hi,
      (extract(epoch from now())*1000)::bigint - least(60,greatest(1,window_minutes))*60000 as lo
  ), devices as materialized (
    select id,person,endpoint,p256dh,auth,time_zone from zero_private.push_subscriptions where account_bound
  ), tasks as (
    select p.person, r.id,
      case when a.store = p.person then r.body else zero_private.shared_fields(r.body) || coalesce(o.body,'{}') end as body
    from (select distinct person from devices) p cross join lateral zero_private.task_access(p.person) a
    join zero_private.records r on (r.scope,r.kind,r.id)=(a.store,'tasks',a.task)
    left join zero_private.records o on a.store<>p.person and (o.scope,o.kind,o.id)=(p.person,'overlay:'||a.store::text,a.task)
    where not coalesce((r.body->>'isDeleted')::boolean,false) and not coalesce((r.body->>'isCompleted')::boolean,false)
  ), reminders as (
    select t.person,t.id,t.body->>'title' as title,'task' as kind,rem.ts as trigger_at,rem.ts as occurrence,null::text as zone
    from tasks t cross join bounds b cross join lateral (
      select distinct val::bigint as ts from jsonb_array_elements_text(
        jsonb_build_array(t.body->'reminderAt') || case when jsonb_typeof(t.body->'extraReminders')='array'
        then t.body->'extraReminders' else '[]'::jsonb end) val where val ~ '^[0-9]{1,15}$'
    ) rem where rem.ts between b.lo and b.hi and not coalesce((t.body->>'reminderDisabled')::boolean,false)
    union all
    select p.person,r.id,r.body->>'title','event',occ - lead_ms,occ,p.time_zone
    from (select distinct person,time_zone from devices) p
    join zero_private.records r on r.scope=p.person and r.kind='calendarEvents'
    cross join bounds b cross join lateral (select case when r.body->>'reminderMinutesBefore' ~ '^[0-9]{1,7}$'
      then (r.body->>'reminderMinutesBefore')::bigint * 60000 end as lead_ms) lead_time
    cross join lateral zero_private.event_push_starts(
      case when r.body->>'startMillis' ~ '^-?[0-9]{1,15}$' then (r.body->>'startMillis')::bigint end,
      r.body->>'recurrenceRule',p.time_zone,b.lo+lead_ms,b.hi+lead_ms) occ
    where not coalesce((r.body->>'isDeleted')::boolean,false) and lead_ms is not null
  )
  select coalesce(jsonb_agg(jsonb_build_object('kind',r.kind,'itemId',r.id,'title',r.title,'triggerAt',r.trigger_at,
    'dedupeKey',k.base||':'||d.id,'subscriptions',jsonb_build_array(jsonb_build_object('id',d.id,'endpoint',d.endpoint,
    'p256dh',d.p256dh,'auth',d.auth))) order by r.trigger_at,d.id),'[]'::jsonb)
  from reminders r join devices d on d.person=r.person and (r.zone is null or r.zone=d.time_zone)
  cross join lateral (select concat_ws(':',r.kind,r.person,r.id,r.occurrence) as base) k
  where not exists(select from zero_private.push_sent s where s.dedupe_key in (k.base,k.base||':'||d.id)
    and (s.receipt is null or s.lease_until > now()))
$$;

create function public.zero_internal_claim_pushes(delivery_receipt uuid, window_minutes integer default 60)
returns jsonb language sql security definer set search_path = '' as $$
  with due as materialized (select item from jsonb_array_elements(public.zero_internal_due_pushes(window_minutes)) item limit 16),
  claimed as (
    insert into zero_private.push_sent as s(dedupe_key,receipt,lease_until)
      select item->>'dedupeKey',delivery_receipt,now()+interval '2 minutes' from due order by item->>'dedupeKey'
    on conflict(dedupe_key) do update set receipt=excluded.receipt, lease_until=excluded.lease_until
      where s.receipt is not null and s.lease_until<=now()
    returning dedupe_key
  )
  select coalesce(jsonb_agg(item),'[]'::jsonb) from due join claimed on dedupe_key=item->>'dedupeKey'
$$;

create function public.zero_internal_finish_pushes(delivery_receipt uuid, delivered text[], gone text[]) returns void
language plpgsql security definer set search_path = '' as $$
begin
  delete from zero_private.push_subscriptions d using zero_private.push_sent s
    where s.receipt=delivery_receipt and s.dedupe_key=any(gone)
      and split_part(s.dedupe_key,':',2)=d.person::text and right(s.dedupe_key,37)=':'||d.id::text;
  update zero_private.push_sent set receipt=null,lease_until=null,sent_at=now()
    where receipt=delivery_receipt and dedupe_key=any(delivered);
  delete from zero_private.push_sent where (receipt=delivery_receipt and dedupe_key=any(gone))
    or sent_at<now()-interval '14 days';
end $$;
revoke all on function public.zero_internal_claim_pushes(uuid,integer),public.zero_internal_finish_pushes(uuid,text[],text[]) from public, anon, authenticated;
grant execute on function public.zero_internal_claim_pushes(uuid,integer),public.zero_internal_finish_pushes(uuid,text[],text[]) to service_role;
