-- The sync cursor is opaque to clients. Older clients keep their original response.
alter function public.zero_sync(jsonb,jsonb) rename to sync_workspace;
alter function public.sync_workspace(jsonb,jsonb) set schema zero_private;
revoke all on function zero_private.sync_workspace(jsonb,jsonb) from public,anon,authenticated;

create function public.zero_sync(changes jsonb default '[]', known jsonb default '{}')
returns jsonb language plpgsql security definer set search_path='' as $$
declare
  answer jsonb;
  viewer uuid;
  shared_projects uuid[];
  stamp text;
  shared_tasks jsonb := '[]';
begin
  answer := zero_private.sync_workspace(changes, known - '_sharing');
  if not (known ? '_sharing') then return answer; end if;

  viewer := zero_private.caller();
  select coalesce(array_agg(p.id order by p.id), '{}'::uuid[]) into shared_projects
    from zero_private.members mine join zero_private.projects p on p.id=mine.project
    where mine.person=viewer and exists (
      select from zero_private.members other where other.project=p.id and other.person<>p.owner_id
    );

  stamp := md5(shared_projects::text);
  if answer ? 'rows' or known->>'_sharing' is distinct from stamp then
    if cardinality(shared_projects)>0 then
      select coalesce(jsonb_agg(a.task order by a.task), '[]') into shared_tasks
        from zero_private.task_access(viewer) a where a.grants && shared_projects;
    end if;
    answer := answer || jsonb_build_object('sharedTaskIds',shared_tasks);
  end if;
  return jsonb_set(answer,'{versions,_sharing}',to_jsonb(stamp));
end $$;
revoke all on function public.zero_sync(jsonb,jsonb) from public,anon;
grant execute on function public.zero_sync(jsonb,jsonb) to authenticated;
