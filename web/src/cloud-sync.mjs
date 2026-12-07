import {emptyBackup,validateBackup} from './model.mjs';

export const tables=['folders','tags','tasks','tagPlaces','taskTagCrossRefs','taskAttachments','focusSessions','calendarEvents','taskFiles','taskTemplates','syncedPreferences','taskComments'];
const equal=(a,b)=>a===b || (a && b && typeof a==='object' && typeof b==='object' &&
  Object.keys(a).length===Object.keys(b).length && Object.keys(a).every(key=>Object.hasOwn(b,key)&&equal(a[key],b[key])));

function recordId(kind,row) {
  if(kind==='taskAttachments')return row.taskId;
  if(kind==='taskTagCrossRefs')return new TextEncoder().encode(row.taskId).length+':'+row.taskId+row.tagId;
  return row.id;
}
function indexed(rows,kind) {return new Map(rows.map(row=>[recordId(kind,row),row]));}

// Keep the server's original fields when a client supplies its own local defaults.
export function changesSince(backup,baseline) {
  const changes=[];
  for(const kind of tables) {
    const cloud=new Map((baseline?.rows??[]).filter(row=>row.kind===kind).map(row=>[row.id,row]));
    const old=indexed(baseline?.local?.[kind]??[],kind), current=indexed(backup[kind],kind);
    const visited=new Set();
    function compare(id) {
      if(visited.has(id))return;
      visited.add(id);
      const before=old.get(id),after=current.get(id),record=cloud.get(id);
      if(kind==='tasks' && after?.parentTaskId && current.has(after.parentTaskId))compare(after.parentTaskId);
      if(equal(before,after))return;
      let edited=after??null;
      if(before && after && record) {
        edited={...record.body};
        for(const key of new Set([...Object.keys(before),...Object.keys(after)])) {
          if(equal(before[key],after[key]))continue;
          if(Object.hasOwn(after,key))edited[key]=after[key]; else delete edited[key];
        }
      }
      changes.push({kind,id,project:record?.project??null,before:record?.body??null,after:edited});
    }
    for(const id of new Set([...old.keys(),...current.keys()]))compare(id);
  }
  return changes;
}

export function materialize(rows) {
  const backup=emptyBackup();
  for(const {kind,body} of rows) {
    if(!tables.includes(kind))throw Error('backup_invalid');
    backup[kind].push(body);
  }
  return validateBackup(backup);
}
export function inviteToken(value) {
  let token=value.trim();
  if(token.includes('#'))token=new URLSearchParams(token.split('#')[1]).get('invite')??'';
  if(!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(token))throw Error('cloud_invite_invalid');
  return token;
}

// A personal backup can restore private records without overwriting a team's work.
export function protectSharedRestore(incoming,current,baseline) {
  const shared=new Set((baseline?.rows??[]).filter(r=>r.kind==='tasks'&&r.project).map(r=>r.id));
  if(!shared.size)return incoming;
  const parents=new Map(current.tasks.map(t=>[t.id,t.parentTaskId]));
  for(const task of current.tasks){
    const lineage=new Set();
    let id=task.id;
    while(id && !lineage.has(id) && !shared.has(id)){
      lineage.add(id);
      id=parents.get(id);
    }
    if(shared.has(id))for(const child of lineage)shared.add(child);
  }
  const restored=structuredClone(incoming);
  restored.tasks=restored.tasks.filter(t=>!shared.has(t.id)).concat(current.tasks.filter(t=>shared.has(t.id)));
  const currentComments=(current.taskComments??[]).filter(c=>shared.has(c.taskId));
  const protectedIds=new Set(currentComments.map(c=>c.id));
  restored.taskComments=(restored.taskComments??[]).filter(c=>!shared.has(c.taskId) && !protectedIds.has(c.id)).concat(currentComments);
  return restored;
}

const nativeStatus = {open:'OPEN', done:'COMPLETE'};
const nativeDate = {today:'TODAY', week:'WEEK', late:'OVERDUE', none:'NO_DATE'};

export function decodeSavedFilter(view, index = 0) {
  let native = {};
  try { native = JSON.parse(view.filter || '{}') || {}; } catch {}
  const web = view.webFilters ?? view.filters ?? {};
  const filters = {...web};
  if (web.status != null || native.status) {
    filters.status = web.status ?? ({OPEN:'open', COMPLETE:'done'}[native.status] || '');
    if (filters.status === 'complete') filters.status = 'done';
  }
  if (web.date != null || native.date) {
    filters.date = web.date ?? ({TODAY:'today', WEEK:'week', OVERDUE:'late', NO_DATE:'none'}[native.date] || '');
    if (filters.date === 'overdue') filters.date = 'late';
  }
  if (web.assigned != null || native.assignedToMe != null) filters.assigned = Boolean(web.assigned ?? native.assignedToMe);
  return {id:view.id || 'view_'+index, name:view.name || '', sort:view.sort || 'manual', filters, filter:view.filter};
}

export function encodeSavedFilter(view) {
  const {filters, sort} = decodeSavedFilter(view);
  let native = {};
  try { native = JSON.parse(view.filter || '{}') || {}; } catch {}
  const filter = {...native, tags:native.tags ?? [], current:native.current ?? true,
    status:nativeStatus[filters.status] || 'ALL', date:nativeDate[filters.date] || 'ALL',
    assignedToMe:Boolean(filters.assigned)};
  return {id:view.id, name:view.name || '', sort, filter:JSON.stringify(filter), webFilters:filters};
}
