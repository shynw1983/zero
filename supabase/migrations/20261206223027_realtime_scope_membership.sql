-- RLS checks the caller's own membership without exposing the roster.
create function zero_private.is_signal_member(target_scope uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select from zero_private.members m
    where m.project = target_scope and m.person = (select auth.uid())
  )
$$;
revoke all on function zero_private.is_signal_member(uuid) from public, anon, authenticated;
grant execute on function zero_private.is_signal_member(uuid) to authenticated;

alter policy "members watch own or shared scopes" on public.zero_sync_signals
  using (scope = (select auth.uid()) or zero_private.is_signal_member(scope));
