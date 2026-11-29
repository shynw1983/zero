-- Disposable fixtures. Can also run on the hosted pilot when its last three
-- seats are free. Only synthetic identities are touched and all work rolls back.
begin;
insert into auth.users(id,email,email_confirmed_at) values
 ('308bcaaf-bbc6-4169-b617-7dbc59770001','tree-owner@example.test',now()),
 ('308bcaaf-bbc6-4169-b617-7dbc59770002','tree-member@example.test',now()),
 ('308bcaaf-bbc6-4169-b617-7dbc59770003','tree-team@example.test',now());
insert into zero_private.profiles(person,nickname) select id,split_part(email,'@',1) from auth.users where email in ('tree-owner@example.test','tree-member@example.test','tree-team@example.test');

-- Physical project and overlay format written by v2.24.2.
insert into zero_private.projects(id,owner_id,root_task,storage_scope) values
 ('308bcaaf-bbc6-4169-b617-7dbc59770004','308bcaaf-bbc6-4169-b617-7dbc59770001','legacy','308bcaaf-bbc6-4169-b617-7dbc59770004');
insert into zero_private.members values
 ('308bcaaf-bbc6-4169-b617-7dbc59770004','308bcaaf-bbc6-4169-b617-7dbc59770001'),
 ('308bcaaf-bbc6-4169-b617-7dbc59770004','308bcaaf-bbc6-4169-b617-7dbc59770003');
insert into zero_private.records values
 ('308bcaaf-bbc6-4169-b617-7dbc59770004','tasks','legacy','{"id":"legacy","title":"Legacy"}'),
 ('308bcaaf-bbc6-4169-b617-7dbc59770004','tasks','legacy-leaf','{"id":"legacy-leaf","title":"Leaf","parentTaskId":"legacy"}'),
 ('308bcaaf-bbc6-4169-b617-7dbc59770001','overlay:308bcaaf-bbc6-4169-b617-7dbc59770004','legacy-leaf','{"reminderAt":123}');

set local role authenticated;
do $$
declare a text:='308bcaaf-bbc6-4169-b617-7dbc59770001'; b text:='308bcaaf-bbc6-4169-b617-7dbc59770002';
 c text:='308bcaaf-bbc6-4169-b617-7dbc59770003'; invite uuid; legacy_invite uuid; family uuid; branch uuid;
 reply jsonb; rows jsonb; leaf jsonb; hidden_parent jsonb; versions jsonb; outbound jsonb; sibling jsonb;
begin
 perform set_config('request.jwt.claim.sub',a,true);
 perform public.zero_sync('[
   {"kind":"tasks","id":"personal","after":{"id":"personal","title":"Private project"}},
   {"kind":"tasks","id":"branch","after":{"id":"branch","title":"Letter Pack","parentTaskId":"personal","plannedDate":"2026-12-01"}},
   {"kind":"tasks","id":"sibling","after":{"id":"sibling","title":"Private sibling","parentTaskId":"personal"}},
   {"kind":"tasks","id":"discarded","after":{"id":"discarded","title":"Trashed before sharing","isDeleted":true,"parentTaskId":"branch"}},
   {"kind":"tasks","id":"other","after":{"id":"other","title":"Unrelated"}}
 ]');
 invite:=public.zero_invite('branch','tree-member@example.test');
 legacy_invite:=public.zero_invite('legacy-leaf','tree-member@example.test');
 perform set_config('request.jwt.claim.sub',b,true);
 if public.zero_sync()->'rows'<>'[]' then raise exception 'unaccepted grant'; end if;
 branch:=public.zero_join(invite);
 reply:=public.zero_sync(); rows:=reply->'rows'; versions:=reply->'versions'; leaf:=rows->0->'body';
 if jsonb_array_length(rows)<>1 or leaf->>'id'<>'branch' or leaf->>'parentTaskId' is not null
    or leaf?'plannedDate' then raise exception 'leaf projection'; end if;
 begin perform public.zero_invite('branch','tree-team@example.test'); raise exception 'member invited'; exception when others then if sqlerrm<>'zero_scope' then raise; end if; end;
 -- A leaf invite only authorizes edits inside that branch.
 begin
   perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','branch','before',leaf,
     'after',leaf||'{"parentTaskId":"sibling"}')));
   raise exception 'moved branch to a private sibling';
 exception when others then if sqlerrm<>'zero_scope' then raise; end if; end;
 begin
   perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','branch','before',leaf,'after',null)));
   raise exception 'member deleted invitation root';
 exception when others then if sqlerrm<>'zero_scope' then raise; end if; end;
 -- Members can change the visible task while keeping their personal plan.
 outbound:=jsonb_build_array(jsonb_build_object('kind','tasks','id','branch','project',branch,'before',leaf,'after',leaf||'{"title":"Purchased","plannedDate":"2026-12-03"}'));
 perform public.zero_sync(outbound); perform public.zero_sync(outbound);
 perform public.zero_sync('[{"kind":"tasks","id":"member-child","after":{"id":"member-child","title":"New","parentTaskId":"branch"}}]');
 perform set_config('request.jwt.claim.sub',a,true);
 rows:=public.zero_sync()->'rows';
 select r->'body' into strict leaf from jsonb_array_elements(rows) r where r->>'id'='branch';
 if leaf->>'parentTaskId'<>'personal' or leaf->>'plannedDate'<>'2026-12-01' or leaf->>'title'<>'Purchased' then raise exception 'owner hierarchy or overlay'; end if;
 perform public.zero_sync('[{"kind":"tasks","id":"grandchild","after":{"id":"grandchild","title":"Grandchild","parentTaskId":"member-child"}}]');
 perform set_config('request.jwt.claim.sub',b,true);
 reply:=public.zero_sync('[]',versions); versions:=reply->'versions'; rows:=reply->'rows';
 if jsonb_array_length(rows)<>3 or not exists(select from jsonb_array_elements(rows) r where r->>'id'='grandchild' and r->'body'->>'parentTaskId'='member-child') then raise exception 'future descendants'; end if;
 -- Moving a private sibling into and then back out of the shared branch updates both devices.
 perform set_config('request.jwt.claim.sub',a,true);
 select r->'body' into strict sibling from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='sibling';
 perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','sibling','before',sibling,'after',sibling||'{"title":"Still private"}')));
 perform set_config('request.jwt.claim.sub',b,true);
 if public.zero_sync('[]',versions)?'rows' then raise exception 'unrelated cursor changed'; end if;
 perform set_config('request.jwt.claim.sub',a,true);
 sibling:=sibling||'{"title":"Still private"}';
 perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','sibling','before',sibling,'after',sibling||'{"parentTaskId":"branch"}')));
 perform set_config('request.jwt.claim.sub',b,true);
 reply:=public.zero_sync('[]',versions); versions:=reply->'versions';
 if jsonb_array_length(reply->'rows')<>4 then raise exception 'move in'; end if;
 perform set_config('request.jwt.claim.sub',a,true);
 perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','sibling','before',sibling||'{"parentTaskId":"branch"}','after',sibling)));
 perform set_config('request.jwt.claim.sub',b,true);
 if jsonb_array_length(public.zero_sync('[]',versions)->'rows')<>3 then raise exception 'move out'; end if;
 perform public.zero_join(legacy_invite);
 select r->'body' into strict leaf from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='legacy-leaf';
 if leaf->>'parentTaskId' is not null or leaf?'reminderAt' then raise exception 'legacy child projection'; end if;
 perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','legacy-leaf','before',leaf,'after',leaf||'{"title":"Updated"}')));
 perform set_config('request.jwt.claim.sub',c,true);
 rows:=public.zero_sync()->'rows';
 if jsonb_array_length(rows)<>2 or not exists(select from jsonb_array_elements(rows) r where r->>'id'='legacy-leaf' and r->'body'->>'parentTaskId'='legacy' and r->'body'->>'title'='Updated')
   then raise exception 'legacy full membership'; end if;
 perform set_config('request.jwt.claim.sub',a,true);
 select r->'body' into strict leaf from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='legacy-leaf';
 if leaf->>'parentTaskId'<>'legacy' or leaf->>'reminderAt'<>'123' then raise exception 'legacy owner overlay'; end if;
 invite:=public.zero_invite('personal','tree-member@example.test');
 perform set_config('request.jwt.claim.sub',b,true);
 select r->'body' into strict hidden_parent from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='branch';
 family:=public.zero_join(invite);
 rows:=public.zero_sync()->'rows';
 if (select count(*) from jsonb_array_elements(rows) r where r->>'id'='branch')<>1 or
   not exists(select from jsonb_array_elements(rows) r where r->>'id'='branch' and r->'body'->>'parentTaskId'='personal') then raise exception 'overlapping grants'; end if;
 perform public.zero_sync(jsonb_build_array(jsonb_build_object('kind','tasks','id','branch','project',branch,'before',hidden_parent,'after',hidden_parent||'{"title":"Offline edit"}')));
 perform set_config('request.jwt.claim.sub',a,true);
 if not exists(select from jsonb_array_elements(public.zero_sync()->'rows') r where r->>'id'='branch' and r->'body'->>'parentTaskId'='personal' and r->'body'->>'title'='Offline edit') then raise exception 'offline edit after overlap'; end if;
end $$;
rollback;
