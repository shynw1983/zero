-- Public registration without a seat. All fixture rows and profile changes roll back.
begin;
insert into auth.users(id,email,email_confirmed_at) values
 ('026e8cce-162f-4d55-9339-786ed1200001','zero-registration-a@example.test',now()),
 ('026e8cce-162f-4d55-9339-786ed1200002','zero-registration-b@example.test',now()),
 ('026e8cce-162f-4d55-9339-786ed1200003','zero-registration-c@example.test',null);
set local role authenticated;
do $$
declare a uuid:='026e8cce-162f-4d55-9339-786ed1200001'; b uuid:='026e8cce-162f-4d55-9339-786ed1200002';
person jsonb; incoming jsonb;
begin
 perform set_config('request.jwt.claim.sub',a::text,true);
 if public.zero_profile()<>'{"nickname":null}'::jsonb then raise exception 'unexpected profile'; end if;
 begin perform public.zero_sync(); raise exception 'profile required'; exception when insufficient_privilege then null; end;
 if public.zero_register_profile('  Reg-みな  ')<>'Reg-みな' then raise exception 'profile creation'; end if;
 if public.zero_register_profile('another')<>'Reg-みな' then raise exception 'profile retry'; end if;
 perform public.zero_sync('[{"kind":"tasks","id":"registration-leaf","after":{"id":"registration-leaf","title":"Registration task"}}]');
 perform set_config('request.jwt.claim.sub',b::text,true);
 begin perform public.zero_register_profile('REg-みな'); raise exception 'duplicate accepted'; exception when others then if sqlerrm<>'zero_nickname_taken' then raise; end if; end;
 begin perform public.zero_register_profile(' @ '); raise exception 'invalid accepted'; exception when others then if sqlerrm<>'zero_nickname_invalid' then raise; end if; end;
 perform public.zero_register_profile('Reg-Robin');
 person:=public.zero_find_recipient(' reg-みな ');
 if person<>jsonb_build_object('id',a,'nickname','Reg-みな') or public.zero_find_recipient('ZERO-REGISTRATION-A@EXAMPLE.TEST')<>person then raise exception 'lookup'; end if;
 begin perform public.zero_find_recipient('Reg-'); raise exception 'partial lookup enabled'; exception when others then if sqlerrm<>'zero_recipient' then raise; end if; end;
 perform set_config('request.jwt.claim.sub',a::text,true);
 if not public.zero_invite_person('registration-leaf',b) then raise exception 'send'; end if;
 perform set_config('request.jwt.claim.sub',b::text,true);
 incoming:=public.zero_sync();
 if incoming->'invitations'->0->>'sender'<>'Reg-みな' or jsonb_array_length(incoming->'invitations')<>1 or incoming->'rows'<>'[]' then raise exception 'sender or grant'; end if;
 perform public.zero_join((incoming->'invitations'->0->>'token')::uuid);
 if jsonb_array_length(public.zero_sync()->'rows')<>1 then raise exception 'missing shared task'; end if;
 perform set_config('request.jwt.claim.sub','026e8cce-162f-4d55-9339-786ed1200003',true);
 begin perform public.zero_register_profile('Unverified'); raise exception 'unverified signup'; exception when insufficient_privilege then null; end;
end $$;
rollback;
