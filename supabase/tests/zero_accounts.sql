-- Local test database only. All fixtures roll back.
begin;
insert into auth.users(id,email,email_confirmed_at) values
 ('00000000-0000-4000-8000-000000000001','zero-a@example.test',now()),
 ('00000000-0000-4000-8000-000000000002','zero-b@example.test',now()),
 ('00000000-0000-4000-8000-000000000003','zero-c@example.test',now());
insert into zero_private.profiles(person,nickname) select id,split_part(email,'@',1) from auth.users where email in ('zero-a@example.test','zero-b@example.test');
set local role authenticated;
do $$
declare a text:='00000000-0000-4000-8000-000000000001'; b text:='00000000-0000-4000-8000-000000000002';
 c text:='00000000-0000-4000-8000-000000000003'; token uuid; stale uuid; share uuid; reply jsonb; child jsonb;
 root jsonb:='{"id":"root","title":"Trip","plannedDate":"2026-12-03","description":"Notes"}';
 task jsonb:='{"id":"child","parentTaskId":"root","title":"Tickets","reminderAt":100}';
 diff jsonb; result jsonb;
begin
 perform set_config('request.jwt.claim.sub',a,true);
 reply:=public.zero_sync(jsonb_build_array(
   jsonb_build_object('kind','tasks','id','root','after',root),
   jsonb_build_object('kind','tasks','id','child','after',task),
   jsonb_build_object('kind','folders','id','private','after','{"id":"private","name":"Personal"}'::jsonb)), '{}');
 if jsonb_array_length(reply->'rows')<>3 then raise exception 'personal sync'; end if;
 if public.zero_sync('[]',reply->'versions') ? 'rows' then raise exception 'unchanged transfer'; end if;
 if public.zero_sync()->'rows' <> reply->'rows' then raise exception 'second device'; end if;
 stale:=public.zero_invite('root','zero-b@example.test');
 token:=public.zero_invite('root','zero-b@example.test');
 perform set_config('request.jwt.claim.sub',b,true);
 if public.zero_sync()->'rows'<>'[]' then raise exception 'private isolation'; end if;
 begin perform public.zero_join(stale); raise exception 'old invite accepted'; exception when others then if sqlerrm<>'zero_invitation' then raise; end if; end;
 share:=public.zero_join(token);
 if public.zero_join(token)<>share then raise exception 'repeat join'; end if;
 reply:=public.zero_sync();
 if jsonb_array_length(reply->'rows')<>2 or exists(select from jsonb_array_elements(reply->'rows') r
    where r->'body' ?| array['plannedDate','reminderAt'] or r->>'kind'<>'tasks') then raise exception 'project isolation'; end if;
 select r->'body' into child from jsonb_array_elements(reply->'rows') r where r->>'id'='child';
 diff:=jsonb_build_array(jsonb_build_object('kind','tasks','id','child','project',share,'before',child,
     'after',child||'{"title":"Booked","plannedDate":"2026-12-09"}'));
 perform public.zero_sync(diff,'{}'); perform public.zero_sync(diff,'{}');
 perform set_config('request.jwt.claim.sub',a,true);
 diff:=jsonb_build_array(jsonb_build_object('kind','tasks','id','child','before',task,
     'after',task||'{"priority":2}'));
 reply:=public.zero_sync(diff,'{}');
 select r->'body' into result from jsonb_array_elements(reply->'rows') r where r->>'id'='child';
 if result->>'title'<>'Booked' or result->>'priority'<>'2' or result->>'reminderAt'<>'100' or result?'plannedDate' then raise exception 'concurrent edits or personal overlay'; end if;
 begin
   perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','child','before',task,'after',task||'{"title":"Lost edit"}')),'{}');
   raise exception 'conflict missed';
 exception when others then if sqlerrm<>'zero_conflict' then raise; end if; end;
 -- A new occurrence of a shared recurring project follows the same membership.
 perform public.zero_sync('[{"kind":"tasks","id":"zr1:1796000000000:root","after":{"id":"zr1:1796000000000:root","title":"Next"}}]','{}');
 perform set_config('request.jwt.claim.sub',b,true);
 if not exists(select from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='zr1:1796000000000:root' and r->>'project'=share::text)
 then raise exception 'missing project recurrence'; end if;
 perform set_config('request.jwt.claim.sub',a,true);
 begin perform public.zero_join(token); raise exception 'wrong recipient'; exception when others then if sqlerrm<>'zero_invitation' then raise; end if; end;
 perform set_config('request.jwt.claim.sub',c,true);
 begin perform public.zero_sync(); raise exception 'unregistered account'; exception when insufficient_privilege then null; end;
end $$;
rollback;
