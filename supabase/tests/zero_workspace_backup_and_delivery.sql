-- Run on an isolated migrated database. Synthetic workspaces roll back together.
begin;
insert into auth.users(id,email,email_confirmed_at) values
 ('ed623310-0000-4000-8000-000000000001','guard-owner@example.test',now()),
 ('ed623310-0000-4000-8000-000000000002','guard-reader@example.test',now());
insert into zero_private.profiles(person,nickname) select id,split_part(email,'@',1)
  from auth.users where email in ('guard-owner@example.test','guard-reader@example.test');
do $$
declare
  owner_user uuid := 'ed623310-0000-4000-8000-000000000001';
  reader_user uuid := 'ed623310-0000-4000-8000-000000000002';
  invite uuid; member_handle uuid; project_id uuid; first_token text; second_token text;
  sample_comment jsonb := '{"id":"note","taskId":"shared","body":"Team note","authorName":"Owner","kind":"COMMENT"}';
  payload jsonb;
begin
  perform set_config('request.jwt.claim.sub',owner_user::text,true);
  perform public.zero_sync('[{"kind":"tasks","id":"shared","after":{"id":"shared","title":"Shared"}},
    {"kind":"calendarEvents","id":"event","after":{"id":"event","title":"Event","startMillis":1000}}]');
  perform public.zero_invite_person('shared',reader_user,'editor');
  invite := (public.zero_task_sharing('shared')->'entries'->0->>'handle')::uuid;
  perform set_config('request.jwt.claim.sub',reader_user::text,true);
  project_id := public.zero_join(invite);
  perform set_config('request.jwt.claim.sub',owner_user::text,true);
  member_handle := (public.zero_task_sharing('shared')->'entries'->0->>'handle')::uuid;
  perform public.zero_update_member_role('shared',member_handle,'viewer');
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','taskComments','id','note','after',sample_comment)));
  perform set_config('request.jwt.claim.sub',reader_user::text,true);
  if public.zero_join(invite) is distinct from project_id or zero_private.task_can_edit(reader_user,'shared')
    then raise exception 'accepted invitation changed effective role'; end if;
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','taskComments','id','note','before',sample_comment,'after',null)));
  perform set_config('request.jwt.claim.sub',owner_user::text,true);
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','taskComments','id','note','before',sample_comment,'after',null)));
  if not exists(select from zero_private.records where kind='taskComments' and id='note' and body=sample_comment)
    then raise exception 'shared restore removed a comment'; end if;
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','taskComments','id','note','before',sample_comment,
    'after',sample_comment || '{"isDeleted":true}'::jsonb)));
  if not exists(select from zero_private.records where kind='taskComments' and id='note' and body->>'isDeleted'='true')
    then raise exception 'normal soft delete failed'; end if;
  perform public.zero_remove_task_access('shared',member_handle,false);
  perform set_config('request.jwt.claim.sub',reader_user::text,true);
  begin
    perform public.zero_join(invite);
    raise exception 'revoked invitation restored membership';
  exception when others then if sqlerrm <> 'zero_invitation' then raise; end if;
  end;
  perform set_config('request.jwt.claim.sub',owner_user::text,true);
  first_token := public.zero_calendar_feed();
  if first_token !~ '^[0-9a-f]{64}$' or first_token is distinct from public.zero_calendar_feed() then raise exception 'unstable feed'; end if;
  payload := public.zero_internal_calendar_feed(first_token);
  if payload->'tasks'->0->>'id' is distinct from 'shared' or payload->'calendarEvents'->0->>'id' is distinct from 'event'
    then raise exception 'incomplete feed'; end if;
  second_token := public.zero_calendar_feed(true);
  if second_token=first_token or public.zero_internal_calendar_feed(first_token) is not null
    or public.zero_internal_calendar_feed(second_token) is distinct from payload then raise exception 'feed rotation failed'; end if;
  if not public.zero_register_push('https://web.push.apple.com/fixture','test','test')
    then raise exception 'supported endpoint rejected'; end if;
  perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','due','after',
    jsonb_build_object('id','due','title','Due','reminderAt',(extract(epoch from now())*1000)::bigint))));
  if public.zero_internal_due_pushes() <> '[]'::jsonb then raise exception 'legacy subscription received push'; end if;
  perform public.zero_register_bound_push('https://web.push.apple.com/current','test','test');
  payload := public.zero_internal_due_pushes();
  if jsonb_array_length(payload) <> 1 or jsonb_array_length(payload->0->'subscriptions') <> 1 or
    payload->0->'subscriptions'->0->>'endpoint' is distinct from 'https://web.push.apple.com/current'
    then raise exception 'unexpected delivery targets'; end if;
  if zero_private.valid_push_endpoint('https://unsupported.example.test/reminder') or
    zero_private.valid_push_endpoint('http://fcm.googleapis.com/fixture') then raise exception 'unexpected endpoint accepted'; end if;
  begin
    perform public.zero_register_push('https://unsupported.example.test/reminder','test','test');
    raise exception 'registration skipped endpoint policy';
  exception when others then if sqlerrm <> 'zero_invalid' then raise; end if;
  end;
end $$;
rollback;
