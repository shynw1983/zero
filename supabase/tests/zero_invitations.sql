-- Disposable test accounts. All writes, memberships and invitations roll back.
begin;
insert into auth.users(id,email,email_confirmed_at) values
 ('55aa8c88-45dc-47b2-a888-e94131340001','inbox-owner@example.test',now()),
 ('55aa8c88-45dc-47b2-a888-e94131340002','inbox-member@example.test',now()),
 ('55aa8c88-45dc-47b2-a888-e94131340003','inbox-other@example.test',now());
insert into zero_private.profiles(person,nickname) select id,split_part(email,'@',1) from auth.users where email in ('inbox-owner@example.test','inbox-member@example.test','inbox-other@example.test');

set local role authenticated;
do $$
declare a text:='55aa8c88-45dc-47b2-a888-e94131340001'; b text:='55aa8c88-45dc-47b2-a888-e94131340002';
 c text:='55aa8c88-45dc-47b2-a888-e94131340003'; snapshot jsonb; versions jsonb; pending jsonb;
 first_token uuid; legacy_token uuid;
begin
 perform set_config('request.jwt.claim.sub',b,true);
 versions:=public.zero_sync()->'versions';
 perform set_config('request.jwt.claim.sub',a,true);
 perform public.zero_sync('[
  {"kind":"tasks","id":"inbox-parent","after":{"id":"inbox-parent","title":"Private parent"}},
  {"kind":"tasks","id":"inbox-child","after":{"id":"inbox-child","title":"Shared task","parentTaskId":"inbox-parent","description":"Content after acceptance"}},
  {"kind":"tasks","id":"inbox-legacy","after":{"id":"inbox-legacy","title":"Old invitation"}}
 ]');
 if not public.zero_send_invitation('inbox-child',' INBOX-MEMBER@EXAMPLE.TEST ') then raise exception 'not sent'; end if;
 if public.zero_sync()->'invitations'<>'[]' then raise exception 'sender inbox'; end if;
 perform set_config('request.jwt.claim.sub',c,true);
 if public.zero_sync()->'invitations'<>'[]' then raise exception 'wrong inbox'; end if;
 perform set_config('request.jwt.claim.sub',b,true);
 snapshot:=public.zero_sync('[]',versions); pending:=snapshot->'invitations';
 if snapshot?'rows' or jsonb_array_length(pending)<>1 then raise exception 'idle sync must deliver one invitation'; end if;
 first_token:=(pending->0->>'token')::uuid;
 if pending->0<>jsonb_build_object('token',first_token,'title','Shared task','sender','inbox-owner','role','editor') or
    public.zero_sync()->'rows'<>'[]' then raise exception 'before acceptance'; end if;
 perform set_config('request.jwt.claim.sub',a,true);
 perform public.zero_send_invitation('inbox-child','inbox-member@example.test');
 legacy_token:=public.zero_invite('inbox-legacy','inbox-member@example.test');
 perform set_config('request.jwt.claim.sub',b,true);
 pending:=public.zero_sync()->'invitations';
 if jsonb_array_length(pending)<>2 or not (pending @> jsonb_build_array(jsonb_build_object('token',first_token))) or
    not (pending @> jsonb_build_array(jsonb_build_object('token',legacy_token))) then raise exception 'resend or legacy'; end if;
 perform public.zero_join(first_token); perform public.zero_join(first_token);
 snapshot:=public.zero_sync();
 if jsonb_array_length(snapshot->'invitations')<>1 or jsonb_array_length(snapshot->'rows')<>1 or
    snapshot->'rows'->0->>'id'<>'inbox-child' or snapshot->'rows'->0->'body'->>'parentTaskId' is not null then raise exception 'accept scope'; end if;
 perform set_config('request.jwt.claim.sub',a,true);
 if public.zero_send_invitation('inbox-child','inbox-member@example.test') then raise exception 'already joined'; end if;
end $$;
reset role;
update zero_private.invites set expires_at=now()-interval '1 minute' where email='inbox-member@example.test' and accepted_by is null;
set local role authenticated;
do $$
begin
 perform set_config('request.jwt.claim.sub','55aa8c88-45dc-47b2-a888-e94131340002',true);
 if public.zero_sync()->'invitations'<>'[]' then raise exception 'expired invitation'; end if;
end $$;
rollback;
