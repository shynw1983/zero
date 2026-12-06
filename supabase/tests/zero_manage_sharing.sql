-- Synthetic verified users and every authorization change roll back together.
begin;
insert into auth.users(id,email,email_confirmed_at) values
 ('85be6f49-037d-47f9-a215-000000000001','zero-manage-a@example.test',now()),
 ('85be6f49-037d-47f9-a215-000000000002','zero-manage-b@example.test',now()),
 ('85be6f49-037d-47f9-a215-000000000003','zero-manage-c@example.test',now());
insert into zero_private.profiles(person,nickname) select id,split_part(email,'@',1) from auth.users
 where email in ('zero-manage-a@example.test','zero-manage-b@example.test','zero-manage-c@example.test');
set local role authenticated;
do $$
declare a uuid:='85be6f49-037d-47f9-a215-000000000001'; b uuid:='85be6f49-037d-47f9-a215-000000000002'; c uuid:='85be6f49-037d-47f9-a215-000000000003';
  invite uuid; old_token uuid; member uuid; child_member uuid; owner_grant uuid; parent_project uuid; child_project uuid; list jsonb; rows jsonb;
  marks jsonb; baseline jsonb; patch jsonb; item jsonb;
begin
  perform set_config('request.jwt.claim.sub',a::text,true);
  perform public.zero_sync('[{"kind":"tasks","id":"big","after":{"id":"big","title":"Parent"}},
    {"kind":"tasks","id":"leaf","after":{"id":"leaf","title":"Leaf","parentTaskId":"big"}},
    {"kind":"tasks","id":"separate","after":{"id":"separate","title":"Independent"}}]');
  if public.zero_task_sharing('leaf')->'entries'<>'[]' then raise exception 'private roster'; end if;
  perform public.zero_invite_person('big',b);
  list:=public.zero_task_sharing('leaf');
  if list->'entries'->0->>'source'<>'big' or list->'entries'->0->>'sourceTitle'<>'Parent'
    or list->'entries'->0->>'pending'<>'true' then raise exception 'pending inherited'; end if;
  marks:=public.zero_sync('[]','{"_sharing":""}');
  if marks->'sharedTaskIds' is distinct from '[]'::jsonb then raise exception 'pending shown as shared'; end if;
  old_token:=(list->'entries'->0->>'handle')::uuid;
  begin perform public.zero_remove_task_access('leaf',old_token,true); raise exception 'wrong root'; exception when others then if sqlerrm<>'zero_scope' then raise; end if; end;
  list:=public.zero_remove_task_access('big',old_token,true);
  if jsonb_array_length(list->'entries')<>0 then raise exception 'withdraw failed'; end if;
  perform set_config('request.jwt.claim.sub',b::text,true);
  if jsonb_array_length(public.zero_sync()->'invitations')<>0 then raise exception 'inbox not cleared'; end if;
  begin perform public.zero_join(old_token); raise exception 'withdrawn invitation accepted'; exception when others then if sqlerrm<>'zero_invitation' then raise; end if; end;
  perform set_config('request.jwt.claim.sub',a::text,true);
  perform public.zero_invite_person('big',b);
  invite:=(public.zero_task_sharing('big')->'entries'->0->>'handle')::uuid;
  perform set_config('request.jwt.claim.sub',b::text,true);
  parent_project:=public.zero_join(invite);
  if public.zero_sync('[]','{"_sharing":""}')->'sharedTaskIds' is distinct from '["big","leaf"]'::jsonb then raise exception 'member badges'; end if;
  list:=public.zero_task_sharing('leaf');
  if list->>'owner' is distinct from 'zero-manage-a' or list->'canManage' is distinct from 'false'
    or jsonb_array_length(list->'entries') is distinct from 1
    or not (list->'entries'->0 @> '{"name":"zero-manage-b","role":"editor","source":"big","pending":false}')
    then raise exception 'member roster visibility'; end if;
  perform set_config('request.jwt.claim.sub',a::text,true);
  list:=public.zero_remove_task_access('big',invite,true);
  if list->'entries'->0->>'pending'<>'false' then raise exception 'stale cancel removed accepted member'; end if;
  member:=(list->'entries'->0->>'handle')::uuid;
  perform public.zero_invite_person('leaf',b);
  invite:=(public.zero_task_sharing('leaf')->'entries'->0->>'handle')::uuid;
  perform public.zero_invite_person('separate',c);
  perform set_config('request.jwt.claim.sub',b::text,true);
  child_project:=public.zero_join(invite);
  baseline:=public.zero_sync();
  begin perform public.zero_remove_task_access('big',member,false); raise exception 'member can revoke'; exception when others then if sqlerrm<>'zero_scope' then raise; end if; end;
  perform set_config('request.jwt.claim.sub',c::text,true);
  begin perform public.zero_task_sharing('big'); raise exception 'unrelated can read'; exception when others then if sqlerrm<>'zero_scope' then raise; end if; end;
  perform set_config('request.jwt.claim.sub',a::text,true);
  list:=public.zero_task_sharing('leaf');
  if jsonb_array_length(list->'entries')<>2 then raise exception 'overlapping grants'; end if;
  marks:=public.zero_sync('[]',marks->'versions');
  if marks->'sharedTaskIds' is distinct from '["big","leaf"]'::jsonb then raise exception 'owner badges'; end if;
  if public.zero_sync('[]',marks->'versions') ? 'sharedTaskIds' then raise exception 'unchanged badges retransmitted'; end if;
  child_member:=(list->'entries'->0->>'handle')::uuid;
  perform public.zero_remove_task_access('leaf',member,false);
  if jsonb_array_length(public.zero_task_sharing('leaf')->'entries')<>2 then raise exception 'inherited revoked from child'; end if;
  perform public.zero_remove_task_access('big',member,false);
  marks:=public.zero_sync('[]',marks->'versions');
  if marks->'sharedTaskIds' is distinct from '["leaf"]'::jsonb then raise exception 'overlap badge lost'; end if;
  perform set_config('request.jwt.claim.sub',b::text,true);
  select r into item from jsonb_array_elements(baseline->'rows') r where r->>'id'='leaf';
  -- Older clients may still label the edit with the now-revoked parent grant.
  patch:=jsonb_build_array(jsonb_build_object('kind','tasks','id','leaf','project',parent_project,
    'before',item->'body','after',(item->'body')||'{"title":"Edited via remaining grant"}'));
  baseline:=public.zero_sync(patch,baseline->'versions');
  if jsonb_array_length(baseline->'rows')<>1 or baseline->'rows'->0->'body'->>'parentTaskId' is not null
    or baseline->'rows'->0->>'project'<>child_project::text then raise exception 'overlap sync'; end if;
  perform set_config('request.jwt.claim.sub',a::text,true);
  perform public.zero_remove_task_access('leaf',child_member,false);
  if public.zero_sync('[]',marks->'versions')->'sharedTaskIds' is distinct from '[]'::jsonb then raise exception 'revoked badge retained'; end if;
  perform set_config('request.jwt.claim.sub',b::text,true);
  begin perform public.zero_join(invite); raise exception 'accepted link restored access'; exception when others then if sqlerrm<>'zero_invitation' then raise; end if; end;
  item:=baseline->'rows'->0;
  patch:=jsonb_build_array(jsonb_build_object('kind','tasks','id','leaf','project',item->'project',
    'before',item->'body','after',(item->'body')||'{"title":"Stale write"}'))||'[
    {"kind":"tasks","id":"offline-child","after":{"id":"offline-child","title":"Offline","parentTaskId":"leaf"}},
    {"kind":"tasks","id":"offline-grandchild","after":{"id":"offline-grandchild","title":"Offline","parentTaskId":"offline-child"}},
    {"kind":"tasks","id":"my-task","after":{"id":"my-task","title":"Private edit"}}]'::jsonb;
  rows:=public.zero_sync(patch,baseline->'versions')->'rows';
  if jsonb_array_length(rows)<>1 or rows->0->>'id'<>'my-task' then raise exception 'mixed offline sync'; end if;
  perform set_config('request.jwt.claim.sub',a::text,true);
  select r->'body' into item from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='leaf';
  if item->>'title'<>'Edited via remaining grant' or item->>'parentTaskId'<>'big' then raise exception 'owner data changed on removal'; end if;
  if jsonb_array_length(public.zero_task_sharing('separate')->'entries')<>1 then raise exception 'unrelated grant touched'; end if;
  perform public.zero_invite_person('leaf',b);
  invite:=(public.zero_task_sharing('leaf')->'entries'->0->>'handle')::uuid;
  perform set_config('request.jwt.claim.sub',b::text,true); perform public.zero_join(invite);
  perform set_config('request.jwt.claim.sub',a::text,true); list:=public.zero_remove_task_access('leaf',child_member,false);
  if jsonb_array_length(list->'entries')<>1 or (list->'entries'->0->>'handle')::uuid=child_member then raise exception 'stale member removal'; end if;
end $$;
rollback;
