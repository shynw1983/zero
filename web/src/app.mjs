import {version} from './strings.mjs';
import {tr,esc,btn,icon,formLabel,input,select,lang,language,fmtDate,pathsFor,minute,named,checklist} from './ui.mjs';
import {dateKey,localDay,newTask,completeTask,nextDue,skipOccurrence,treeRows,overdue,triageItems,validateBackup,runway} from './model.mjs';
import {installTreeDrag,moveGroup} from './tree.mjs';
import {mountAtlas} from './maps.mjs';
import {read,save} from './store.mjs';
import {sidebar,nowView,atlasGroups,vault,detail,titleOf,listTasks,pages} from './views.mjs';
import {captureDialog,settingsDialog,groupDialog,placeDialog,filterDialog,triageDialog,focusDialog,backupPreview,batchDialog,aiDialog,draftsDialog,form,submit} from './dialogs.mjs';
import {webdavTest,webdavPush,webdavPull,aiExtract,aiBreakdown,aiTest,locate} from './integrations.mjs';
const root=document.querySelector('#root'), modal=document.querySelector('#modal'), toast=document.querySelector('#toast');
const u={page:'now',scope:null,selected:null,search:'',skipped:[],temporary:null,day:dateKey(),sort:'manual',filters:{},batch:false,chosen:new Set(),drawer:false};
let state,modalKey='',modalId='',epoch=0,undo=null,noticeTimeout,triage=[],incoming,drafts=[],pendingConfirm,request=null;
const cfg={};
const systemDark=matchMedia('(prefers-color-scheme: dark)');
const broadcast=typeof BroadcastChannel==='function'?new BroadcastChannel('zero2do-updates'):null;
function design() {
  language(state.prefs.language);
  const dark=state.prefs.theme==='dark' || state.prefs.theme==='system' && systemDark.matches;
  document.documentElement.dataset.theme=dark?'dark':'light';
  document.documentElement.dataset.accent=state.prefs.accent;
  document.querySelector('meta[name=theme-color]').content=dark?'#09090B':'#F7F7F9';
}
let removeMap,registration,applyingUpdate=false;
function render() {
  removeMap?.(); removeMap=null;
  design();
  const db=state.backup,isNow=u.page==='now',selected=db.tasks.find(t=>t.id===u.selected);
  const date=fmtDate(Date.now(),{weekday:'short',month:'short',day:'numeric'});
  const section=isNow?tr('mode_now'):tr('mode_vault'), heading=titleOf(db,u);
  root.innerHTML=`<div class="shell ${u.drawer?'open':''} ${!isNow&&selected?'withdetail':''}">
    ${sidebar(db,u,version)}${btn('drawer',tr('action_close'),{cls:'drawerback',only:true})}
    <main class="main"><header class="topbar">${btn('drawer',tr('cd_open_drawer'),{art:'menu',only:true,cls:'mobilemenu'})}<strong>${tr('web_workspace')}</strong><span class="pathsep">/</span><span class="pathname">${esc(section)}</span><div class="spacer"></div><span id="update-control">${updateButton()}</span>${btn('search',tr('cd_search_tasks'),{art:'search',only:true})}${btn('capture',tr('web_capture'),{art:'plus',cls:'capture'})}</header>
    <div class="pagehead"><div><div class="eyebrow">${esc(section)}</div><h1>${esc(heading)}</h1></div><span class="date">${esc(date)}</span></div>
    ${isNow?nowView(state,u):`<div class="vaultgrid"><div class="listpane workspacebody">${vault(state,u)}</div><aside class="detailpane">${detail(db,selected,u)}</aside></div>`}
    </main><nav class="modebar" aria-label="${tr('web_workspace')}">${btn('nav',tr('mode_now'),{id:'now',art:'now',cls:isNow?'active':''})}${btn('nav',tr('mode_vault'),{id:'all',art:'vault',cls:isNow?'':'active'})}</nav></div>`;
  const map=root.querySelector('#atlas-map');
  if(map) {
    const places=atlasGroups(db,u).map(g=>g.p);
    removeMap=mountAtlas(map,{places,selectedId:u.place,prefs:{...state.prefs,amapSecurityCode:cfg.mapCode},deviceLocation:u.location,title:tr('atlas_brand'),
      onSelect:id=>{u.place=id;render();},onError:()=>{const note=root.querySelector('[data-map-status]');if(note)note.textContent=tr('web_map_fallback');}});
  }
  tickTimer();
}
function updateButton() {
  return registration?.waiting && navigator.serviceWorker.controller ? btn('applyupdate',tr('web_apply_update'),{art:'bolt',only:true}) : '';
}
async function registerOffline() {
  if(!('serviceWorker' in navigator))return;
  navigator.serviceWorker.addEventListener('controllerchange',()=>{if(applyingUpdate)location.reload();});
  registration=await navigator.serviceWorker.register('/sw.js');
  function refreshButton() {
    const slot=document.querySelector('#update-control');
    if(slot)slot.innerHTML=updateButton();
  }
  function watch() {
    const worker=registration.installing;
    worker?.addEventListener('statechange',()=>{if(worker.state==='installed')setTimeout(refreshButton,0);});
    refreshButton();
  }
  registration.addEventListener('updatefound',watch);
  watch();
  let last=Date.now();
  document.addEventListener('visibilitychange',()=>{
    if(!document.hidden && Date.now()-last>300000){last=Date.now();registration.update().catch(()=>{});}
  });
}
function closeModal() {
  if(modal.open) modal.close();
  request?.abort(); request=null; epoch++; modalKey=''; modalId='';
}
function dialog(key,title,html,id='') {
  request?.abort(); request=null; epoch++; modalKey=key; modalId=id;
  modal.innerHTML=`<header class="dialoghead"><h2 id="modal-title">${esc(title)}</h2>${btn('close',tr('action_close'),{art:'close',only:true})}</header><div class="dialogbody">${html}<div class="modalstatus" role="status"></div></div>`;
  modal.setAttribute('aria-labelledby','modal-title');
  if(!modal.open) modal.showModal();
  modal.scrollTop=0;
  modal.querySelector('[autofocus]')?.focus();
  tickTimer();
}
function message(text,canUndo=false) {
  if(modal.open && !canUndo) {modal.querySelector('.modalstatus').textContent=text;return;}
  clearTimeout(noticeTimeout);
  toast.innerHTML=esc(text)+(canUndo?btn('undo',tr('action_undo')):'');
  noticeTimeout=setTimeout(()=>{toast.replaceChildren();undo=null;},canUndo?3000:4000);
}
function errorMessage(err) {
  if(err?.name==='AbortError') return;
  const key=err?.message==='web_invalid_rule'?'recur_rrule_hint':err?.message==='web_conflict'?'web_conflict':err?.message==='backup_invalid'||err?.code==='invalid'?'backup_invalid':err?.code==='geo'?'place_location_unavailable':err?.code?'web_service_error':'web_storage_error';
  message(tr(key));
}
async function change(fn,{checkpoint=false,undoKey='',undoName='',paint=true}={}) {
  const before=state.backup;
  state=await save(state.revision,fn,{checkpoint});
  broadcast?.postMessage(state.revision);
  undo=undoKey?{backup:before,revision:state.revision}:null;
  if(!undoKey && toast.querySelector('button')) toast.replaceChildren();
  if(paint) render();
  if(undoKey) message(tr(undoKey,undoName),true);
}
async function updateTask(id,fn,opts) {
  await change(s=>{const t=s.backup.tasks.find(r=>r.id===id);if(!t) throw Error('web_conflict');fn(t,s.backup);t.updatedAt=Date.now();},opts);
}
function navigate(page,scope=null) {
  closeModal(); Object.assign(u,{page,scope,drawer:false,selected:null,batch:false,search:'',chosen:new Set()});
  render();window.scrollTo(0,0);
}
function openTask(id) {
  const t=state.backup.tasks.find(t=>t.id===id);
  if(!t) return;
  u.drawer=false;
  if(u.page==='now' || modal.open) {dialog('task',tr('cd_open_task_detail'),detail(state.backup,t,u),id);return;}
  u.selected=id;render();
  if(matchMedia('(max-width:599px)').matches) window.scrollTo(0,0);
}
function confirmChange(title,text,action,label='action_apply') {
  pendingConfirm=action;
  dialog('confirm',title,`<p>${esc(text)}</p><div class="wrap">${btn('confirm',tr(label),{cls:'primary'})}${btn('close',tr('action_cancel'))}</div>`);
}
const getForm=(e)=>Object.fromEntries(new FormData(e).entries());
function setDue(t,date,time='') {
  const old=t.dueDate, previous=t.reminderAt;
  const due=date ? +new Date(date+'T'+(time||'00:00')) : null;
  if(old===due && t.isAllDay===!time) return;
  t.dueDate=due;t.isAllDay=!time;
  t.reminderAt=due==null||t.reminderDisabled?null:(old!=null&&previous!=null?due-(old-previous):time?due:null);
  if(t.recurrenceRule && old!==due) t.recurrenceAnchor=due;
}
function applyDetail(t,db,data,tags) {
  const title=data.title.trim();
  if(!title) throw Error('web_conflict');
  const oldPlan=t.plannedDate;
  Object.assign(t,{title,description:data.description,firstStepCompleted:t.firstStep===data.firstStep.trim()&&t.firstStepCompleted,
    firstStep:data.firstStep.trim()||null,plannedDate:data.plannedDate||null,plannedStartMinute:data.plannedDate?minute(data.plannedTime):null,
    priority:+data.priority,estimatedMinutes:+data.estimatedMinutes||null});
  if(oldPlan && t.plannedDate>oldPlan) t.deferCount=(t.deferCount??0)+1;
  setDue(t,data.due,data.dueTime);
  if(data.reminder!=='keep') {
    t.reminderDisabled=data.reminder==='off';
    t.reminderAt=t.reminderDisabled || t.dueDate==null ? null : t.dueDate-Number(data.reminder)*60000;
  }
  if(data.placeTriggerOverride!==undefined)t.placeTriggerOverride=data.placeTriggerOverride||null;
  if(data.customRule?.trim()) {
    const rule=data.customRule.trim().toUpperCase();
    if(nextDue(rule,Date.now(),Date.now(),Date.now())==null)throw Error('web_invalid_rule');
    data.recurrenceRule=rule;
  }
  if(t.recurrenceRule!==data.recurrenceRule) {t.recurrenceRule=data.recurrenceRule||null;t.recurrenceAnchor=t.recurrenceRule?t.dueDate:null;}
  if(data.projectStartMonth!==undefined) t.projectStartMonth=data.projectStartMonth||null;
  if(data.newCheck.trim()) t.description+=(t.description?'\n':'')+'- [ ] '+data.newCheck.trim();
  const newParent=data.parentTaskId||null, parent=db.tasks.find(row=>row.id===newParent);
  const folder=(parent?.folderId??(parent?null:data.folderId||null));
  if(t.folderId!==folder || t.parentTaskId!==newParent) {
    for(const row of treeRows(db.tasks,t.id)) {row.folderId=folder;row.updatedAt=Date.now();}
    t.parentTaskId=newParent;
  }
  db.taskTagCrossRefs=db.taskTagCrossRefs.filter(r=>r.taskId!==t.id).concat(tags.map(tagId=>({taskId:t.id,tagId})));
}
function ensureNamed(db,table,name,parentId=null) {
  let row=db[table].find(r=>!r.isDeleted && r.name===name && (r.parentId??null)===parentId);
  if(!row) {
    const now=Date.now();
    row={id:crypto.randomUUID(),name,parentId,createdAt:now,updatedAt:now,isDeleted:false,isExpanded:true,sortOrder:db[table].length};
    db[table].push(row);
  }
  return row;
}
function createCaptured(db,data,parentId) {
  let title=data.title.trim(),due=data.due||'',time='',priority=4;
  const tags=[];
  function token(regex,fn) {title=title.replace(regex,(all,prefix,word)=>{fn(word);return prefix;});}
  token(/(^|\s)!([1-4])(?=\s|$)/g,v=>priority=+v);
  token(/(^|\s)#([^\s#]+)/g,v=>tags.push(v));
  let folder=data.folderId||null;
  token(/(^|\s)\/([^\s/]+(?:\/[^\s/]+)*)(?=\s|$)/g,path=>{for(const name of path.split('/')) folder=ensureNamed(db,'folders',name,folder).id;});
  token(/(^|\s)(today|tomorrow|今天|明天|今日|明日|오늘|내일)(?=\s|$)/gi,v=>{if(!due) due=dateKey(localDay(/tomorrow|明天|明日|내일/i.test(v)?1:0));});
  token(/(^|\s)([01]?\d:[0-5]\d|2[0-3]:[0-5]\d)(?=\s|$)/g,v=>{time=v.padStart(5,'0');due=due||dateKey();});
  title=title.trim()||data.title.trim();
  const parent=db.tasks.find(r=>r.id===parentId);
  const t=newTask(title,{folderId:parent?parent.folderId:folder,parentTaskId:parentId||null,priority,plannedDate:data.plannedDate||null});
  setDue(t,due,time); db.tasks.push(t);
  const tagIds=new Set(tags.map(tag=>ensureNamed(db,'tags',tag).id));
  if(u.page==='tag' && u.scope) tagIds.add(u.scope);
  for(const tagId of tagIds) db.taskTagCrossRefs.push({taskId:t.id,tagId});
  return t;
}
function startNow(id) {
  const rows=treeRows(state.backup.tasks,id).filter(t=>!t.isDeleted&&!t.isCompleted);
  const parents=new Set(rows.map(t=>t.parentTaskId));
  const leaf=rows.find(t=>!parents.has(t.id));
  if(leaf) {u.temporary=leaf.id;u.skipped=u.skipped.filter(v=>v!==leaf.id);}
  navigate('now');
}
function timerSeconds(t) {return Math.max(0,Math.floor(((t.elapsed??0)+(t.start?Date.now()-t.start:0))/1000));}
const limit=mode=>mode==='POMODORO'?1500:mode==='TWO_MIN_STARTER'?120:Infinity;
function tickTimer() {
  const timer=state?.timer;
  if(!timer) return;
  const secs=timerSeconds(timer),target=limit(timer.mode),out=target===Infinity?secs:Math.max(0,target-secs);
  for(const el of document.querySelectorAll('[data-timer]')) el.textContent=String(Math.floor(out/60)).padStart(2,'0')+':'+String(out%60).padStart(2,'0');
}
function focus(id) {dialog('focus',tr('web_focus'),focusDialog(state,id),id);}
function startFocus(s,id,mode) {s.timer={taskId:id||null,mode,start:Date.now(),elapsed:0};}
function finishFocus(s) {
  if(!s.timer) return;
  const seconds=Math.min(timerSeconds(s.timer),limit(s.timer.mode)),now=Date.now();
  if(seconds>0) s.backup.focusSessions.push({id:crypto.randomUUID(),taskId:s.timer.taskId,mode:s.timer.mode,durationSeconds:seconds,completedAt:now,createdAt:now,updatedAt:now,isDeleted:false});
  s.timer=null;
}
function download(name,data,type) {
  const url=URL.createObjectURL(new Blob([data],{type}));
  const a=document.createElement('a');a.href=url;a.download=name;document.body.append(a);a.click();a.remove();
  setTimeout(()=>URL.revokeObjectURL(url),30000);
}
function exported() {return {...state.backup,exportedAt:Date.now()};}
function preview(data) {incoming=validateBackup(data);dialog('import',tr('restore_preview_title'),backupPreview(state.backup,incoming));}
function mapSettings() {
  const p=state.prefs;
  const choices=[['google',tr('atlas_map_google')],['mapbox',tr('atlas_map_mapbox')],['amap',tr('atlas_amap_title')]];
  dialog('maps',tr('atlas_map_settings'),form('maps',formLabel(tr('map_settings_default_provider'),select('mapProvider',choices,p.mapProvider??'google'))+
    '<div class="wrap">'+choices.slice(1).map(([v,name])=>btn('mapconfig',name+' · '+tr('web_configure'),{id:v})).join('')+'</div>'+
    `<label class="checkline"><input type="checkbox" name="auto" ${p.autoMainland!==false?'checked':''}>${tr('map_settings_amap_automatic')}</label>`+submit('action_save')));
}
function mapConfig(provider) {
  const p=state.prefs;
  const body=provider==='mapbox'?formLabel(tr('atlas_mapbox_public_token'),input('token',p.mapboxToken,'text','pattern="pk[.].*"'))+
    formLabel(tr('atlas_map_style'),select('style',[['standard',tr('atlas_map_standard')],['satellite',tr('atlas_map_satellite')]],p.mapStyle??'standard')):
    formLabel(tr('web_amap_key'),input('key',p.amapKey))+formLabel(tr('web_amap_code'),input('code',cfg.mapCode,'password'))+
    `<p class="hint">${tr('atlas_amap_privacy_detail')}</p><label class="checkline"><input type="checkbox" name="consent" ${p.amapConsent?'checked':''}>${tr('atlas_amap_consent')}</label>`;
  dialog('mapconfig',tr(provider==='mapbox'?'atlas_map_mapbox':'atlas_amap_title'),form('mapconfig',body+submit('action_save'),provider));
}
function group(key,id='') {
  const tag=key==='tag',db=state.backup;
  dialog('group',tr(tag?(id?'dialog_rename_tag_title':'dialog_create_tag_title'):(id?'dialog_rename_folder_title':'dialog_create_folder_title')),groupDialog(db,key,id),id);
}
function editplace(tagId,p) {dialog('place',tr('place_edit_dialog_title'),placeDialog(tagId,p),p?.id);}
function refreshTriage() {dialog('triage',tr('triage_title'),triageDialog(state.backup,triage));}
function showSettings() {dialog('settings',tr('web_settings'),settingsDialog(state,cfg));}
function bracketState(taskId) {return state.backup.tasks.find(t=>t.id===taskId);}
async function useService(fn) {
  request?.abort();
  const ctrl=new AbortController();request=ctrl;
  const generation=epoch;
  const note=modal.querySelector('.modalstatus');
  if(note) note.textContent=tr(modalKey==='ai' || modalKey==='task'?'ai_analyzing':'webdav_status_working');
  try {const value=await fn({signal:ctrl.signal});return {current:generation===epoch && !ctrl.signal.aborted,value};}
  catch(err) {if(!ctrl.signal.aborted && generation===epoch) throw err;return {current:false};}
  finally {if(request===ctrl) request=null;}
}
function openAI(id='') {
  if(!cfg.ai){showSettings();modal.querySelectorAll('details')[2].open=true;return;}
  if(!id) {dialog('ai',tr('ai_capture_title'),aiDialog());return;}
  const t=bracketState(id);
  dialog('ai',tr('web_breakdown'),`<p>${esc(t.title)}</p>${btn('runbreakdown',tr('web_breakdown'),{id,cls:'primary'})}`,id);
}
function setDeleted(db,id,deleted) {
  for(const r of treeRows(db.tasks,id)) {r.isDeleted=deleted;r.updatedAt=Date.now();}
  if(!deleted) {
    let p=db.tasks.find(t=>t.id===id);
    while(p?.parentTaskId) {p=db.tasks.find(t=>t.id===p.parentTaskId);if(p) p.isDeleted=false;}
  }
}
async function action(key,id,el) {
  const db=state.backup;
  switch(key) {
    case 'applyupdate':if(registration?.waiting){applyingUpdate=true;registration.waiting.postMessage('zero-apply-update');}break;
    case 'nav': navigate(id);break;
    case 'scope': {const [page,scope]=splitGroup(id);navigate(page,scope);break;}
    case 'drawer':u.drawer=!u.drawer;render();break;
    case 'settings':showSettings();break;
    case 'close':closeModal();break;
    case 'closeDetail':if(modal.open) closeModal();else {u.selected=null;render();}break;
    case 'capture':case 'child':dialog('capture',tr('web_capture'),captureDialog(db,u,key==='child'?id:''));break;
    case 'task':openTask(id);break;
    case 'search':navigate('all');root.querySelector('[name=search]')?.focus();break;
    case 'filters':dialog('filters',tr('web_filters'),filterDialog(u,state.prefs.filter));break;
    case 'loadfilter':Object.assign(u,structuredClone(state.prefs.filter));closeModal();render();break;
    case 'day':u.day=id;render();break;
    case 'calmode':u.calMode=id;render();break;
    case 'calstep':{const d=new Date(u.day+'T12:00');if(u.calMode==='week'||u.calMode==='day')d.setDate(d.getDate()+Number(id)*(u.calMode==='week'?7:1));else{d.setDate(1);d.setMonth(d.getMonth()+Number(id));}u.day=dateKey(d);render();break;}
    case 'schedule':{
      const tasks=db.tasks.filter(t=>!t.isCompleted&&!t.isDeleted);
      dialog('schedule',tr('plan_task_title'),(tasks.length?form('schedule',formLabel(tr('web_title'),select('taskId',tasks.map(t=>[t.id,t.title])))+formLabel(tr('plan_start_time_label'),input('time',id,'time'))+submit('action_save')):'')+btn('capture',tr('web_add'),{art:'plus'}));break;}
    case 'batch':u.batch=!u.batch;u.chosen.clear();render();break;
    case 'choose':if(u.chosen.has(id))u.chosen.delete(id);else u.chosen.add(id);render();break;
    case 'chooseall':u.chosen=new Set(listTasks(db,u).map(t=>t.id));render();break;
    case 'batchactions':dialog('batch',tr('vault_batch_actions'),batchDialog(db));break;
    case 'skip':u.temporary=null;u.skipped=u.skipped.filter(v=>v!==id).concat(id);render();break;
    case 'plantoday':await updateTask(id,t=>{t.plannedDate=dateKey();t.plannedStartMinute=null;});if(modal.open)openTask(id);break;
    case 'skiprepeat':closeModal();await change(s=>skipOccurrence(s.backup,id),{undoKey:'undo_task_occurrence_skipped',undoName:bracketState(id).title});break;
    case 'donow':startNow(id);break;
    case 'atlasscope':u.atlasToday=!u.atlasToday;render();break;
    case 'atlaslocate':{u.location=await locate();const groups=atlasGroups(db,u);
      const dist=p=>(p.latitude-u.location.latitude)**2+((p.longitude-u.location.longitude)*Math.cos(u.location.latitude*Math.PI/180))**2;
      if(groups.length)u.place=groups.sort((a,b)=>dist(a.p)-dist(b.p))[0].p.id;
      render();break;}
    case 'mapsettings':mapSettings();break;
    case 'mapconfig':mapConfig(id);break;
    case 'atlasplace':u.place=id;render();break;
    case 'complete':{const was=bracketState(id)?.isCompleted;
      if(modal.open) closeModal();
      await updateTask(id,(t,db)=>{if(t.isCompleted){t.isCompleted=false;t.completedAt=null;}else completeTask(db,id);},{undoKey:was?'undo_restored':'undo_completed',undoName:bracketState(id).title});break;}
    case 'undo':if(undo && undo.revision===state.revision){const prior=undo.backup;await change(s=>{s.backup=prior;});toast.replaceChildren();}break;
    case 'firststep':{
      const run=async()=>{await change(s=>{finishFocus(s);const t=s.backup.tasks.find(t=>t.id===id);t.firstStepCompleted=true;t.updatedAt=Date.now();startFocus(s,id,'STOPWATCH');});focus(id);};
      if(state.timer)confirmChange(tr('web_focus'),tr('focus_switch_prompt'),run,'focus_switch');else await run();break;}
    case 'focus':focus(id);break;
    case 'pausefocus':await change(s=>{const t=s.timer;if(t.start){t.elapsed+=Date.now()-t.start;t.start=null;}else t.start=Date.now();});focus(id);break;
    case 'finishfocus':await change(finishFocus);closeModal();message(tr('web_saved'));break;
    case 'delete':case 'restore':closeModal();u.selected=null;await change(s=>setDeleted(s.backup,id,key==='delete'),{undoKey:key==='delete'?'undo_deleted':'undo_restored',undoName:bracketState(id).title});break;
    case 'purge':{const ids=new Set(treeRows(db.tasks,id).map(t=>t.id));
      confirmChange(tr('action_delete_forever'),tr('trash_delete_scope',bracketState(id).title,ids.size-1),async()=>{
        u.selected=null;await change(s=>{
          s.backup.tasks=s.backup.tasks.filter(t=>!ids.has(t.id));
          for(const name of ['taskTagCrossRefs','taskAttachments']) s.backup[name]=s.backup[name].filter(r=>!ids.has(r.taskId));
          for(const session of s.backup.focusSessions) if(ids.has(session.taskId)) session.taskId=null;
          if(ids.has(s.timer?.taskId))s.timer=null;
        });},'action_delete_forever');break;}
    case 'confirm':{const work=pendingConfirm;closeModal();await work?.();break;}
    case 'newgroup':group(id);break;
    case 'editgroup':{const [key,gid]=splitGroup(id);group(key,gid);break;}
    case 'delgroup':{const [g,gid]=splitGroup(id),tag=g==='tag',table=tag?'tags':'folders',ids=new Set(treeRows(db[table],gid,'parentId').map(r=>r.id));
      confirmChange(tr(tag?'dialog_delete_tag_title':'dialog_delete_folder_title'),tr(tag?'dialog_delete_tag_message':'dialog_delete_folder_message'),async()=>{
        if(ids.has(u.scope)) {u.page='all';u.scope=null;}
        await change(s=>{
          for(const r of s.backup[table]) if(ids.has(r.id)) {r.isDeleted=true;r.updatedAt=Date.now();}
          if(tag) s.backup.taskTagCrossRefs=s.backup.taskTagCrossRefs.filter(r=>!ids.has(r.tagId));
          else for(const t of s.backup.tasks) if(ids.has(t.folderId)){t.folderId=null;t.updatedAt=Date.now();}
        });},'action_delete');break;}
    case 'ordergroup':{const last=id.lastIndexOf(':'),step=Number(id.slice(last+1)),[g,gid]=splitGroup(id.slice(0,last));
      await change(s=>{const rows=s.backup[g==='tag'?'tags':'folders'],row=rows.find(r=>r.id===gid);
        const sib=named(rows).filter(r=>(r.parentId??null)===(row.parentId??null)),i=sib.indexOf(row),j=i+step;
        if(j<0||j>=sib.length)return;[sib[i],sib[j]]=[sib[j],sib[i]];sib.forEach((r,n)=>{r.sortOrder=n;r.updatedAt=Date.now();});});group(g,gid);break;}
    case 'newplace':editplace(id);break;
    case 'editplace':{const p=db.tagPlaces.find(r=>r.id===id);editplace(p.tagId,p);break;}
    case 'delplace':confirmChange(tr('action_delete'),db.tagPlaces.find(p=>p.id===id).label,async()=>change(s=>{s.backup.tagPlaces=s.backup.tagPlaces.filter(p=>p.id!==id);}), 'action_delete');break;
    case 'locate':{const gen=epoch,p=await locate();if(gen===epoch){modal.querySelector('[name=latitude]').value=p.latitude;modal.querySelector('[name=longitude]').value=p.longitude;}break;}
    case 'alerts':await change(s=>{s.prefs.alerts=!s.prefs.alerts;});showSettings();break;
    case 'triage':triage=triageItems(db.tasks).map(t=>t.id);refreshTriage();break;
    case 'triageaction':{const tid=triage[0];if(id==='trash') {closeModal();await change(s=>setDeleted(s.backup,tid,true),{undoKey:'undo_deleted',undoName:bracketState(tid).title});}
      else if(id!=='skip')await updateTask(tid,t=>{t.plannedDate=dateKey(localDay(id==='today'?0:1));t.plannedStartMinute=null;});
      triage.shift();refreshTriage();break;}
    case 'export':download('ZERO-'+dateKey()+'.json',JSON.stringify(exported(),null,2),'application/json');break;
    case 'exportmd':{
      let md='# ZERO\n';
      const byFolder=pathsFor(db.folders);
      for(const [folder,name] of [['',tr('nav_inbox')],...byFolder]) {
        md+='\n## '+name+'\n';
        for(const t of db.tasks.filter(t=>!t.isDeleted&&!t.parentTaskId&&(t.folderId??'')===folder)){
          const depth=new Map();
          for(const row of treeRows(db.tasks,t.id).filter(r=>!r.isDeleted)){
            const d=(depth.get(row.parentTaskId)??-1)+1;depth.set(row.id,d);
            md+='\n'+'  '.repeat(d)+'- ['+(row.isCompleted?'x':' ')+'] '+row.title+(row.description?'\n'+row.description:'');
          }
        }
      }download('ZERO-'+dateKey()+'.md',md,'text/markdown');break;}
    case 'recover':{const p=await read('recovery');if(p)preview(p);else message(tr('restore_previous_unavailable'));break;}
    case 'importconfirm':await change(s=>{s.backup=incoming;s.timer=null;},{checkpoint:true});incoming=null;navigate('all');message(tr('web_saved'));break;
    case 'voice':{const Speech=window.SpeechRecognition??window.webkitSpeechRecognition;
      if(!Speech){message(tr('quick_input_voice_unavailable'));break;}
      const gen=epoch,r=new Speech();r.lang=document.documentElement.lang;r.onresult=e=>{if(gen===epoch){const target=modal.querySelector('[name=title]');target.value=e.results[0][0].transcript;target.focus();}};
      r.onerror=()=>{if(gen===epoch) message(tr('quick_input_voice_unavailable'));};r.start();break;}
    case 'ai':openAI();break;
    case 'breakdown':openAI(id);break;
    case 'runbreakdown':{const t=bracketState(id),res=await useService(opts=>aiBreakdown(cfg.ai,{...t,locale:lang},opts));if(res.current){drafts=[{...t,...res.value,tags:db.taskTagCrossRefs.filter(r=>r.taskId===id).map(r=>db.tags.find(tag=>tag.id===r.tagId)?.name).filter(Boolean)}];dialog('drafts',tr('web_review_drafts'),draftsDialog(drafts,id));}break;}
  }
}
function splitGroup(value) {const idx=value.indexOf(':');return [value.slice(0,idx),value.slice(idx+1)];}

async function submitForm(f,op) {
  const key=f.dataset.form,id=f.dataset.id,data=getForm(f),db=state.backup;
  switch(key) {
    case 'capture':if(data.title.trim()) {
      let saved;
      await change(s=>{saved=createCaptured(s.backup,data,id);});
      closeModal(); if(id)openTask(id);else if(u.page==='tag' && !saved.folderId)render();
      message(tr('web_saved'));
    }break;
    case 'detail':{
      const tags=new FormData(f).getAll('tagId');
      await updateTask(id,(t,db)=>applyDetail(t,db,data,tags));
      if(modal.open)closeModal();message(tr('web_saved'));break;}
    case 'appearance':await change(s=>{Object.assign(s.prefs,data,{capacity:Number(data.capacity)});});showSettings();message(tr('web_saved'));break;
    case 'group':{const {type,name,parentId,trigger}=data;
      if(!name.trim())return;
      await change(s=>{const rows=s.backup[type==='tag'?'tags':'folders'];
        let r=rows.find(v=>v.id===id);
        if(!r){r={id:crypto.randomUUID(),createdAt:Date.now(),sortOrder:rows.length,isExpanded:true,isDeleted:false};rows.push(r);}
        Object.assign(r,{name:name.trim(),parentId:parentId||null,isExpanded:id?data.expanded==='on':true,updatedAt:Date.now()});
        if(type==='tag'){r.isPlaceTag=data.isPlace==='on';r.placeTriggerMode=trigger;}
      });closeModal();break;}
    case 'maps':await change(s=>{s.prefs.mapProvider=data.mapProvider;s.prefs.autoMainland=data.auto==='on';});closeModal();break;
    case 'mapconfig':await change(s=>{if(id==='mapbox'){s.prefs.mapboxToken=data.token.trim();s.prefs.mapStyle=data.style;}
      if(id==='amap'){s.prefs.amapKey=data.key.trim();s.prefs.amapConsent=data.consent==='on';}});if(id==='amap')cfg.mapCode=data.code;mapSettings();break;
    case 'place':await change(s=>{
      const rows=s.backup.tagPlaces,old=rows.find(p=>p.id===id),p=old??{id:crypto.randomUUID(),address:'',createdAt:Date.now(),isEnabled:true};
      Object.assign(p,{tagId:data.tag,label:data.label.trim(),latitude:Number(data.latitude),longitude:Number(data.longitude),radiusMeters:Number(data.radius),updatedAt:Date.now()});
      if(!old)rows.push(p);
      const tag=s.backup.tags.find(t=>t.id===data.tag);tag.isPlaceTag=true;tag.updatedAt=Date.now();
    });group('tag',data.tag);break;
    case 'filters':u.sort=data.sort;u.filters={priority:data.priority,status:data.status,date:data.date};
      if(op==='save')await change(s=>{s.prefs.filter={sort:u.sort,filters:u.filters};});
      closeModal();render();break;
    case 'schedule':await updateTask(data.taskId,t=>{t.plannedDate=u.day;t.plannedStartMinute=minute(data.time);});closeModal();break;
    case 'triagefolder':await updateTask(triage[0],(t,b)=>{for(const r of treeRows(b.tasks,t.id)){r.folderId=data.folder;r.updatedAt=Date.now();}});triage.shift();refreshTriage();break;
    case 'startfocus':await change(s=>{startFocus(s,id,data.mode);});focus(id);break;
    case 'batchmove':case 'batchtag':case 'batchdate':await change(s=>{
      for(const tid of u.chosen) {
        const t=s.backup.tasks.find(r=>r.id===tid);if(!t||t.isDeleted)continue;
        if(key==='batchmove') {if(t.parentTaskId&&!u.chosen.has(t.parentTaskId))t.parentTaskId=null;
          for(const child of treeRows(s.backup.tasks,t.id)) {child.folderId=data.folder||null;child.updatedAt=Date.now();}}
        if(key==='batchtag' && !s.backup.taskTagCrossRefs.some(r=>r.taskId===tid&&r.tagId===data.tag))s.backup.taskTagCrossRefs.push({taskId:tid,tagId:data.tag});
        if(key==='batchdate'){const old=new Date(t.dueDate??0),time=t.dueDate!=null&&!t.isAllDay?String(old.getHours()).padStart(2,'0')+':'+String(old.getMinutes()).padStart(2,'0'):'';setDue(t,data.due,time);}
        t.updatedAt=Date.now();
      }
    });u.chosen=new Set(listTasks(state.backup,u).map(t=>t.id).filter(id=>u.chosen.has(id)));closeModal();render();break;
    case 'aiconfig':{if(op==='test'){const res=await useService(opts=>aiTest(data,opts));if(res.current)message(tr('settings_ai_test_ok',data.model));}
      else {cfg.ai=data;sessionStorage.setItem('zero2do-connections',JSON.stringify(cfg));message(tr('web_saved'));}break;}
    case 'dav':{
      cfg.dav={url:data.url,username:data.username,password:data.password};
      sessionStorage.setItem('zero2do-connections',JSON.stringify(cfg));
      if(op==='push'){confirmChange(tr('settings_webdav_push'),tr('web_cloud_replace'),async()=>{
        dialog('dav',tr('settings_webdav_push'),'');const res=await useService(opts=>webdavPush(cfg.dav,exported(),opts));if(res.current)message(tr('webdav_status_push_ok'));});}
      else if(op==='pull'){const res=await useService(opts=>webdavPull(cfg.dav,opts));if(res.current)preview(res.value);}
      else {const res=await useService(opts=>webdavTest(cfg.dav,opts));if(res.current)message(tr('webdav_status_test_ok'));}
      break;}
    case 'extract':{const file=f.querySelector('[name=image]').files[0],res=await useService(opts=>aiExtract(cfg.ai,{text:data.text,image:file,locale:lang,
      folderPaths:pathsFor(db.folders).map(([,p])=>p.replaceAll(' / ','/')),tagPaths:pathsFor(db.tags).map(([,p])=>p.replaceAll(' / ','/'))},opts));
      if(res.current){if(!res.value.length){message(tr('web_no_matches'));break;}drafts=res.value;dialog('drafts',tr('web_review_drafts'),draftsDialog(drafts,''));}break;}
    case 'drafts':{
      const picked=new FormData(f).getAll('use').map(Number);
      const lines=v=>v.split('\n').map(s=>s.trim()).filter(Boolean);
      await change(s=>{for(const i of picked) {
        const d=drafts[i],b=s.backup,t=id ? b.tasks.find(t=>t.id===id) : newTask(data['title'+i].trim());
        if(!id){b.tasks.push(t);t.priority=d.priority;t.estimatedMinutes=d.estimatedMinutes;
          t.folderId=pathsFor(b.folders).find(([,p])=>p.replaceAll(' / ','/')===d.folderPath)?.[0]??null;
          if(d.dueDateIso){const [date,time]=d.dueDateIso.split(/[ T]/);setDue(t,date,time??'');}}
        t.title=data['title'+i].trim();t.firstStep=data['step'+i].trim()||null;t.estimatedMinutes=d.estimatedMinutes??t.estimatedMinutes;t.updatedAt=Date.now();
        t.description=[data['desc'+i],...lines(data['checks'+i]).map(v=>'- [ ] '+v)].filter(Boolean).join('\n');
        const tagIds=new Set(data['tags'+i].split(/[,，、]/).map(v=>v.trim()).filter(Boolean).map(v=>ensureNamed(b,'tags',v).id));
        b.taskTagCrossRefs=b.taskTagCrossRefs.filter(r=>r.taskId!==t.id).concat([...tagIds].map(tagId=>({taskId:t.id,tagId})));
        for(const name of lines(data['subs'+i])){
          const original=d.subtasks.find(x=>x.title===name),sub=newTask(name,{parentTaskId:t.id,folderId:t.folderId,priority:original?.priority??4,estimatedMinutes:original?.estimatedMinutes??null});
          if(original?.dueDateIso){const [date,time]=original.dueDateIso.split(/[ T]/);setDue(sub,date,time??'');}
          b.tasks.push(sub);
          for(const tag of original?.tags??[])b.taskTagCrossRefs.push({taskId:sub.id,tagId:ensureNamed(b,'tags',tag).id});
        }
      }});closeModal();if(id)openTask(id);else navigate('inbox');message(tr('web_saved'));break;}
  }
}
const guarded=fn=>async(...args)=>{try{await fn(...args);}catch(err){
  if(err?.message==='web_conflict'){closeModal();state=await read();render();}
  errorMessage(err);
}};
installTreeDrag(guarded(async(type,id,target,zone)=>{
  await change(s=>moveGroup(s.backup[type==='tag'?'tags':'folders'],id,target,zone));
}));
let swipe;
document.addEventListener('pointerdown',e=>{
  const card=e.target.closest('.focuscard');
  swipe=card && !e.target.closest('button,input')?{x:e.clientX,y:e.clientY,width:card.clientWidth}:null;
});
document.addEventListener('pointercancel',()=>{swipe=null;});
document.addEventListener('pointerup',e=>{
  if(swipe && Math.abs(e.clientX-swipe.x)>swipe.width*.30 && Math.abs(e.clientY-swipe.y)<Math.abs(e.clientX-swipe.x)/2) {
    const current=runway(state.backup.tasks,u).queue[0];
    if(current)guarded(action)('skip',current.id);
  }
  swipe=null;
});
let hold;
function cancelHold(){if(hold){clearTimeout(hold.timeout);hold.el.classList.remove('holding');hold=null;}}
document.addEventListener('pointerdown',e=>{
  const el=e.target.closest('[data-action="complete"]');if(!el||e.button!==0)return;
  cancelHold();el.setPointerCapture?.(e.pointerId);el.classList.add('holding');
  hold={el,x:e.clientX,y:e.clientY,timeout:setTimeout(guarded(async()=>{cancelHold();await action('complete',el.dataset.id,el);}),300)};
});
document.addEventListener('pointermove',e=>{if(hold && Math.hypot(e.clientX-hold.x,e.clientY-hold.y)>10)cancelHold();});
for(const event of ['pointerup','pointercancel','lostpointercapture'])document.addEventListener(event,cancelHold);
window.addEventListener('blur',cancelHold);
document.addEventListener('click',guarded(async e=>{
  const el=e.target.closest('[data-action]');if(!el)return;
  if(el.dataset.action==='complete' && e.detail!==0)return;
  const pending=document.querySelector('dialog[open] form[data-form=detail][data-dirty]')??root.querySelector('form[data-form=detail][data-dirty]');
  if(pending && !['undo','delete','purge'].includes(el.dataset.action)){
    if(!pending.reportValidity())return;
    const data=getForm(pending),tags=new FormData(pending).getAll('tagId');
    await updateTask(pending.dataset.id,(t,b)=>applyDetail(t,b,data,tags),{paint:false});
    delete pending.dataset.dirty;
  }
  await action(el.dataset.action,el.dataset.id,el);
}));
document.addEventListener('submit',guarded(async e=>{
  const f=e.target.closest('form[data-form]');if(!f)return;e.preventDefault();
  if(f.dataset.submitting)return;f.dataset.submitting='yes';
  try{await submitForm(f,e.submitter?.value);}finally{delete f.dataset.submitting;}
}));
document.addEventListener('change',guarded(async e=>{
  const el=e.target;
  if(el.name==='import' && el.files?.[0]){
    const gen=epoch,file=el.files[0];
    try{const data=JSON.parse(await file.text());if(epoch===gen)preview(data);}
    catch{message(tr('backup_invalid'));el.value='';}
  } else if(el.matches('[data-check]')){
    const f=el.closest('form'),notes=f.elements.description,lines=notes.value.split('\n'),index=+el.dataset.check;
    const item=checklist(notes.value).find(c=>c.index===index);
    if(!item){el.checked=!el.checked;return;}
    lines[index]=lines[index].replace(/^(\s*[-*+]\s+\[)[ xX](\])/,(_,a,b)=>a+(el.checked?'x':' ')+b);
    notes.value=lines.join('\n');
    const data=getForm(f),tags=new FormData(f).getAll('tagId');
    await updateTask(el.dataset.id,(t,db)=>applyDetail(t,db,data,tags),{paint:false});
    if(!modal.open)render();else openTask(el.dataset.id);
  }
}));
document.addEventListener('input',e=>{
  const edit=e.target.closest('form[data-form=detail]');if(edit)edit.dataset.dirty='true';
  if(e.target.name==='search') {
    u.search=e.target.value;
    const caret=e.target.selectionStart;render();
    const f=root.querySelector('[name=search]');f.focus();try{f.setSelectionRange(caret,caret);}catch{}
  }
});
modal.addEventListener('cancel',e=>{e.preventDefault();closeModal();});
document.addEventListener('keydown',e=>{
  if(e.key==='Escape' && !modal.open) {if(u.drawer || u.selected){u.drawer=false;u.selected=null;render();}return;}
  if(!(e.ctrlKey||e.metaKey)) return;
  const key=e.key.toLowerCase(),cmd={n:['capture',''],f:['search',''],',':['settings',''],'1':['nav','inbox'],'2':['nav','today'],'3':['nav','calendar'],'4':['nav','matrix'],'5':['nav','all']}[key];
  if(cmd){e.preventDefault();guarded(action)(...cmd);}
});
const refresh=guarded(async()=>{
  if(modal.open || document.activeElement?.closest('form') || document.querySelector('form[data-dirty]') || !state)return;
  const latest=await read();
  if(latest.revision!==state.revision){state=latest;undo=null;render();}
});
broadcast?.addEventListener('message',refresh);
window.addEventListener('focus',refresh);
document.addEventListener('visibilitychange',()=>{if(!document.hidden)refresh();else cancelHold();});
systemDark.addEventListener('change',()=>{if(state)design();});
setInterval(tickTimer,1000);
const sent=new Set(), zones=new Map();
let checking=false,lastClock='';
async function clockUpdate() {
  if(!state||document.hidden||checking)return;
  const stamp=dateKey()+' '+new Date().getHours()+':'+new Date().getMinutes();
  if(stamp!==lastClock && !modal.open && !document.activeElement?.closest('input,form,textarea') && !u.selected) {lastClock=stamp;render();}
  if(!state.prefs.alerts)return;
  checking=true;
  try {
    const db=state.backup,now=Date.now(),open=db.tasks.filter(t=>!t.isDeleted&&!t.isCompleted);
    for(const t of open){const sig=t.id+'/'+t.reminderAt;
      if(t.reminderAt!=null && !t.reminderDisabled && now>=t.reminderAt && now-t.reminderAt<60000 && !sent.has(sig)){
        sent.add(sig);message(tr('web_deadline_alert',t.title));}}
    const places=db.tagPlaces.filter(p=>p.isEnabled!==false && db.tags.some(t=>t.id===p.tagId&&t.isPlaceTag&&!t.isDeleted));
    if(!places.length)return;
    const here=await locate();
    for(const p of places) {
      const rad=n=>n*Math.PI/180;
      const a=Math.sin(rad(p.latitude-here.latitude)/2)**2+Math.cos(rad(here.latitude))*Math.cos(rad(p.latitude))*Math.sin(rad(p.longitude-here.longitude)/2)**2;
      const inside=6371000*2*Math.asin(Math.min(1,Math.sqrt(a))) <= p.radiusMeters;
      const previous=zones.get(p.id);zones.set(p.id,inside);
      if(previous==null || previous===inside)continue;
      const tag=db.tags.find(t=>t.id===p.tagId),mode=inside?'ENTER':'EXIT';
      const matches=open.filter(t=>{const rule=t.placeTriggerOverride??tag?.placeTriggerMode??'ENTER';
        return (rule===mode||rule==='BOTH') && db.taskTagCrossRefs.some(r=>r.taskId===t.id&&r.tagId===p.tagId);});
      if(matches.length)message(p.label+' · '+matches.map(t=>t.title).join(', '));
    }
  } catch{}finally{checking=false;}
}
setInterval(clockUpdate,30000);
language('system');
try {
  state=await read();
  try{Object.assign(cfg,JSON.parse(sessionStorage.getItem('zero2do-connections')??'{}'));}catch{}
  render();
  registerOffline().catch(()=>{});
  const share=new URLSearchParams(location.search);
  const shared=[share.get('title'),share.get('text'),share.get('url')].filter(Boolean).join(' ');
  if(shared){history.replaceState(null,'',location.pathname);dialog('capture',tr('web_capture'),captureDialog(state.backup,u,'',shared));}
} catch(err){root.innerHTML=`<main class="pad"><h1>ZERO</h1><p>${tr('web_storage_unavailable')}</p></main>`;console.error(err);}
