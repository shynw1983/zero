import {SCHEMA,emptyBackup,repairLegacySubtaskFolders} from './model.mjs';
const defaults = () => ({backup:emptyBackup(),prefs:{language:'system',theme:'dark',accent:'slate',execution:'monolith',capacity:240,weekStart:'monday'},timer:null,revision:0});
function workspaceState(stored) {
  const state = stored ?? defaults();
  if (state.backup.schemaVersion === 7) {
    if (!Object.hasOwn(state.backup, 'calendarEvents')) state.backup.calendarEvents = [];
    state.backup.schemaVersion = 8;
  }
  if (state.backup.schemaVersion === 8) state.backup.schemaVersion = 9;
  if (state.backup.schemaVersion === 9) {
    for (const key of ['taskFiles', 'taskTemplates', 'syncedPreferences', 'taskComments']) {
      if (!Object.hasOwn(state.backup, key)) state.backup[key] = [];
    }
    state.backup.schemaVersion = SCHEMA;
  }
  return state;
}
const connect = () => new Promise((resolve,reject)=>{
  const request=indexedDB.open('zero2do',1);
  request.onupgradeneeded=()=>request.result.createObjectStore('local');
  request.onsuccess=()=>resolve(request.result);
  request.onerror=()=>reject(request.error);
});
let connection;
let workspace='workspace';
export function selectWorkspace(id) {workspace=id?'account:'+id:'workspace';}
export const readGuest=()=>read('workspace',true);
export async function read(key='workspace',guest=false) {
  const db=await (connection??=connect());
  return new Promise((resolve,reject)=>{
    const req=db.transaction('local').objectStore('local').get(guest?key:key==='workspace'?workspace:workspace==='workspace'?key:workspace+':'+key);
    req.onsuccess=()=>resolve(key==='workspace' ? workspaceState(req.result) : req.result ?? null);
    req.onerror=()=>reject(req.error);
  });
}
export async function openWorkspace() {
  const db = await (connection ??= connect());
  const key = workspace;
  return new Promise((resolve,reject) => {
    const tx = db.transaction('local','readwrite'), store = tx.objectStore('local');
    const get = store.get(key);
    let state;
    get.onsuccess = () => {
      state = workspaceState(get.result);
      if (repairLegacySubtaskFolders(state)) {
        state.revision++;
        store.put(state,key);
      }
    };
    tx.oncomplete = () => resolve(state);
    tx.onabort = () => reject(tx.error);
  });
}
// Validate the displayed revision inside the same IndexedDB transaction as the write.
export async function save(expected,change,{checkpoint=false}={}) {
  const db=await (connection??=connect());
  return new Promise((resolve,reject)=>{
    const tx=db.transaction('local','readwrite'), store=tx.objectStore('local'), get=store.get(workspace);
    let next,reason;
    get.onsuccess=()=>{
      try {
        next=workspaceState(get.result);
        if(next.revision!==expected) throw Error('web_conflict');
        if(checkpoint) store.put(next.backup,workspace==='workspace'?'recovery':workspace+':recovery');
        change(next);
        repairLegacySubtaskFolders(next);
        next.revision++;
        store.put(next,workspace);
      } catch(err) {reason=err; tx.abort();}
    };
    tx.oncomplete=()=>resolve(next);
    tx.onabort=()=>reject(reason ?? tx.error ?? Error('web_storage_error'));
    tx.onerror=()=>{};
  });
}
