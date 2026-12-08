import {appendChecklistRows,checklistLabel,checklistQuantity,editChecklistRow,freshChecklist,uncheckedText} from './checklist.mjs';
import {createNextInstallment} from './installments.mjs';
import {installmentSettings,installmentDialog,readInstallment,updateInstallmentDialog} from './installment-dialog.mjs';
import {tr,esc,btn,icon,formLabel,input,select,textArea,lang,language,fmtDate,pathsFor,minute,named,checklist} from './ui.mjs';
import {resolveInstallmentReminder,taskReminderTrigger,moveTaskReminder,dateKey,localDay,newTask,newCalendarEvent,completeTask,nextDue,skipOccurrence,duplicateTaskSubtree,exportIcs,shiftPlannedTime,shiftExtraReminders,treeRows,overdue,triageItems,validateBackup,runway,parseRecurrenceRule,serializeRecurrenceRule,hapticDurationMs} from './model.mjs';
import {installTaskGestures,moveTask} from './task-gestures.mjs';
import {installTreeDrag,moveGroup} from './tree.mjs';
import {mountAtlas} from './maps.mjs';
import {openWorkspace,read,save,selectWorkspace,readGuest} from './store.mjs';
import * as account from './cloud-api.mjs';
import {cloudConfig} from './cloud-config.mjs';
import {createRealtimeWatcher} from './cloud-realtime.mjs';
import {accountView,inboxButton,inboxList,sharingView} from './cloud-account.mjs';
import {changesSince,materialize,inviteToken,protectSharedRestore,decodeSavedFilter,encodeSavedFilter} from './cloud-sync.mjs';
import {executionView,executionTaskActions,mountExecution,updateExecutionClock} from './execution.mjs';
import {mountAndroidOverlay,updateOverlayClock} from './overlays.mjs';
import {atlasView,atlasGroups,atlasRoute} from './atlas-view.mjs';
import {settingsView,settingsTitle} from './settings-view.mjs';
import {activateUpdate,checkForUpdate} from './web-update.mjs';
import {defaultQuickPlan,editQuickToken,fitQuickPlans,parseQuickCaptureTokens} from './quick-input.mjs';
import {buildTemplateFromSubtree,instantiateTemplate} from './templates.mjs';
import {createUndoPatch,applyUndoPatch,pushUndoEntry} from './undo.mjs';
import {reminderStamp,sidebar,vault,detail,detailDateValue,listTasks,isTaskList,weeklyView} from './views.mjs';
import {captureDialog,groupDialog,placeDialog,filterDialog,triageDialog,focusDialog,backupPreview,batchDialog,aiDialog,draftsDialog,onboardingDialog,eventDialog,saveTemplateDialog,templatesDialog,form,submit} from './dialogs.mjs';
import {pushSupported,restoreWebPush,subscribeWebPush,unsubscribeWebPush} from './push.mjs';
import {webdavTest,webdavPush,webdavPull,aiExtract,aiBreakdown,aiTest,locate,searchWebPlaces} from './integrations.mjs';
const root=document.querySelector('#root'), modal=document.querySelector('#modal'), toast=document.querySelector('#toast');
const u={page:'now',scope:null,selected:null,search:'',skipped:[],temporary:null,day:dateKey(),sort:'manual',filters:{},batch:false,chosen:new Set(),drawer:false};
let cancelConfirmation,pushEnabled=false,icsFeedUrl='';
let state,modalKey='',modalId='',epoch=0,undoStack=[],noticeTimeout,triage=[],incoming,drafts=[],pendingConfirm,request=null;
const cfg={};
const connectionKey=()=>account.session()?.id?'zero2do-connections:'+account.session().id:'zero2do-connections';
const savedFilterViews=prefs=>{
  if(Array.isArray(prefs?.savedFilters)) return prefs.savedFilters.map(decodeSavedFilter);
  return prefs?.filter ? [{id:'legacy',name:'',sort:prefs.filter.sort??'manual',filters:prefs.filter.filters??{}}] : [];
};
async function compressImageToBase64(file) {
  const url=URL.createObjectURL(file);
  try {
    const img=await new Promise((resolve,reject)=>{const i=new Image();i.onload=()=>resolve(i);i.onerror=reject;i.src=url;});
    const maxDim=Math.max(img.naturalWidth,img.naturalHeight);
    if(!maxDim) return null;
    const scale=maxDim>1600?1600/maxDim:1;
    const w=Math.max(1,Math.round(img.naturalWidth*scale)),h=Math.max(1,Math.round(img.naturalHeight*scale));
    const canvas=document.createElement('canvas');
    canvas.width=w;canvas.height=h;
    canvas.getContext('2d').drawImage(img,0,0,w,h);
    for(const q of [0.9,0.75,0.6,0.45]) {
      const b64=canvas.toDataURL('image/jpeg',q).split(',')[1]??'';
      if(b64 && b64.length<=Math.floor(1024*1024/3)*4) return b64;
    }
    return null;
  } finally {URL.revokeObjectURL(url);}
}
async function fileToBase64Limited(file, maxBytes=3*1024*1024) {
  if(file.type?.startsWith('image/')) {
    const b64=await compressImageToBase64(file);
    if(b64) {
      const sizeBytes=Math.floor(b64.length*3/4);
      return {fileName:file.name||'image.jpg', mimeType:'image/jpeg', dataBase64:b64, sizeBytes};
    }
    return null;
  }
  if(file.size > maxBytes) return {tooLarge:true};
  const buf=await file.arrayBuffer();
  if(buf.byteLength===0) return null;
  if(buf.byteLength > maxBytes) return {tooLarge:true};
  const bytes=new Uint8Array(buf);
  let bin='';
  for(let i=0;i<bytes.length;i+=0x8000) bin+=String.fromCharCode(...bytes.subarray(i,i+0x8000));
  return {fileName:file.name||'attachment', mimeType:file.type||'application/octet-stream', dataBase64:btoa(bin), sizeBytes:buf.byteLength};
}
const lastSyncedPrefAt=Object.create(null);
function upsertSyncedPrefRow(db,id,payload,updatedAt=Date.now()) {
  db.syncedPreferences??=[];
  const existing=db.syncedPreferences.find(r=>r.id===id);
  if(existing){existing.payload=payload;existing.updatedAt=updatedAt;}
  else db.syncedPreferences.push({id,payload,updatedAt});
  lastSyncedPrefAt[id]=updatedAt;
}
function mirrorSyncedPreferences(s,kinds=['prefs']) {
  const db=s.backup, p=s.prefs, now=Date.now();
  if(kinds.includes('prefs')) {
    let base={};
    try{base=JSON.parse(db.syncedPreferences?.find(r=>r.id==='prefs')?.payload||'{}');}catch{}
    const payload={
      ...base,
      weekStart:p.weekStart??'monday',
      allDayReminderMinutes:p.allDayReminderMinutes??540,
      dailyCapacityMinutes:p.capacity??240,
      hideCompletedTasks:p.hideCompletedTasks!==false
    };
    upsertSyncedPrefRow(db,'prefs',JSON.stringify(payload),now);
  }
  if(kinds.includes('filters')) {
    const views=savedFilterViews(p).map(encodeSavedFilter);
    upsertSyncedPrefRow(db,'filters',JSON.stringify(views),now);
  }
  if(kinds.includes('installments')) {
    upsertSyncedPrefRow(db,'installments',JSON.stringify(p.installmentRules??{}),now);
  }
}
function applySyncedPreferencesFromBackup(s) {
  const rows=s.backup?.syncedPreferences;
  if(!Array.isArray(rows)||!rows.length) return;
  for(const row of rows) {
    if(!row?.id || !row.payload || (lastSyncedPrefAt[row.id]??0) >= (row.updatedAt??0)) continue;
    lastSyncedPrefAt[row.id]=row.updatedAt??Date.now();
    try {
      const parsed=JSON.parse(row.payload);
      if(row.id==='prefs' && parsed && typeof parsed==='object') {
        const ws=String(parsed.weekStart||'').toLowerCase();
        if(['sunday','monday','saturday'].includes(ws)) s.prefs.weekStart=ws;
        if(Number.isInteger(parsed.allDayReminderMinutes) && parsed.allDayReminderMinutes>=0 && parsed.allDayReminderMinutes<1440) {
          s.prefs.allDayReminderMinutes=parsed.allDayReminderMinutes;
        }
        if(Number.isInteger(parsed.dailyCapacityMinutes) && parsed.dailyCapacityMinutes>=60 && parsed.dailyCapacityMinutes<=720) {
          s.prefs.capacity=parsed.dailyCapacityMinutes;
        }
        if(typeof parsed.hideCompletedTasks==='boolean') s.prefs.hideCompletedTasks=parsed.hideCompletedTasks;
      } else if(row.id==='filters' && Array.isArray(parsed)) {
        s.prefs.savedFilters=parsed.slice(0,12).map(decodeSavedFilter);
      } else if(row.id==='installments' && parsed && typeof parsed==='object' && !Array.isArray(parsed)) {
        s.prefs.installmentRules={...(s.prefs.installmentRules??{}), ...parsed};
      }
    } catch {}
  }
}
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
// Watch both pane width and caption metrics when the system text size changes.
const quickSizeObserver=new ResizeObserver(entries=>{
  const row=entries[0]?.target.closest('.quick-plans');
  requestAnimationFrame(()=>{if(row?.isConnected)fitQuickPlans(row);});
});
function appendActivityLog(s,taskId,body) {
  const authorName=account.session()?.nickname||'ZERO';
  const now=Date.now();
  s.backup.taskComments??=[];
  s.backup.taskComments.push({id:crypto.randomUUID(),taskId,authorName,body,kind:'ACTIVITY',createdAt:now,updatedAt:now,isDeleted:false});
}
const isReadOnlyTask=id=>Boolean(state?.cloud?.readOnlyTaskIds?.includes(id));
function render() {
  removeMap?.(); removeMap=null;
  design();
  const identity=account.session();
  u.accountId=identity?.id??null;
  u.accountNickname=identity?.nickname??'';
  u.sharedTaskIds=new Set(state.cloud?.sharedTaskIds??[]);
  u.readOnlyTaskIds=new Set(state.cloud?.readOnlyTaskIds??[]);
  const lastSeen=Number(state.prefs.lastActivitySeenAt??0);
  u.unreadActivityCount=(state.backup.taskComments??[]).filter(c=>!c.isDeleted&&(c.createdAt??0)>lastSeen&&(!identity?.nickname||c.authorName!==identity.nickname)).length;
  u.aiConfigured=Boolean(cfg.ai);
  u.continuous=Boolean(state.prefs.continuous);
  if(u.batch && u.chosen.size){
    const visible=listTasks(state.backup,u,state.prefs.hideCompletedTasks);
    u.chosen=new Set(visible.filter(task=>u.chosen.has(task.id) && !isReadOnlyTask(task.id)).map(task=>task.id));
  }
  const db=state.backup,isNow=u.page==='now',selected=db.tasks.find(t=>t.id===u.selected);
  const theme=state.prefs.execution, globalPalette=document.documentElement.dataset.theme;
  const atlasDark=state.prefs.atlasDark;
  const palette=isNow && theme!=='atlas'?'dark':isNow && atlasDark!=null?(atlasDark?'dark':'light'):globalPalette;
  const switchPart=(id,label,art,count,active)=>`<button type="button" data-action="nav" data-id="${id}" class="${active?'active':''}" aria-pressed="${active}">${icon(art)}<span>${esc(tr(label))}</span>${count>0?`<small>${String(count).padStart(2,'0')}</small>`:''}</button>`;
  const backlogCount=triageItems(db.tasks).length;
  root.innerHTML=`<div class="shell ${u.drawer?'open':''} ${!isNow&&selected?'withdetail':''} ${u.treeHidden?'treehidden':''}" data-mode="${isNow?'now':'vault'}" data-execution="${esc(theme)}" data-palette="${palette}" data-accent="${esc(state.prefs.accent)}">
    ${isNow?`<main class="execution-stage">${theme==='atlas'?atlasView(state,u):executionView(state,u,cfg)}</main>`:
      `<div class="vaultgrid">${sidebar(db,u,savedFilterViews(state.prefs))}${btn('drawer',tr('action_close'),{cls:'drawerback',only:true})}<main class="listpane">${vault(state,u)}</main><aside class="detailpane">${detail(db,selected,u,state.prefs.hideCompletedTasks)}</aside></div>`}
    <div data-inbox-bar ${cloudInvitations.length?'':'hidden'}>${inboxButton(cloudInvitations)}</div>
    <nav class="modebar" aria-label="${tr('web_workspace')}">${switchPart('now','mode_now','bolt',runway(db.tasks,u).queue.length,isNow)}${switchPart('all','mode_vault','vaultmode',backlogCount,!isNow)}</nav>
    <span id="update-control">${updateButton()}</span></div>`;
  document.querySelector('meta[name=theme-color]').content=palette==='dark'?'#09090B':'#F7F7F9';
  quickSizeObserver.disconnect();
  const quickPlans=root.querySelector('.quick-plans');
  if(quickPlans) {
    quickPlans.closest('form').addEventListener('focusin',()=>fitQuickPlans(quickPlans));
    quickSizeObserver.observe(quickPlans);
    quickSizeObserver.observe(quickPlans.querySelector('[data-action=quickplan] span'));
    fitQuickPlans(quickPlans);
  }
  mountExecution(root,state,u,guarded(action));
  const map=root.querySelector('#atlas-map');
  if(map) {
    const groups=atlasGroups(db,u);
    removeMap=mountAtlas(map,{places:groups.map(g=>g.p),dark:palette==='dark',threeD:u.atlas3D!==false,selectedId:u.place??groups[0]?.p.id,route:atlasRoute(groups,u),centerOnDevice:u.atlasCenterDevice,
      prefs:{...state.prefs,amapSecurityCode:cfg.mapCode},deviceLocation:u.location,title:tr('atlas_brand'),
      onSelect:id=>{u.place=id;u.atlasTaskId=null;u.atlasCenterDevice=false;render();},
      onError:()=>{const note=root.querySelector('[data-map-status]');if(note)note.textContent=tr('web_map_fallback');}});
  }
  tickTimer();
  requestAnimationFrame(syncCalScrollHint);
  const scroller=root.querySelector('.cal-inline-scroll');
  scroller?.addEventListener('scroll',syncCalScrollHint,{passive:true});
}
function renderCalendarDay() {
  const month=root.querySelector('.cal-month');
  if(!month || matchMedia('(prefers-reduced-motion: reduce)').matches) {
    render();
    return;
  }

  // A render replaces the pane. Sample the visible heights first so a second tap
  // can continue from the current frame, including a drawer already closing.
  const previous=new Map();
  for(const slot of month.querySelectorAll('.cal-agenda-slot')) {
    const agenda=slot.querySelector('.cal-inline-agenda');
    previous.set(slot.dataset.week,{
      agenda, height:slot.getBoundingClientRect().height, opacity:agenda?getComputedStyle(agenda).opacity:0
    });
  }
  const summaryOpacity=getComputedStyle(month).getPropertyValue('--cal-summary-opacity').trim() || '1';
  render();
  const next=root.querySelector('.cal-month');
  const motion={duration:300,easing:'cubic-bezier(.4,0,.2,1)'};
  next.animate([{'--cal-summary-opacity':summaryOpacity},
    {'--cal-summary-opacity':next.classList.contains('has-drawer')?'0':'1'}],{...motion,duration:160});
  for(const slot of next.querySelectorAll('.cal-agenda-slot')) {
    const old=previous.get(slot.dataset.week);
    const agenda=slot.firstElementChild;
    if(!old?.height && !agenda) continue;
    const start=old?.height ?? 0, end=slot.getBoundingClientRect().height;
    if(Math.abs(start-end)>0.5) {
      slot.animate([{flexBasis:start+'px'},{flexBasis:end+'px'}],motion)
        .addEventListener('finish',syncCalScrollHint,{once:true});
    }
    if(old?.agenda && old.agenda.dataset.day!==agenda?.dataset.day) {
      old.agenda.getAnimations().forEach(animation=>animation.cancel());
      old.agenda.inert=true;
      slot.append(old.agenda);
      old.agenda.animate([{opacity:old.opacity},{opacity:0}],{...motion,duration:160})
        .addEventListener('finish',()=>old.agenda.remove(),{once:true});
    }
    if(agenda) {
      const opacity=old?.agenda?.dataset.day===agenda.dataset.day?old.opacity:0;
      agenda.animate([{opacity},{opacity:1}],{...motion,duration:200});
    }
  }
}
function syncCalScrollHint() {
  const body=root.querySelector('.cal-agenda-slot.open .cal-inline-body'),scroller=body?.querySelector('.cal-inline-scroll');
  if(body&&scroller) body.dataset.more=String(scroller.scrollHeight-scroller.scrollTop-scroller.clientHeight>6);
}
function updateButton() {
  return registration?.waiting && navigator.serviceWorker.controller ? btn('applyupdate',tr('web_apply_update'),{art:'bolt',only:true}) : '';
}
async function registerOffline() {
  if(!('serviceWorker' in navigator))return;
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
  navigator.serviceWorker.addEventListener('controllerchange',refreshButton);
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
  modal.dataset.view=key;
  modal.dataset.palette=key==='settings'?document.documentElement.dataset.theme:root.querySelector('.shell').dataset.palette;
  modal.dataset.accent=state.prefs.accent;
  const back=key==='settings' && id;
  modal.innerHTML=`<header class="dialoghead"><h2 id="modal-title">${esc(title)}</h2>${btn(back?'settingsPage':'close',tr(back?'cd_back_to_list':'action_close'),{art:back?'prev':'close',only:true})}</header><div class="dialogbody">${html}<div class="modalstatus" role="status"></div></div>`;
  modal.setAttribute('aria-labelledby','modal-title');
  if(!modal.open) modal.showModal();
  mountAndroidOverlay(modal);
  modal.scrollTop=0;
  modal.querySelector('[autofocus]')?.focus();
  tickTimer();
}
function dismissDialog() {
  if(modalKey.startsWith('checklist') && checkOrigin){returnToChecklist();return;}
  const returned=modalKey==='confirm'?cancelConfirmation:null;
  if(modalKey==='settings'&&modalId){showSettings();return;}
  closeModal();cancelConfirmation=null;returned?.();
}
function message(text,canUndo=false) {
  if(modal.open && !canUndo) {modal.querySelector('.modalstatus').textContent=text;return;}
  clearTimeout(noticeTimeout);
  toast.innerHTML=esc(text)+(canUndo?btn('undo',tr('action_undo')):'');
  noticeTimeout=setTimeout(()=>{toast.replaceChildren();},canUndo?4500:4000);
}
function errorMessage(err) {
  if(err?.name==='AbortError') return;
  if(err?.message?.startsWith('cloud_')) {message(tr(err.message));return;}
  const key=err?.message==='web_invalid_rule'?'recur_rrule_hint':err?.message==='web_conflict'?'web_conflict':err?.message==='backup_invalid'||err?.code==='invalid'?'backup_invalid':err?.code==='geo'?'place_location_unavailable':err?.code?'web_service_error':'web_storage_error';
  message(tr(key));
}
async function change(fn,{checkpoint=false,undoKey='',undoName='',undoArgs=null,undo:undoFn=null,triageRestoreId=null,paint=true}={}) {
  const trackUndo=Boolean(undoKey || undoFn);
  const before=trackUndo?structuredClone(state.backup):null;
  const beforeTimer=trackUndo && state.timer?structuredClone(state.timer):null;
  state=await save(state.revision,fn,{checkpoint});
  broadcast?.postMessage(state.revision);
  scheduleSync();
  if(checkpoint){
    undoStack=[];
    if(toast.querySelector('button'))toast.replaceChildren();
  }else if(trackUndo){
    const spec=undoFn?undoFn():{key:undoKey,args:undoArgs??[undoName]};
    if(spec?.key){
      const patch=createUndoPatch(before,state.backup,{
        id:crypto.randomUUID(),
        key:spec.key,
        args:spec.args??[],
        timerBefore:beforeTimer,
        timerAfter:state.timer?structuredClone(state.timer):null,
        triageRestoreId:spec.triageRestoreId??triageRestoreId
      });
      if(patch){
        undoStack=pushUndoEntry(undoStack,patch);
        if(paint)render();
        message(tr(spec.key,...patch.args),true);
        return;
      }
    }
    if(toast.querySelector('button'))toast.replaceChildren();
  }else if(toast.querySelector('button')){
    toast.replaceChildren();
  }
  if(paint)render();
}
async function updateTask(id,fn,opts) {
  await change(s=>{const t=s.backup.tasks.find(r=>r.id===id);if(!t) throw Error('web_conflict');fn(t,s.backup);t.updatedAt=Date.now();},opts);
}
function navigate(page,scope=null) {
  if(u.page!=='now')u.lastVault={page:u.page,scope:u.scope};
  if(page!==u.page || scope!==u.scope)u.filters={};
  closeModal(); Object.assign(u,{page,scope,revealedProject:null,drawer:false,selected:null,batch:false,search:'',searchOpen:false,chosen:new Set()});
  render();window.scrollTo(0,0);
}
function openTask(id) {
  const t=state.backup.tasks.find(t=>t.id===id);
  if(!t) return;
  u.drawer=false;
  if(u.selected!==id)u.revealedProject=null;
  if(u.page==='now' || modal.open) {dialog('task',tr('cd_open_task_detail'),detail(state.backup,t,u,state.prefs.hideCompletedTasks),id);return;}
  u.selected=id;render();
  if(matchMedia('(max-width:599px)').matches) window.scrollTo(0,0);
}
function confirmChange(title,text,action,label='action_apply') {
  const returnId=modalId;
  cancelConfirmation=modalKey==='focus'?()=>focus(returnId):null;
  pendingConfirm=action;
  dialog('confirm',title,`<p>${esc(text)}</p><div class="wrap">${btn('confirm',tr(label),{cls:'primary'})}${btn('close',tr('action_cancel'))}</div>`);
}
const getForm=(e)=>Object.fromEntries(new FormData(e).entries());
function setDue(t,date,time='') {
  const old=t.dueDate, oldAllDay=t.isAllDay, previous=t.reminderAt;
  const due=date ? +new Date(date+'T'+(time||'00:00')) : null;
  if(old===due && t.isAllDay===!time) return;
  t.dueDate=due;t.isAllDay=!time;
  const inherited=resolveInstallmentReminder(t.installmentReminderRule,due,t.isAllDay);
  t.reminderAt=due==null||t.reminderDisabled?null:inherited??
    (old!=null&&previous!=null?moveTaskReminder(old,previous,due,oldAllDay,t.isAllDay,state.prefs.allDayReminderMinutes):time?due:null);
  t.extraReminders=shiftExtraReminders(t.extraReminders,old,due,oldAllDay,t.isAllDay,null,state.prefs.allDayReminderMinutes,t.reminderDisabled)
    .filter(ts=>ts!==t.reminderAt);
  if(t.recurrenceRule && old!==due) t.recurrenceAnchor=due;
}
function applyDeadlineFields(t,data) {
  setDue(t,data.due,data.dueTime);
  if(data.reminder==='keep')return;
  t.reminderDisabled=data.reminder==='off';
  delete t.installmentReminderRule;
  if(t.dueDate==null && !t.reminderDisabled) {
    t.installmentReminderRule=['preset',Number(data.reminder),state.prefs.allDayReminderMinutes??540].join(':');
  }
  t.reminderAt=t.reminderDisabled || t.dueDate==null ? null :
    taskReminderTrigger(t.dueDate,t.isAllDay,Number(data.reminder),state.prefs.allDayReminderMinutes);
  if(t.reminderDisabled || t.dueDate==null) t.extraReminders=[];
  else if(Array.isArray(t.extraReminders)) t.extraReminders=t.extraReminders.filter(ts=>ts!==t.reminderAt).slice(0,4);
}
function applyDetail(t,db,data,tags) {
  const title=data.title.trim();
  if(!title) throw Error('web_conflict');
  const oldPlan=t.plannedDate;
  // Browser textareas normalize line breaks, even when only a different field changed.
  const previousNote=t.description??'';
  const description=previousNote.replace(/\r\n|\r/g,'\n')===data.description?previousNote:data.description;
  Object.assign(t,{title,description,firstStepCompleted:t.firstStep===data.firstStep.trim()&&t.firstStepCompleted,
    firstStep:data.firstStep.trim()||null,plannedDate:data.plannedDate||null,plannedStartMinute:data.plannedDate?minute(data.plannedTime):null,
    priority:+data.priority,estimatedMinutes:+data.estimatedMinutes||null});
  if(oldPlan && t.plannedDate>oldPlan) t.deferCount=(t.deferCount??0)+1;
  applyDeadlineFields(t,data);
  if(data.placeTriggerOverride!==undefined)t.placeTriggerOverride=data.placeTriggerOverride||null;
  if(data.customRule?.trim()) {
    const parsedCustom=parseRecurrenceRule(data.customRule);
    if(!parsedCustom)throw Error('web_invalid_rule');
    data.recurrenceRule=serializeRecurrenceRule(parsedCustom);
  } else if(data.recurrenceRule) {
    const parsedSelected=parseRecurrenceRule(data.recurrenceRule);
    if(parsedSelected) {
      const mode=data.recurrenceMode==='completion'?'completion':'fixed';
      data.recurrenceRule=serializeRecurrenceRule(mode==='completion'?{...parsedSelected,byDays:[],byMonthDay:null,scheduleMode:'completion'}:{...parsedSelected,scheduleMode:'fixed'});
    }
  }
  if(t.recurrenceRule!==(data.recurrenceRule||null)) {t.recurrenceRule=data.recurrenceRule||null;t.recurrenceAnchor=t.recurrenceRule?t.dueDate:null;}
  if(data.projectStartMonth!==undefined) t.projectStartMonth=data.projectStartMonth||null;
  if(data.newCheck.trim()) t.description=appendChecklistRows(t.description??'',data.newCheck);
  const newParent=data.parentTaskId||null, parent=db.tasks.find(row=>row.id===newParent);
  const folder=(parent?.folderId??(parent?null:data.folderId||null));
  if(t.folderId!==folder || t.parentTaskId!==newParent) {
    for(const row of treeRows(db.tasks,t.id)) {row.folderId=folder;row.updatedAt=Date.now();}
    t.parentTaskId=newParent;
  }
  if(data.assigneeName!==undefined) {
    const nextAssignee=data.assigneeName.trim()||null;
    const changed=(t.assigneeName??null)!==nextAssignee;
    t.assigneeName=nextAssignee;
    if(!nextAssignee) t.assigneeId=null;
    else if(nextAssignee.toLowerCase()===(account.session()?.nickname??'').toLowerCase()) t.assigneeId=account.session()?.id??null;
    else if(changed) t.assigneeId=null;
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
  const {title:nlpTitle, recurrenceRule, isEvent} = parseQuickCaptureTokens(data.title);
  let title=nlpTitle||data.title.trim(),due=data.due||'',time='',priority=Number(data.priority)||4;
  const tags=[];
  function token(regex,fn) {title=title.replace(regex,(all,prefix,word)=>{fn(word);return prefix;});}
  token(/(^|\s)!([1-4])(?=\s|$)/g,v=>priority=+v);
  token(/(^|\s)#([^\s#]+)/g,v=>tags.push(v));
  let folder=data.folderId||null;
  token(/(^|\s)\/([^\s/]+(?:\/[^\s/]+)*)(?=\s|$)/g,path=>{for(const name of path.split('/')) folder=ensureNamed(db,'folders',name,folder).id;});
  token(/(^|\s)(today|tomorrow|今天|明天|今日|明日|오늘|내일)(?=\s|$)/gi,v=>{if(!due) due=dateKey(localDay(/tomorrow|明天|明日|내일/i.test(v)?1:0));});
  token(/(^|\s)([01]?\d:[0-5]\d|2[0-3]:[0-5]\d)(?=\s|$)/g,v=>{time=v.padStart(5,'0');due=due||dateKey();});
  title=title.trim()||nlpTitle||data.title.trim();
  if(isEvent && !parentId) {
    const startDay = due || data.plannedDate || dateKey();
    const isAllDay = !time;
    let startMillis, endMillis;
    if(isAllDay) {
      const [sy,sm,sd]=startDay.split('-').map(Number);
      startMillis=+new Date(sy,sm-1,sd,0,0,0,0);
      endMillis=startMillis+86400000;
    } else {
      startMillis=+new Date(startDay+'T'+time);
      endMillis=startMillis+3600000;
    }
    const ev=newCalendarEvent(title,{startMillis,endMillis,isAllDay,recurrenceRule,reminderMinutesBefore:isAllDay?null:15});
    db.calendarEvents.push(ev);
    return ev;
  }
  const parent=db.tasks.find(r=>r.id===parentId);
  const t=newTask(title,{folderId:parent?parent.folderId:folder,parentTaskId:parentId||null,priority,plannedDate:data.plannedDate||null,recurrenceRule});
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
  if(leaf) {u.executionFocus=leaf.id;u.temporary=leaf.id;u.skipped=u.skipped.filter(v=>v!==leaf.id);}
  navigate('now');
}
function timerSeconds(t) {return Math.max(0,Math.floor(((t.elapsed??0)+(t.start?Date.now()-t.start:0))/1000));}
const limit=mode=>mode==='POMODORO'?1500:mode==='TWO_MIN_STARTER'?120:Infinity;
function tickTimer() {
  const timer=state?.timer;
  if(!timer) return;
  const secs=timerSeconds(timer),target=limit(timer.mode),out=target===Infinity?secs:Math.max(0,target-secs);
  updateExecutionClock(root,secs,target);
  updateOverlayClock(modal,secs,target);
  for(const el of document.querySelectorAll('[data-timer]')) el.textContent=String(Math.floor(out/60)).padStart(2,'0')+':'+String(out%60).padStart(2,'0');
}
function focus(id) {dialog('focus',tr('web_focus'),focusDialog(state,id,u.focusMode),id);}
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
function preview(data) {incoming=protectSharedRestore(validateBackup(data),state.backup,state.cloud);dialog('import',tr('restore_preview_title'),backupPreview(state.backup,incoming));}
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
function refreshTriage() {dialog('triage',tr('triage_title'),triageDialog(state.backup,triage,state.prefs.triageFolders));}
let cloudStatus='',cloudTimer,cloudWork,cloudSyncedAt=null,cloudRealtimeLive=false,realtimeTimer;
const realtimeWatcher=createRealtimeWatcher({
  url:cloudConfig.url,
  key:cloudConfig.key,
  getToken:()=>account.accessToken(),
  onStatus:live=>{cloudRealtimeLive=live;refreshAccountStatus();},
  onSignal:()=>{
    clearTimeout(realtimeTimer);
    realtimeTimer=setTimeout(()=>autoSync(),250);
  }
});
let cloudInvitations=[];
function refreshInvitations(invitations) {
  if(JSON.stringify(cloudInvitations)===JSON.stringify(invitations))return;
  cloudInvitations=invitations;
  const bar=root.querySelector('[data-inbox-bar]');
  if(bar){bar.hidden=!invitations.length;bar.innerHTML=inboxButton(invitations);}
  const settings=modal.querySelector('[data-account-inbox]');
  if(settings)settings.innerHTML=inboxButton(invitations);
  if(modalKey==='cloudInbox') {
    const list=modal.querySelector('[data-inbox-list]');
    if(invitations.length)list.innerHTML=inboxList(invitations);
    else closeModal();
  }
}
function scheduleSync() {
  if(!account.session())return;
  clearTimeout(cloudTimer);
  cloudTimer=setTimeout(autoSync,1600);
}
async function synchronize(reset=false) {
  const exchange=async()=>{
    const identity=account.session()?.id;
    if(!identity)return;
    const local=await read();
    const known=reset?{}:{...local.cloud?.versions};
    known._sharing??='';
    const response=await account.rpc('sync',{changes:reset?[]:changesSince(local.backup,local.cloud),known});
    if(identity!==account.session()?.id)return;
    refreshInvitations(response.invitations??[]);
    if(response.rows) {
      const remote=materialize(response.rows);
      const visibleIds=new Set(remote.tasks.map(task=>task.id));
      const vanished=new Set((local.cloud?.rows??[]).filter(row=>row.kind==='tasks' && row.project && !visibleIds.has(row.id)).map(row=>row.id));
      const staleEditor=vanished.has(u.selected) || vanished.has(modalId);
      const next=await save(local.revision,s=>{
        if(vanished.has(s.timer?.taskId))s.timer=null;
        s.backup=remote;s.cloud={rows:response.rows,versions:response.versions,local:structuredClone(remote),
          sharedTaskIds:response.sharedTaskIds??[],readOnlyTaskIds:response.readOnlyTaskIds??[]};
        applySyncedPreferencesFromBackup(s);
      },{checkpoint:reset});
      state=next;broadcast?.postMessage(next.revision);
      if(vanished.has(modalId) || (staleEditor && modal.open))closeModal();
      if(vanished.has(u.selected))u.selected=null;
      if(staleEditor || !document.querySelector('form[data-dirty]'))render();
    } else if(response.sharedTaskIds && local.cloud) {
      const next=await save(local.revision,s=>{
        s.cloud.versions=response.versions;
        s.cloud.sharedTaskIds=response.sharedTaskIds;
        s.cloud.readOnlyTaskIds=response.readOnlyTaskIds??s.cloud.readOnlyTaskIds??[];
      },{checkpoint:false});
      state=next;broadcast?.postMessage(next.revision);
      if(!document.querySelector('form[data-dirty]'))render();
    }
    cloudStatus='cloud_synced';
    cloudSyncedAt=Date.now();
    refreshAccountStatus();
  };
  const run=async()=>{
    // A local edit can finish during the HTTP request. Re-read its revision and
    // replay the delta against the last saved baseline before touching the UI.
    for(let attempt=0;attempt<3;attempt++) {
      try{return await exchange();}
      catch(error){if(error.message!=='web_conflict')throw error;}
    }
    throw Error('cloud_retry');
  };
  const pending=(cloudWork??Promise.resolve()).catch(()=>{}).then(run).catch(err=>{
    if(err.message==='backup_invalid')err=Error('cloud_web_format_error');
    cloudStatus=err.message?.startsWith('cloud_')?err.message:'cloud_service_error';
    refreshAccountStatus();
    throw err;
  });
  cloudWork=pending;
  try{await pending;}finally{if(cloudWork===pending)cloudWork=null;}
}
function formatSyncClock(ts) {
  if(!ts) return '';
  const d=new Date(ts);
  return `${String(d.getHours()).padStart(2,'0')}:${String(d.getMinutes()).padStart(2,'0')}`;
}
function refreshAccountStatus() {
  const status=modal.querySelector('[data-cloud-status]');
  if(!status)return;
  status.textContent=cloudStatus==='cloud_synced'&&cloudSyncedAt ? tr(cloudRealtimeLive?'cloud_synced_realtime':'cloud_synced_at',formatSyncClock(cloudSyncedAt)) : (cloudStatus?tr(cloudStatus):'');
  if(cloudStatus && cloudStatus!=='cloud_synced' && cloudStatus!=='cloud_nickname_updated')status.dataset.error='true';
  else delete status.dataset.error;
  const resolution=modal.querySelector('[data-cloud-resolution]');
  if(resolution)resolution.hidden=!['cloud_conflict','cloud_scope_error'].includes(cloudStatus);
  const update=modal.querySelector('[data-cloud-update]');
  if(update)update.hidden=cloudStatus!=='cloud_web_format_error';
}
let probingAccess=false;
async function autoSync() {
  if(document.hidden || cloudWork || probingAccess || !account.session())return;
  const dirty=document.querySelector('form[data-dirty]');
  if(!dirty){await synchronize().catch(()=>{});return;}
  // A shared task can be revoked while its editor is open. Check visibility
  // without replacing an authorized editor's unsaved draft.
  const id=dirty.dataset.id;
  if(!state.cloud?.rows.some(row=>row.kind==='tasks' && row.id===id && row.project))return;
  probingAccess=true;
  try {
    const snapshot=await account.rpc('sync',{changes:[],known:state.cloud.versions});
    if(snapshot.rows && !snapshot.rows.some(row=>row.kind==='tasks' && row.id===id))await synchronize();
  } catch { /* Retry on the next foreground sync. */ }
  finally {probingAccess=false;}
}
let sharingAccess,sharingOrigin,sharingHeading;
async function showSharing(taskId,mutation,feedback='') {
  const task=bracketState(taskId);
  if(!task || task.isDeleted)return;
  sharingAccess=null;
  const heading=tr(sharingOrigin===taskId?sharingHeading:'cloud_manage');
  if(!account.session()){
    dialog('manageSharing',heading,'<p class="pref-hint">'+esc(tr('cloud_offline_share_hint'))+'</p>'+btn('cloudSignIn',tr('cloud_login'),{cls:'tinted'}),taskId);
    return;
  }
  dialog('manageSharing',heading,'<p aria-busy="true">'+esc(task.title)+'</p>',taskId);
  const screen=epoch;
  try {
    if(!mutation && !state.cloud?.rows?.some(r=>r.kind==='tasks'&&r.id===taskId))await synchronize();
    if(epoch!==screen)return;
    const access=mutation?await account.rpc('remove_task_access',mutation):await account.rpc('task_sharing',{task_id:taskId});
    if(mutation && !mutation.pending)scheduleSync();
    if(epoch!==screen)return;
    sharingAccess=access;
    const back=sharingOrigin && sharingOrigin!==taskId?btn('sourceAccess',tr('cd_back_to_list'),{id:sharingOrigin}):'';
    dialog('manageSharing',heading,back+sharingView(task,access),taskId);
    if(feedback)message(feedback);
  } catch(error) {
    if(epoch!==screen)return;
    const msg=error?.message?.startsWith('cloud_') && error.message!=='cloud_service_error'
      ? error.message : 'cloud_load_sharing_error';
    dialog('manageSharing',heading,'<p>'+esc(tr(msg))+'</p>'+
      btn('refreshAccess',tr('cloud_refresh_access'),{id:taskId}),taskId);
    if(feedback)message(feedback);
  }
}
function showSettings(page='') {
  if(page==='account'){dialog('settings',tr('cloud_title'),'<div class="pref-body" data-settings-page="account">'+accountView(cloudStatus,cloudInvitations,cloudSyncedAt,cloudRealtimeLive,{vapidPublicKey:cloudConfig.vapidPublicKey||'',pushSupported:pushSupported(),pushEnabled,icsFeedUrl})+'</div>',page);return;}
  dialog('settings',settingsTitle(page),settingsView(state,cfg,page),page);}
const themeIds=['monolith','runway','atlas'];
function themePicker() {
  const rows=themeIds.map(id=>`<button type="button" class="theme-choice" data-action="settheme" data-id="${id}" aria-pressed="${state.prefs.execution===id}">
    <i class="sample-${id}" aria-hidden="true"></i><span><b>${esc(tr('execute_theme_'+id+'_title'))}</b><small>${esc(tr('execute_theme_'+id+'_desc'))}</small></span>${state.prefs.execution===id?icon('check'):''}</button>`);
  dialog('themes',tr('execute_theme_picker_title'),rows.join('')+btn('mapsettings',tr('atlas_map_settings'),{art:'pin'}));
}
function menu(actions) {
  return `<div class="action-menu">${actions.map(([action,label,id='',art='',args=[]])=>btn(action,tr(label,...args),{id,art})).join('')}</div>`;
}
async function setPreference(key,value) {
  const allowed={theme:['dark','light','system'],accent:['slate','mono','sage','clay'],language:['system','en','zh','ja','ko'],execution:themeIds,
    weekStart:['sunday','monday','saturday'],
    antiMisclick:['hold','swipe','both'],swipeLeft:['complete','delete','none'],swipeRight:['complete','delete','none'],haptics:['off','light','medium','strong']};
  if(key==='capacity'){
    const minutes=Number(value);if(Number.isInteger(minutes)&&minutes>=60&&minutes<=720)await change(s=>{s.prefs.capacity=minutes;mirrorSyncedPreferences(s,['prefs']);});return;
  }
  if(!allowed[key]?.includes(value))return;
  await change(s=>{s.prefs[key]=value;if(key==='weekStart')mirrorSyncedPreferences(s,['prefs']);});
  if(key==='haptics' && value!=='off')haptic(value);
}
let preferenceWrites=Promise.resolve(),preferenceChoice=0;
async function applySettingsPreference(key,value) {
  const screen=epoch,page=modalId,choice=++preferenceChoice;
  const saved=preferenceWrites.then(()=>setPreference(key,value));
  preferenceWrites=saved.catch(()=>{});
  await saved;
  if(choice===preferenceChoice && screen===epoch && modalKey==='settings' && modal.open)showSettings(page);
}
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
function dictate(target) {
  const Speech=window.SpeechRecognition??window.webkitSpeechRecognition;
  if(!Speech||!target){message(tr('quick_input_voice_unavailable'));return;}
  const generation=epoch,recognizer=new Speech();recognizer.lang=document.documentElement.lang;
  recognizer.onresult=e=>{if(generation===epoch&&target.isConnected){target.value=e.results[0][0].transcript;target.dispatchEvent(new Event('input',{bubbles:true}));target.focus();}};
  recognizer.onerror=()=>{if(generation===epoch)message(tr('quick_input_voice_unavailable'));};recognizer.start();
}
function openAI(id='') {
  if(!cfg.ai){showSettings('ai');return;}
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
let placeSuggestTimer=null,placeSuggestAbort=null;
function syncEventDirectionsLink(form) {
  const link=form?.querySelector('[data-event-directions]');
  if(!link) return;
  const loc=(form.elements.location?.value??'').trim();
  const lat=form.elements.locationLatitude?.value, lng=form.elements.locationLongitude?.value;
  const hasCoords=lat!=='' && lng!=='' && Number.isFinite(Number(lat)) && Number.isFinite(Number(lng));
  const query=hasCoords ? `${Number(lat)},${Number(lng)}` : loc;
  link.hidden=!loc && !hasCoords;
  link.href=query ? `https://maps.google.com/?q=${encodeURIComponent(query)}` : '#';
}
function renderPlaceSuggestions(box, items, showEmpty) {
  if(!box) return;
  if(!items.length) {
    if(showEmpty) { box.innerHTML=`<p class="place-suggest-empty">${esc(tr('place_search_empty'))}</p>`; box.hidden=false; }
    else { box.replaceChildren(); box.hidden=true; }
    return;
  }
  box.innerHTML=items.map(item=>`<button type="button" class="place-suggest-item" data-action="pickplace" data-label="${esc(item.label)}" data-address="${esc(item.address)}" data-lat="${item.latitude}" data-lng="${item.longitude}"><strong>${esc(item.label)}</strong>${item.address && item.address!==item.label ? `<small>${esc(item.address)}</small>` : ''}</button>`).join('');
  box.hidden=false;
}
function schedulePlaceSuggest(f, query, explicit=false) {
  clearTimeout(placeSuggestTimer);
  placeSuggestAbort?.abort();
  const box=f?.querySelector('[data-place-suggest]');
  const q=(query??'').trim();
  if(!box || q.length < (explicit ? 1 : 2)) { renderPlaceSuggestions(box, [], false); return; }
  const run=async()=>{
    const ac=new AbortController();
    placeSuggestAbort=ac;
    try {
      const items=await searchWebPlaces(q, {locale:lang, limit:6, signal:ac.signal});
      if(ac.signal.aborted || !document.body.contains(box)) return;
      renderPlaceSuggestions(box, items, explicit);
    } catch {}
  };
  if(explicit) run();
  else placeSuggestTimer=setTimeout(run, 320);
}
let checkOrigin;
function startChecklistAction(id, el) {
  const row=el.closest('.checkrow')?.dataset;
  checkOrigin={id,scroll:el.closest('.detailbody')?.scrollTop??0,wasModal:modalKey==='task',
    row:row?{index:Number(row.line),label:row.label,done:row.done==='true'}:null};
}
function returnToChecklist(id=checkOrigin.id) {
  const {wasModal,scroll}=checkOrigin;
  checkOrigin=null;
  if(!wasModal)closeModal();
  openTask(id);
  const body=(modal.open?modal:root).querySelector('.detailbody');
  if(body)body.scrollTop=scroll;
}
function checklistEditor(mode) {
  const {id,row}=checkOrigin, task=state.backup.tasks.find(t=>t.id===id);
  const isQuantity=mode==='quantity', reuse=mode==='reuse', batch=mode==='batch';
  const key=batch?'checklist_batch_add':reuse?'checklist_reuse':isQuantity?'checklist_quantity':'detail_edit_checklist_item';
  const initial=batch?'':reuse?task.title+tr('task_copy_suffix'):isQuantity?checklistLabel(row.label).quantity??'':row.label;
  const attrs=isQuantity?'autofocus placeholder="'+esc(tr('checklist_quantity_hint'))+'"':'autofocus required';
  const control=batch?textArea('value',initial,'rows="6" autofocus required placeholder="'+esc(tr('checklist_batch_hint'))+'"')
    :input('value',initial,'text',attrs);
  dialog('checklistEdit',tr(key),form('checklistEdit',
    formLabel(tr(reuse?'web_title':key),control)+submit('action_save'),id),id);
  modal.querySelector('form').dataset.mode=mode;
}
async function copyUnchecked(id) {
  const text=uncheckedText(checklist(state.backup.tasks.find(t=>t.id===id).description));
  if(!text)return;
  try {
    await navigator.clipboard.writeText(text);
  } catch {
    const field=document.createElement('textarea');
    field.value=text;
    modal.querySelector('.dialogbody').append(field);
    field.focus();field.select();
    if(!document.execCommand('copy')){
      field.readOnly=true;
      field.setAttribute('aria-label',tr('checklist_copy_open'));
      return;
    }
  }
  returnToChecklist();message(tr('checklist_copied'));
}
async function action(key,id,el) {
  const db=state.backup;
  switch(key) {
    case 'applyupdate':
    case 'forceUpdate': {
      if(applyingUpdate)break;
      applyingUpdate=true;
      el.disabled=true;
      message(tr('web_update_checking'));
      try {
        const waiting=key==='applyupdate' && registration?.waiting;
        if(waiting)await activateUpdate(waiting);
        else if(!await checkForUpdate()){message(tr('web_update_current'));break;}
        location.reload();
      } catch {message(tr('web_update_failed'));}
      finally {el.disabled=false;applyingUpdate=false;}
      break;
    }
    case 'nav': {
      if(el?.closest('.modebar') && id==='all' && u.page==='now' && u.lastVault)navigate(u.lastVault.page,u.lastVault.scope);
      else if(!el?.closest('.modebar') || (id==='now')!==(u.page==='now'))navigate(id);
      break;}
    case 'scope': {const [page,scope]=splitGroup(id);navigate(page,scope);break;}
    case 'drawer':
      if(matchMedia('(min-width:600px) and (max-width:839px)').matches&&!u.selected)u.treeHidden=!u.treeHidden;
      else u.drawer=!u.drawer;
      render();break;
    case 'shareTask':
    case 'manageSharing':
      sharingOrigin=id;
      sharingHeading=key==='shareTask'?'cloud_share_task':'cloud_manage';
      await showSharing(id);
      break;
    case 'refreshAccess':
    case 'sourceAccess':await showSharing(id);break;
    case 'changeAccess': {
      const taskId=modalId;
      const entry=sharingAccess?.entries.find(row=>row.source===taskId && row.handle===id);
      if(!sharingAccess?.canManage || !entry)break;
      const label=entry.pending?'cloud_retract':'cloud_remove';
      const prompt=tr(entry.pending?'cloud_retract_prompt':'cloud_remove_prompt',entry.name,bracketState(taskId).title);
      confirmChange(tr(label),prompt,()=>showSharing(taskId,{task_id:taskId,handle:entry.handle,pending:entry.pending}),label);
      cancelConfirmation=()=>showSharing(taskId);
      break;
    }
    case 'changerole': {
      const taskId=modalId;
      const [handle,nextRole]=id.split(':');
      if(!sharingAccess?.canManage || !handle || !['editor','viewer'].includes(nextRole)) break;
      const screen=epoch;
      el.disabled=true;
      try {
        const access=await account.rpc('update_member_role',{task_id:taskId,handle,role:nextRole});
        if(epoch!==screen) return;
        sharingAccess=access;
        scheduleSync();
        const task=bracketState(taskId);
        const back=sharingOrigin && sharingOrigin!==taskId?btn('sourceAccess',tr('cd_back_to_list'),{id:sharingOrigin}):'';
        dialog('manageSharing',tr(sharingHeading||'cloud_manage'),back+sharingView(task,access),taskId);
      } catch(error) {
        if(epoch===screen) errorMessage(error);
      }
      break;
    }
    case 'markactivityread':await change(s=>{s.prefs.lastActivitySeenAt=Date.now();});break;
    case 'assignme': {
      if(isReadOnlyTask(id)){message(tr('task_read_only_badge'));break;}
      const who=account.session()?.nickname||'ZERO', uid=account.session()?.id??null;
      await updateTask(id,(t,sDb)=>{
        t.assigneeId=uid;t.assigneeName=who;
      });
      if(state.cloud?.sharedTaskIds?.includes(id) || who!=='ZERO') {
        await change(s=>{appendActivityLog(s,id,tr('activity_assigned',who));});
      }
      if(modal.open && modalKey==='task') openTask(id);
      break;
    }
    case 'clearassignee': {
      if(isReadOnlyTask(id)){message(tr('task_read_only_badge'));break;}
      await updateTask(id,t=>{t.assigneeId=null;t.assigneeName=null;});
      if(modal.open && modalKey==='task') openTask(id);
      break;
    }
    case 'addcomment': {
      const panel=el.closest('.comments-panel');
      const inputEl=panel?.querySelector('[name=commentBody]');
      const body=(inputEl?.value??'').trim();
      if(!body) break;
      const scroll=(modal.open?modal:root).querySelector('.detailbody')?.scrollTop??0;
      const authorName=account.session()?.nickname||'ZERO';
      const now=Date.now();
      await change(s=>{
        s.backup.taskComments??=[];
        s.backup.taskComments.push({id:crypto.randomUUID(),taskId:id,authorName,body,kind:'COMMENT',createdAt:now,updatedAt:now,isDeleted:false});
        s.prefs.lastActivitySeenAt=now;
      },{paint:false});
      openTask(id);
      const bodyEl=(modal.open?modal:root).querySelector('.detailbody');
      if(bodyEl) bodyEl.scrollTop=scroll;
      break;
    }
    case 'delcomment': {
      const tid=id, cid=el.dataset.commentId;
      const scroll=(modal.open?modal:root).querySelector('.detailbody')?.scrollTop??0;
      await change(s=>{
        const row=(s.backup.taskComments??[]).find(c=>c.taskId===tid && c.id===cid);
        if(row){row.isDeleted=true;row.updatedAt=Date.now();}
      },{paint:false});
      openTask(tid);
      const bodyEl=(modal.open?modal:root).querySelector('.detailbody');
      if(bodyEl) bodyEl.scrollTop=scroll;
      break;
    }
    case 'addSharePerson': {
      if(!sharingAccess?.canManage || modalId!==id)break;
      const compose=modal.querySelector('[data-invite-compose]');
      compose.hidden=false;
      modal.querySelector('[data-action=addSharePerson]').hidden=true;
      modal.querySelector('.modalstatus').textContent='';
      compose.querySelector('[name=recipient]').focus();
      break;
    }
    case 'cloudInbox':
      if(cloudInvitations.length)dialog('cloudInbox',tr('cloud_inbox'),'<div data-inbox-list>'+inboxList(cloudInvitations)+'</div>');
      break;
    case 'cloudAccept': {
      const screen=epoch;
      el.disabled=true;
      try {
        await account.rpc('join',{invitation:id});
        if(sessionStorage.getItem('zero-pending-invite')===id)sessionStorage.removeItem('zero-pending-invite');
        if(screen===epoch && cloudInvitations.length===1)navigate('all');
        await synchronize();
        message(tr('cloud_joined'));
      } finally {el.disabled=false;}
      break;
    }
    case 'cloudSync':await synchronize();break;
    case 'cloudResolve': {
      const activeTasks=db.tasks.filter(t=>!t.isDeleted).length;
      const activeFolders=db.folders.filter(f=>!f.isDeleted).length;
      cancelConfirmation=()=>showSettings('account');
      pendingConfirm=async()=>{await synchronize(true);showSettings('account');};
      dialog('confirm',tr('cloud_resolve'),
        `<p>${esc(tr('cloud_resolve_hint'))}</p>`+
        `<p class="pref-hint">${esc(tr('cloud_conflict_local_summary',activeTasks,activeFolders))}</p>`+
        `<div class="wrap">${btn('export',tr('cloud_export_before_resolve'))}${btn('confirm',tr('action_apply'),{cls:'primary'})}${btn('close',tr('action_cancel'))}</div>`);
      break;
    }
    case 'cloudCopyLocal':confirmChange(tr('cloud_copy_guest'),tr('cloud_copy_hint'),async()=>{
      const guest=(await readGuest()).backup;
      await change(s=>{
        const additions=changesSince(guest,null);
        const existing=new Set(changesSince(s.backup,null).map(r=>JSON.stringify([r.kind,r.id])));
        for(const r of additions)if(!existing.has(JSON.stringify([r.kind,r.id])))s.backup[r.kind].push(r.after);
      });await synchronize();showSettings('account');
    });break;
    case 'cloudLogout':undoStack=[];realtimeWatcher.stop();try{await account.logout();}finally{location.reload();}break;
    case 'cloudSignIn':account.setOfflineMode(false);location.reload();break;
    case 'cloudEditNickname': {
      const current=account.session()?.nickname??'';
      dialog('editNickname',tr('cloud_edit_nickname'),
        '<form class="pref-form" data-form="cloudNickname"><p class="pref-hint">'+esc(tr('cloud_name_hint'))+'</p>'+
        formLabel(tr('cloud_nickname'),input('nickname',current,'text','required maxlength="32" autocomplete="nickname"'))+
        '<div class="wrap"><button type="submit" class="primary">'+esc(tr('action_apply'))+'</button>'+btn('close',tr('action_cancel'))+'</div></form>');
      cancelConfirmation=()=>showSettings('account');
      modal.querySelector('[name=nickname]')?.focus();
      break;
    }
    case 'cloudDeleteAccount':
      confirmChange(tr('cloud_delete_account'),tr('cloud_delete_account_hint',account.session()?.email??''),async()=>{
        undoStack=[];
        realtimeWatcher.stop();
        await account.deleteAccount();
        location.reload();
      },'cloud_delete_account');
      cancelConfirmation=()=>showSettings('account');
      break;
    case 'leaveSharing':
      confirmChange(tr('cloud_leave_sharing'),tr('cloud_leave_prompt',bracketState(id)?.title??''),async()=>{
        await account.leaveTaskAccess(id);
        await synchronize();
        closeModal();
        message(tr('cloud_left_sharing'));
      },'cloud_leave_sharing');
      cancelConfirmation=()=>showSharing(id);
      break;
    case 'settings':showSettings();break;
    case 'settingsPage':showSettings(id);break;
    case 'preference':await applySettingsPreference(...splitGroup(id));break;
    case 'toggletheme':await setPreference('theme',document.documentElement.dataset.theme==='dark'?'light':'dark');break;
    case 'cycleaccent':{const keys=['slate','mono','sage','clay'];await setPreference('accent',keys[(keys.indexOf(state.prefs.accent)+1)%keys.length]);break;}
    case 'themes':themePicker();break;
    case 'settheme':await setPreference('execution',id);closeModal();break;
    case 'close':dismissDialog();break;
    case 'closeDetail':if(modal.open) closeModal();else {u.selected=null;render();}break;
    case 'capturetools':{
      u.quickTray=!u.quickTray;
      render();
      break;}
    case 'captureai':{
      u.quickTray=false;
      openAI();if(modalKey!=='ai')break;
      const text=modal.querySelector('textarea[name=text]');text.value=u.quickText??'';
      if(id==='camera'||id==='gallery'){const file=modal.querySelector('input[name=image]');if(id==='camera')file.setAttribute('capture','environment');file.click();}
      else if(id==='voice')dictate(text);
      else if(id==='analyze'&&text.value.trim())modal.querySelector('form')?.requestSubmit();
      else text.focus();break;}
    case 'continuous':await change(s=>{s.prefs.continuous=!s.prefs.continuous;});if(modalKey==='capturetools')closeModal();root.querySelector('form[data-form=quick] [name=title]')?.focus();break;
    case 'capture':case 'child':{
      const fromQuick=key==='capture' && (u.quickTray||modalKey==='capturetools'||!!el?.closest('[data-form=quick]'));
      u.quickTray=false;
      dialog('capture',tr('web_capture'),captureDialog(db,u,key==='child'?id:'',fromQuick?u.quickText:''));
      modal.querySelector('[name=plannedDate]').value=(fromQuick?u.quickPlan:null)??defaultQuickPlan(u);
      modal.dataset.quick=String(fromQuick);break;}
    case 'quicktoken':{
      const input=el.closest('form').elements.title;
      input.value=editQuickToken(input.value,id);
      input.dispatchEvent(new Event('input',{bubbles:true}));
      input.focus();
      input.setSelectionRange(input.value.length,input.value.length);
      break;
    }
    case 'quickplan':u.quickPlan=(u.quickPlan??defaultQuickPlan(u))===id?'':id;render();root.querySelector('form[data-form=quick] [name=title]')?.focus();break;
    case 'expandgroup':{const [type,gid]=splitGroup(id);await change(s=>{const group=s.backup[type==='folder'?'folders':'tags'].find(r=>r.id===gid);group.isExpanded=group.isExpanded===false;group.updatedAt=Date.now();});break;}
    case 'task':if(['review','rowoptions'].includes(modalKey))closeModal();openTask(id);break;
    case 'checkmenu': {
      startChecklistAction(id,el);
      const items=checklist(db.tasks.find(t=>t.id===id).description);
      const choices=[['checkbatch','checklist_batch_add',id]];
      if(items.some(c=>!c.done))choices.push(['checkcopy','checklist_copy_open',id]);
      if(items.length)choices.push(['checkhide',u.hideChecked===id?'checklist_show_all':'checklist_hide_done',id],['checkreuse','checklist_reuse',id]);
      dialog('checklistMenu',tr('checklist_actions'),menu(choices),id);
      break;}
    case 'checkrowmenu': {
      startChecklistAction(id,el);
      const items=checklist(db.tasks.find(t=>t.id===id).description),row=checkOrigin.row;
      const pos=items.findIndex(c=>c.index===row.index && c.label===row.label && c.done===row.done);
      if(pos<0)throw Error('web_conflict');
      const choices=[['checkquantity','checklist_quantity',id]];
      if(u.hideChecked!==id && pos>0)choices.push(['checkup','web_move_up',id]);
      if(u.hideChecked!==id && pos<items.length-1)choices.push(['checkdown','web_move_down',id]);
      choices.push(['checkrename','detail_edit_checklist_item',id],['checkremove','detail_remove_checklist_item',id]);
      dialog('checklistRow',tr('detail_checklist_item_actions'),menu(choices),id);
      break;}
    case 'checkbatch':checklistEditor('batch');break;
    case 'checkcopy':await copyUnchecked(id);break;
    case 'checkhide':u.hideChecked=u.hideChecked===id?null:id;returnToChecklist();break;
    case 'checkreuse':checklistEditor('reuse');break;
    case 'addreminder': {
      const formEl=el.closest('form');
      const task=bracketState(id);
      if(!task || task.dueDate==null || task.reminderDisabled) break;
      const allKnown=[task.reminderAt, ...(task.extraReminders??[])].filter(v=>v!=null);
      if(allKnown.length>=5){message(tr('reminder_multi_limit',5));break;}
      const chosen=formEl?.elements.reminder?.value;
      const candidateLeads=(chosen && chosen!=='keep' && chosen!=='off')
        ? [Number(chosen), 15, 60, 1440, 10080, 20160, 5, 0]
        : [15, 60, 1440, 10080, 20160, 5, 0];
      let nextTs=null;
      for(const mins of candidateLeads){
        const ts=taskReminderTrigger(task.dueDate,task.isAllDay,mins,state.prefs.allDayReminderMinutes);
        if(ts!=null && !allKnown.includes(ts)){nextTs=ts;break;}
      }
      if(nextTs==null) break;
      await updateTask(id,t=>{
        if(t.reminderAt==null) t.reminderAt=nextTs;
        else t.extraReminders=Array.from(new Set([...(t.extraReminders??[]),nextTs])).filter(ts=>ts!==t.reminderAt).sort((a,b)=>a-b).slice(0,4);
      });
      if(modal.open && modalKey==='task') openTask(id);
      break;}
    case 'removeextrareminder': {
      const tid=id, targetTs=Number(el.dataset.reminder);
      await updateTask(tid,t=>{
        t.extraReminders=(t.extraReminders??[]).filter(ts=>ts!==targetTs);
      });
      if(modal.open && modalKey==='task') openTask(tid);
      break;}
    case 'checkquantity':
      if(el.closest('.checkrow'))startChecklistAction(id,el);
      checklistEditor('quantity');break;
    case 'checkrename':checklistEditor('rename');break;
    case 'checkup':
    case 'checkdown':
    case 'checkremove':
      await updateTask(id,t=>{t.description=editChecklistRow(t.description,checkOrigin.row,key.slice(5));},{paint:false});
      returnToChecklist();break;
    case 'addcheck':{
      const scroll=el.closest('.detailbody').scrollTop;
      openTask(id);
      const editor=(modal.open?modal:root).querySelector('form[data-form=detail]');
      editor.querySelector('.detailbody').scrollTop=scroll;
      editor.elements.newCheck.focus({preventScroll:true});
      break;}
    case 'folderpick':{const field=el.closest('form')?.elements.folderId;if(field)field.focus();break;}
    case 'monoactions':dialog('monoactions',tr('cd_task_actions'),executionTaskActions(bracketState(id)),id);break;
    case 'execselect':u.executionFocus=id;render();break;
    case 'execstarter':{
      const start=async()=>{await change(s=>{finishFocus(s);startFocus(s,id,'TWO_MIN_STARTER');});closeModal();if(u.page!=='now')focus(id);};
      if(state.timer?.taskId===id)focus(id);
      else if(state.timer)confirmChange(tr('web_focus'),tr('focus_switch_prompt'),start,'focus_switch');
      else await start();break;}
    case 'review':dialog('review',tr('weekly_review_title'),weeklyView(db,u));break;
    case 'quadrant':{if(el.closest('.listpane').clientWidth>=520)break;const n=Number(id);u.collapsedQuadrants??=new Set();if(!u.collapsedQuadrants.delete(n))u.collapsedQuadrants.add(n);render();break;}
    case 'prioritycapture':{dialog('capture',tr('web_capture'),captureDialog(db,u));
      const input=document.createElement('input');input.type='hidden';input.name='priority';input.value=id;modal.querySelector('form').append(input);modal.dataset.quick='false';break;}
    case 'listmenu':{
      const toggle=isTaskList(u.page)?`<button type="button" class="completed-switch" data-action="togglehidecompleted" role="switch" aria-checked="${state.prefs.hideCompletedTasks!==false}" aria-describedby="completed-scope" aria-label="${esc(tr('vault_hide_completed'))}">
        <span>${esc(tr('vault_hide_completed'))}<small id="completed-scope">${esc(tr('vault_hide_completed_scope'))}</small></span><i aria-hidden="true"></i></button>`:'';
      dialog('listmenu',tr('more_options'),toggle+menu([
      ['filters','list_filter','','sort'],['batch','list_select','','check'],['focus','cd_enter_focus','','clock'],
      ['review','weekly_review_title','','review'],['triage','triage_title','','triage'],['settings','cd_open_settings','','gear']]));break;}
    case 'togglehidecompleted':{
      el.disabled=true;
      try{
        const oldRevision=state.revision;
        state=await save(oldRevision,s=>{s.prefs.hideCompletedTasks=s.prefs.hideCompletedTasks===false;mirrorSyncedPreferences(s,['prefs']);});
        broadcast?.postMessage(state.revision);
        u.revealedProject=null;
        closeModal();render();
      } finally {el.disabled=false;}
      break;}
    case 'rowoptions':{const t=bracketState(id);
      const hasChildren=db.tasks.some(r=>!r.isDeleted&&r.parentTaskId===id);
      const {title,rule}=installmentSettings(t,state.prefs);
      const next=title.preview(rule)?.next;
      dialog('rowoptions',t.title,menu([
      ...(t.isDeleted?[]:[['complete',t.isCompleted?'cd_reopen_task':'cd_complete_task',id,'check']]),
      ...(t.isDeleted || !title.tokens.length ? [] : [['installment',next?'installment_menu_preview':'installment_next',id,'plus',next?[next]:[]]]),
      ...(t.isDeleted?[]:[['savetemplate','template_save_action',id,'all'],['duplicate',hasChildren?'task_duplicate_project':'task_duplicate',id,'all']]),
      ['shareTask','cloud_share_task',id],['manageSharing','cloud_manage',id],['task','cd_open_task_detail',id,'all'],['donow','plan_start_now',id,'play'],['plantoday','plan_do_today',id,'today'],
      ['orderrow','web_move_up',id+':-1','up'],['orderrow','web_move_down',id+':1','down'],['delete','cd_delete_task',id,'trash']]));break;}
    case 'installment':{
      const task=bracketState(id), {title,rule,saved}=installmentSettings(task,state.prefs);
      dialog('installment',tr('installment_next'),installmentDialog(task,title,rule),id);
      const f=modal.querySelector('form');
      const update=()=>updateInstallmentDialog(f,title,task,state.backup.tasks,saved);
      f.addEventListener('input',update);
      f.installmentSource=task;
      update();break;}
    case 'duplicate':{
      const original=bracketState(id);
      let created=null;
      closeModal();
      await change(s=>{created=duplicateTaskSubtree(s.backup,id,tr('task_copy_suffix'));},{undoKey:'undo_task_duplicated',undoName:original?.title??''});
      if(created) openTask(created.id);
      break;}
    case 'addattachment':{
      el.closest('.detailform')?.querySelector(`[data-attachment-input="${CSS.escape(id)}"]`)?.click();
      break;}
    case 'removeattachment':{
      await change(s=>{s.backup.taskAttachments=s.backup.taskAttachments.filter(a=>a.taskId!==id);});
      if(modal.open)openTask(id);
      break;}
    case 'addfile': {
      el.closest('.detailform')?.querySelector(`[data-files-input="${CSS.escape(id)}"]`)?.click();
      break;}
    case 'removefile': {
      const tid=id, fid=el.dataset.fileId;
      await change(s=>{s.backup.taskFiles=(s.backup.taskFiles??[]).filter(f=>f.taskId!==tid || f.id!==fid);});
      if(modal.open && modalKey==='task')openTask(tid);
      break;}
    case 'orderrow':{const cut=id.lastIndexOf(':'),tid=id.slice(0,cut),step=Number(id.slice(cut+1));
      await change(s=>{const t=s.backup.tasks.find(t=>t.id===tid);
        const peers=s.backup.tasks.filter(r=>!r.isDeleted&&r.folderId===t.folderId&&r.parentTaskId===t.parentTaskId).sort((a,b)=>(a.sortOrder??0)-(b.sortOrder??0));
        const i=peers.indexOf(t),next=i+step;if(next<0||next>=peers.length)return;
        [peers[i],peers[next]]=[peers[next],peers[i]];peers.forEach((r,i)=>{r.sortOrder=i;r.updatedAt=Date.now();});});
      closeModal();break;}
    case 'search':{
      if(u.page==='now'||['calendar','review','matrix'].includes(u.page)){navigate('all');}
      u.searchOpen=!u.searchOpen || !el;if(!u.searchOpen)u.search='';u.drawer=false;render();root.querySelector('[name=search]')?.focus();break;}
    case 'togglesearchdone':{u.searchIncludeCompleted=u.searchIncludeCompleted===false;render();break;}
    case 'reviewtab':{u.reviewTab=id;render();break;}
    case 'copyicsfeed':
    case 'rotateicsfeed': {
      if(!account.session()){message(tr('cloud_login'));break;}
      el.disabled=true;
      try {
        const token=await account.rpc('calendar_feed',{rotate:key==='rotateicsfeed'});
        icsFeedUrl=`${location.origin}/api/calendar-feed?token=${encodeURIComponent(token)}`;
        try{await navigator.clipboard.writeText(icsFeedUrl);}catch{}
        showSettings('account');
        message(tr(key==='rotateicsfeed'?'ics_feed_rotated':'ics_feed_copied'));
      } catch(error) {
        errorMessage(error);
      } finally {
        el.disabled=false;
      }
      break;
    }
    case 'enablepush': {
      if(!account.session()){message(tr('cloud_login'));break;}
      el.disabled=true;
      try {
        await subscribeWebPush(cloudConfig.vapidPublicKey||'',account.rpc,account.session().id,()=>account.session()?.id);
        pushEnabled=true;
        await change(s=>{s.prefs.alerts=true;});
        showSettings('account');
        message(tr('push_notif_enabled'));
      } catch(error) {
        if(error.message==='push_unsupported') message(tr('push_notif_unsupported'));
        else if(error.message==='push_unconfigured') message(tr('push_notif_unconfigured'));
        else if(error.message==='web_alert_blocked') message(tr('web_alert_blocked'));
        else errorMessage(error);
      } finally {
        el.disabled=false;
      }
      break;
    }
    case 'disablepush': {
      el.disabled=true;
      try {
        await unsubscribeWebPush((name,args)=>account.rpc(name,args));
        pushEnabled=false;
        showSettings('account');
        message(tr('web_saved'));
      } catch(error) {
        errorMessage(error);
      } finally {
        el.disabled=false;
      }
      break;
    }
    case 'templates':{
      u.drawer=false;
      dialog('templates',tr('templates_title'),templatesDialog(db,dateKey(),u.page==='folder'?u.scope:''));
      break;}
    case 'savetemplate':{
      const task=bracketState(id);
      if(task && !task.isDeleted) dialog('saveTemplate',tr('template_save_action'),saveTemplateDialog(task),id);
      break;}
    case 'deltemplate':{
      await change(s=>{const tpl=(s.backup.taskTemplates??[]).find(r=>r.id===id);if(tpl){tpl.isDeleted=true;tpl.updatedAt=Date.now();}},{paint:false});
      dialog('templates',tr('templates_title'),templatesDialog(state.backup,dateKey(),u.page==='folder'?u.scope:''));
      break;}
    case 'filters':dialog('filters',tr('web_filters'),filterDialog(u,savedFilterViews(state.prefs)));break;
    case 'clearfilters':u.filters={};render();break;
    case 'applyfilterview':{
      const view=savedFilterViews(state.prefs).find(v=>v.id===id);
      if(!view)break;
      if(!isTaskList(u.page)) navigate('all');
      u.sort=view.sort??'manual';
      u.filters=structuredClone(view.filters??{});
      u.drawer=false;
      closeModal();render();break;}
    case 'loadfilterview':{
      const view=savedFilterViews(state.prefs).find(v=>v.id===id);
      if(!view)break;
      u.sort=view.sort??'manual';
      u.filters=structuredClone(view.filters??{});
      dialog('filters',tr('web_filters'),filterDialog(u,savedFilterViews(state.prefs)));
      const nameField=modal.querySelector('[name=viewName]');
      if(nameField)nameField.value=view.name??'';
      break;}
    case 'deletefilterview':{
      await change(s=>{
        const next=savedFilterViews(s.prefs).filter(v=>v.id!==id);
        s.prefs.savedFilters=next;
        s.prefs.filter=next[0]?{sort:next[0].sort,filters:next[0].filters}:null;
        mirrorSyncedPreferences(s,['filters']);
      },{paint:false});
      if(modalKey==='filters')dialog('filters',tr('web_filters'),filterDialog(u,savedFilterViews(state.prefs)));
      render();break;}
    case 'loadfilter':Object.assign(u,structuredClone(state.prefs.filter));closeModal();render();break;
    case 'day':
      if((u.calMode??'month')==='month' && !el?.classList.contains('cal-today')){
        if(u.calExpandedDay===id) u.calExpandedDay=null;
        else {u.day=id;u.calExpandedDay=id;}
      } else {
        u.day=id;
        if((u.calMode??'month')==='month') u.calExpandedDay=id;
      }
      renderCalendarDay();break;
    case 'togglecal':u.calExpandedDay=null;renderCalendarDay();break;
    case 'calmode':u.calMode=id;render();break;
    case 'calstep':{const d=new Date(u.day+'T12:00');if(u.calMode==='week'||u.calMode==='day')d.setDate(d.getDate()+Number(id)*(u.calMode==='day'?1:7));else{d.setDate(1);d.setMonth(d.getMonth()+Number(id));u.calExpandedDay=null;}u.day=dateKey(d);render();break;}
    case 'schedule':{
      const tasks=db.tasks.filter(t=>!t.isCompleted&&!t.isDeleted);
      dialog('schedule',tr('plan_task_title'),(tasks.length?form('schedule',formLabel(tr('web_title'),select('taskId',tasks.map(t=>[t.id,t.title])))+formLabel(tr('plan_start_time_label'),input('time',id,'time'))+submit('action_save')):'')+btn('capture',tr('web_add'),{art:'plus'}));break;}
    case 'slotaction':{
      const hour=id.split(':')[0];
      dialog('slotaction',tr('cal_slot_action_title',id),`<div class="action-menu">${btn('newevent',tr('cal_slot_new_event'),{id:u.day+':'+hour,art:'cal'})}${btn('schedule',tr('cal_slot_schedule_task'),{id,art:'clock'})}</div>`);break;}
    case 'newevent':{
      const parts=id.includes(':')?id.split(':'):[id||u.day,null];
      dialog('event',tr('cal_event_new'),eventDialog(null,parts[0]||u.day,parts[1]!=null?Number(parts[1]):null));break;}
    case 'editevent':{
      const ev=db.calendarEvents.find(r=>r.id===id && !r.isDeleted);if(!ev)break;
      dialog('event',tr('cal_event_edit'),eventDialog(ev,u.day));
      const f=modal.querySelector('form[data-form=event]');
      if(f && ev.isAllDay){for(const n of ['startTime','endTime'])f.elements[n]?.closest('.field')?.toggleAttribute('hidden',true);}
      break;}
    case 'delevent':{
      const ev=db.calendarEvents.find(r=>r.id===id);if(!ev)break;
      confirmChange(tr('cal_event_delete_confirm_title'),tr('cal_event_delete_confirm_body',ev.title||tr('cal_google_untitled')),async()=>{
        await change(s=>{const row=s.backup.calendarEvents.find(r=>r.id===id);if(row){row.isDeleted=true;row.updatedAt=Date.now();}},
          {undoKey:'cal_event_undo_deleted',undoName:ev.title||tr('cal_google_untitled')});
      });break;}
    case 'placesearch':{
      const f=el?.closest('form');
      const q=f?.elements.location?.value ?? f?.elements.placeSearch?.value ?? '';
      schedulePlaceSuggest(f, q, true);
      break;}
    case 'pickplace':{
      const f=el?.closest('form');if(!f)break;
      const label=el.dataset.label??'', address=el.dataset.address??'', lat=el.dataset.lat??'', lng=el.dataset.lng??'';
      if(f.dataset.form==='event'){
        const formatted=!address || address===label ? label : (address.toLowerCase().includes(label.toLowerCase()) ? address : `${label}, ${address}`);
        f.elements.location.value=formatted;
        f.elements.locationLatitude.value=lat;
        f.elements.locationLongitude.value=lng;
        syncEventDirectionsLink(f);
      } else if(f.dataset.form==='place'){
        if(!f.elements.label.value.trim()) f.elements.label.value=label;
        f.elements.latitude.value=lat;
        f.elements.longitude.value=lng;
      }
      renderPlaceSuggestions(f.querySelector('[data-place-suggest]'), [], false);
      break;}
    case 'batch':closeModal();u.batch=!u.batch;u.chosen.clear();render();break;
    case 'choose':if(u.chosen.has(id))u.chosen.delete(id);else if(!isReadOnlyTask(id))u.chosen.add(id);render();break;
    case 'chooseall':{
      const visible=listTasks(db,u,state.prefs.hideCompletedTasks);
      u.chosen=new Set(visible.filter(t=>!isReadOnlyTask(t.id)).map(t=>t.id));
      render();if(u.chosen.size<visible.length)message(tr('vault_batch_read_only_skipped'));break;
    }
    case 'batchactions':dialog('batch',tr('vault_batch_actions'),batchDialog(db));break;
    case 'skip':closeModal();u.executionFocus=null;u.temporary=null;u.skipped=u.skipped.filter(v=>v!==id).concat(id);render();break;
    case 'plantoday':await updateTask(id,t=>{t.plannedDate=dateKey();t.plannedStartMinute=null;});if(modal.open)openTask(id);break;
    case 'planoverduetoday':await change(s=>{const today=dateKey(),now=Date.now();for(const t of s.backup.tasks){if(!t.isDeleted&&!t.isCompleted&&overdue(t)&&(!t.plannedDate||t.plannedDate<today)){t.plannedDate=today;t.plannedStartMinute=null;t.updatedAt=now;}}});break;
    case 'skiprepeat':closeModal();await change(s=>skipOccurrence(s.backup,id),{undoKey:'undo_task_occurrence_skipped',undoName:bracketState(id).title});break;
    case 'donow':startNow(id);break;
    case 'atlasscope':u.atlasToday=!u.atlasToday;render();break;
    case 'atlaslocate':u.location=await locate();u.atlasCenterDevice=true;render();break;
    case 'atlasdark':await change(s=>{const cur=s.prefs.atlasDark??(document.documentElement.dataset.theme==='dark');s.prefs.atlasDark=!cur;});break;
    case 'atlas3d':u.atlas3D=u.atlas3D===false;render();break;
    case 'atlasroute':u.atlasRoute=u.atlasRoute===false;render();break;
    case 'atlastask':u.atlasTaskId=id;render();break;
    case 'mapsettings':mapSettings();break;
    case 'mapconfig':mapConfig(id);break;
    case 'atlasplace':u.atlasTaskId=null;u.atlasCenterDevice=false;u.place=id;render();break;
    case 'complete':{
      if(isReadOnlyTask(id)){message(tr('task_read_only_badge'));break;}
      const was=bracketState(id)?.isCompleted;
      if(modal.open) closeModal();
      await change(s=>{const t=s.backup.tasks.find(t=>t.id===id);if(t.isCompleted){t.isCompleted=false;t.completedAt=null;}else {completeTask(s.backup,id);if(s.timer?.taskId===id)finishFocus(s);}t.updatedAt=Date.now();if(s.cloud?.sharedTaskIds?.includes(id)||t.assigneeName)appendActivityLog(s,id,tr(was?'activity_reopened':'activity_completed'));},{undoKey:was?'undo_restored':'undo_completed',undoName:bracketState(id).title});break;}
    case 'undo':{
      const entry=undoStack.pop();
      if(!entry)break;
      await change(s=>{
        applyUndoPatch(s.backup,entry,Date.now());
        if(JSON.stringify(entry.timerBefore)!==JSON.stringify(entry.timerAfter) &&
          JSON.stringify(s.timer??null)===JSON.stringify(entry.timerAfter)){
          s.timer=entry.timerBefore?structuredClone(entry.timerBefore):null;
        }
      });
      if(entry.triageRestoreId && modalKey==='triage' && !triage.includes(entry.triageRestoreId)){
        triage.unshift(entry.triageRestoreId);
        refreshTriage();
      }
      toast.replaceChildren();
      haptic();
      break;}
    case 'firststep':{
      const run=async()=>{await change(s=>{finishFocus(s);const t=s.backup.tasks.find(t=>t.id===id);t.firstStepCompleted=true;t.updatedAt=Date.now();startFocus(s,id,'STOPWATCH');});closeModal();if(u.page!=='now')focus(id);};
      if(state.timer && state.timer.taskId!==id)confirmChange(tr('web_focus'),tr('focus_switch_prompt'),run,'focus_switch');else await run();break;}
    case 'focus':focus(id);break;
    case 'focusmode':{
      if(!['TWO_MIN_STARTER','POMODORO','STOPWATCH'].includes(id)||state.timer?.mode===id)break;
      const tid=state.timer?.taskId??modalId;
      const switchMode=async()=>{if(state.timer)await change(finishFocus);u.focusMode=id;focus(tid);};
      if(state.timer)confirmChange(tr('web_focus'),tr('focus_switch_prompt'),switchMode,'focus_switch');
      else await switchMode();break;}
    case 'focusreset':{
      const mode=state.timer?.mode??u.focusMode,tid=state.timer?.taskId??id;
      if(state.timer)await change(s=>{s.timer=null;});u.focusMode=mode;focus(tid);break;}
    case 'execcontinue':{const tid=state.timer?.taskId??id;await change(s=>{finishFocus(s);startFocus(s,tid,'POMODORO');});if(modalKey==='focus')focus(tid);break;}
    case 'pausefocus':await change(s=>{const t=s.timer;if(t.start){t.elapsed+=Date.now()-t.start;t.start=null;}else t.start=Date.now();});if(modalKey==='focus')focus(state.timer.taskId);break;
    case 'finishfocus':await change(finishFocus);closeModal();message(tr('web_saved'));break;
    case 'delete':case 'restore':if(isReadOnlyTask(id)){message(tr('task_read_only_badge'));break;}closeModal();u.selected=null;await change(s=>setDeleted(s.backup,id,key==='delete'),{undoKey:key==='delete'?'undo_deleted':'undo_restored',undoName:bracketState(id).title});break;
    case 'purge':{if(isReadOnlyTask(id)){message(tr('task_read_only_badge'));break;}const ids=new Set(treeRows(db.tasks,id).map(t=>t.id));
      confirmChange(tr('action_delete_forever'),tr('trash_delete_scope',bracketState(id).title,ids.size-1),async()=>{
        u.selected=null;await change(s=>{
          s.backup.tasks=s.backup.tasks.filter(t=>!ids.has(t.id));
          for(const name of ['taskTagCrossRefs','taskAttachments']) s.backup[name]=s.backup[name].filter(r=>!ids.has(r.taskId));
          for(const session of s.backup.focusSessions) if(ids.has(session.taskId)) session.taskId=null;
          if(ids.has(s.timer?.taskId))s.timer=null;
        });},'action_delete_forever');break;}
    case 'confirm':{const work=pendingConfirm;cancelConfirmation=null;pendingConfirm=null;closeModal();await work?.();break;}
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
      const table=g==='tag'?'tags':'folders';
      const movedName=db[table].find(r=>r.id===gid)?.name??'';
      let moved=false;
      await change(s=>{const rows=s.backup[table],row=rows.find(r=>r.id===gid);
        const sib=named(rows).filter(r=>(r.parentId??null)===(row.parentId??null)),i=sib.indexOf(row),j=i+step;
        if(j<0||j>=sib.length)return;[sib[i],sib[j]]=[sib[j],sib[i]];sib.forEach((r,n)=>{r.sortOrder=n;r.updatedAt=Date.now();});moved=true;},
        {undo:()=>moved?{key:g==='tag'?'undo_tag_moved':'undo_folder_moved',args:[movedName]}:null});group(g,gid);break;}
    case 'newplace':editplace(id);break;
    case 'editplace':{const p=db.tagPlaces.find(r=>r.id===id);editplace(p.tagId,p);break;}
    case 'delplace':confirmChange(tr('action_delete'),db.tagPlaces.find(p=>p.id===id).label,async()=>change(s=>{s.backup.tagPlaces=s.backup.tagPlaces.filter(p=>p.id!==id);}), 'action_delete');break;
    case 'locate':{const gen=epoch,p=await locate();if(gen===epoch){modal.querySelector('[name=latitude]').value=p.latitude;modal.querySelector('[name=longitude]').value=p.longitude;}break;}
    case 'alerts':await change(s=>{s.prefs.alerts=!s.prefs.alerts;});showSettings('places');break;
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
    case 'exportics':download('ZERO-'+dateKey()+'.ics',exportIcs(db.tasks,Date.now(),db.calendarEvents),'text/calendar;charset=utf-8');message(tr('backup_export_ics_ok'));break;
    case 'shiftplan':{
      const split=id.lastIndexOf(':'),tid=id.slice(0,split),delta=Number(id.slice(split+1));
      const next=shiftPlannedTime(bracketState(tid),delta);
      if(next!=null)await updateTask(tid,t=>{t.plannedStartMinute=next;});
      break;
    }
    case 'recover':{const p=await read('recovery');if(p)preview(p);else message(tr('restore_previous_unavailable'));break;}
    case 'openGuide':dialog('guide',tr('onboarding_guide_title'),onboardingDialog(0));break;
    case 'guideStep':dialog('guide',tr('onboarding_guide_title'),onboardingDialog(Number(id)||0));break;
    case 'finishGuide':await change(s=>{s.prefs.onboardingDone=true;},{paint:false});closeModal();render();break;
    case 'loadStarter':{
      let firstStepId='';
      await change(s=>{
        const today=dateKey(),rootTask=newTask(tr('onboarding_sample_project'),{plannedDate:today,estimatedMinutes:25,sortOrder:1});
        const step1=newTask(tr('onboarding_sample_step1'),{parentTaskId:rootTask.id,plannedDate:today,firstStep:tr('onboarding_sample_first_step'),estimatedMinutes:5,sortOrder:2});
        const step2=newTask(tr('onboarding_sample_step2'),{parentTaskId:rootTask.id,plannedDate:today,estimatedMinutes:15,sortOrder:3});
        s.backup.tasks.push(rootTask,step1,step2);
        s.prefs.onboardingDone=true;
        firstStepId=step1.id;
      },{paint:false});
      u.executionFocus=firstStepId;
      closeModal();render();
      message(tr('onboarding_example_loaded'));
      break;
    }
    case 'importconfirm':await change(s=>{s.backup=protectSharedRestore(incoming,s.backup,s.cloud);s.timer=null;applySyncedPreferencesFromBackup(s);},{checkpoint:true});incoming=null;navigate('all');message(tr('web_saved'));break;
    case 'voice':dictate((el?.closest('form')??modal).querySelector('[name=title]'));break;
    case 'ai':openAI();break;
    case 'breakdown':openAI(id);break;
    case 'runbreakdown':{const t=bracketState(id),res=await useService(opts=>aiBreakdown(cfg.ai,{...t,locale:lang},opts));if(res.current){drafts=[{...t,...res.value,tags:db.taskTagCrossRefs.filter(r=>r.taskId===id).map(r=>db.tags.find(tag=>tag.id===r.tagId)?.name).filter(Boolean)}];dialog('drafts',tr('web_review_drafts'),draftsDialog(drafts,id));}break;}
  }
}
function splitGroup(value) {const idx=value.indexOf(':');return [value.slice(0,idx),value.slice(idx+1)];}

async function submitForm(f,op) {
  const key=f.dataset.form,id=f.dataset.id,data=getForm(f),db=state.backup;
  switch(key) {
    case 'checklistEdit': {
      const mode=f.dataset.mode,value=data.value.trim();
      if(mode==='batch'){
        if(!value)return;
        await updateTask(id,t=>{t.description=appendChecklistRows(t.description??'',data.value);},{paint:false});
        returnToChecklist();
      } else if(mode==='reuse'){
        if(!value)return;
        let created;
        await change(s=>{
          const source=s.backup.tasks.find(t=>t.id===id && !t.isDeleted);
          if(!source)throw Error('web_conflict');
          created=newTask(value,{parentTaskId:source.parentTaskId,folderId:source.folderId,description:freshChecklist(checklist(source.description))});
          s.backup.tasks.push(created);
        },{paint:false});
        returnToChecklist(created.id);
      } else {
        const qty=mode==='quantity'?checklistQuantity(value):null;
        if(mode==='quantity' && value && !qty){
          f.elements.value.setCustomValidity(tr('checklist_quantity_hint'));f.reportValidity();return;
        }
        if(mode==='rename' && !value)return;
        const row=checkOrigin.row,name=checklistLabel(row.label).name;
        const label=mode==='rename'?value:qty?name+' *'+qty:name;
        await updateTask(id,t=>{t.description=editChecklistRow(t.description,row,'rename',label);},{paint:false});
        returnToChecklist();
      }
      break;}
    case 'allDayReminder': {
      const value=minute(data.clock);
      if(Number.isInteger(value) && value>=0 && value<1440) {
        await change(s=>{s.prefs.allDayReminderMinutes=value;mirrorSyncedPreferences(s,['prefs']);});
        showSettings('places');
      }
      break;
    }
    case 'installment': {
      const task=f.installmentSource, {title}=installmentSettings(task,state.prefs);
      const rule=readInstallment(f,title);
      if(!title.preview(rule))break;
      let target;
      await change(s=>{target=createNextInstallment(s,task,rule);mirrorSyncedPreferences(s,['installments']);});
      closeModal();openTask(target.id);break;
    }
    case 'cloudInvite': {
      const screen=epoch, recipient=data.recipient.trim();
      const submit=f.querySelector('button[type=submit]');
      if(submit.disabled || submit.hidden || !sharingAccess?.canManage || modalId!==id)break;
      f.elements.recipient.readOnly=true;
      submit.disabled=true;
      try {
        if (!f.dataset.person) {
          const person=await account.rpc('find_recipient',{lookup:recipient});
          if(epoch===screen) {
            f.dataset.person=person.id;
            f.dataset.nickname=person.nickname;
            const result=f.querySelector('[data-invite-result]');
            const existing=sharingAccess.entries.find(entry=>entry.source===id && entry.name===person.nickname);
            result.textContent=existing?tr(existing.pending?'cloud_already_invited':'cloud_already_joined',person.nickname):person.nickname;
            submit.hidden=Boolean(existing);
            result.hidden=false;
            submit.textContent=tr('cloud_invite');
          }
          break;
        }
        await synchronize();
        if(epoch!==screen) break;
        const task=bracketState(id);
        if(!task || task.isDeleted) throw Error('cloud_scope_error');
        const sent=await account.rpc('invite_person',{task_id:id,recipient_id:f.dataset.person,invite_role:data.role==='viewer'?'viewer':'editor'});
        if(epoch===screen)await showSharing(id,null,tr(sent?'cloud_invite_sent':'cloud_already_joined',f.dataset.nickname));
      } catch(error) {
        if(epoch===screen) {
          if(error.message==='cloud_scope_error') message(tr('cloud_invite_scope'));
          else errorMessage(error);
        }
      } finally {
        f.elements.recipient.readOnly=false;
        submit.disabled=false;
      }
      break;
    }
    case 'cloudJoin':await account.rpc('join',{invitation:inviteToken(data.invite)});sessionStorage.removeItem('zero-pending-invite');await synchronize();navigate('all');message(tr('cloud_joined'));break;
    case 'cloudNickname': {
      const chosen=(data.nickname??'').trim();
      if(!chosen||[...chosen].length>32||/[@\x00-\x1f\x7f]/.test(chosen))throw Error('cloud_nickname_invalid');
      await account.updateNickname(chosen);
      cloudStatus='cloud_nickname_updated';
      showSettings('account');
      break;
    }
    case 'quick':if(data.title.trim()){
      await change(s=>createCaptured(s.backup,{title:data.title,plannedDate:u.quickPlan??defaultQuickPlan(u),folderId:u.page==='folder'?u.scope:null},null),{paint:false});
      u.quickText='';delete u.quickPlan;u.quickTray=false;render();if(state.prefs.continuous)root.querySelector('form[data-form=quick] [name=title]')?.focus();message(tr('web_saved'));
    }break;
    case 'execoptions':await updateTask(id,t=>{const step=data.firstStep.trim();if(t.firstStep!==step)t.firstStepCompleted=false;t.firstStep=step||null;t.estimatedMinutes=Number(data.estimatedMinutes)||null;});closeModal();break;
    case 'capture':if(data.title.trim()) {
      let saved;
      await change(s=>{saved=createCaptured(s.backup,data,id);});
      if(modal.dataset.quick==='true'){u.quickText='';delete u.quickPlan;render();}
      closeModal(); if(id)openTask(id);else if(u.page==='tag' && !saved.folderId)render();
      message(tr('web_saved'));
    }break;
    case 'detail':{
      if(isReadOnlyTask(id)){message(tr('task_read_only_badge'));break;}
      const tags=new FormData(f).getAll('tagId');
      const beforeTask=bracketState(id),prevFolder=beforeTask?.folderId??null,nextFolder=data.folderId||null;
      const folderMoved=Boolean(beforeTask && prevFolder!==nextFolder);
      await updateTask(id,(t,db)=>applyDetail(t,db,data,tags),folderMoved?{undoKey:'undo_task_moved',undoName:data.title?.trim()||beforeTask.title}:{});
      if(modal.open && modal.contains(f))closeModal();
      if(!folderMoved)message(tr('web_saved'));
      break;}
    case 'capacity':await applySettingsPreference('capacity',data.capacity);break;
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
    case 'filters':u.sort=data.sort;u.filters={priority:data.priority,status:data.status,date:data.date,assigned:data.assigned==='on'};
      if(op==='save'){
        const cleanName=(data.viewName??'').trim().slice(0,48);
        await change(s=>{
          const existing=savedFilterViews(s.prefs);
          const id=cleanName?(existing.find(v=>v.name.toLowerCase()===cleanName.toLowerCase())?.id??crypto.randomUUID()):'legacy';
          const entry={filter:existing.find(v=>v.id===id)?.filter,id,name:cleanName,sort:u.sort,filters:structuredClone(u.filters)};
          s.prefs.savedFilters=[entry,...existing.filter(v=>v.id!==id && (!cleanName || v.name.toLowerCase()!==cleanName.toLowerCase()))].slice(0,12);
          s.prefs.filter={sort:u.sort,filters:u.filters};
          mirrorSyncedPreferences(s,['filters']);
        },{paint:false});
      }
      closeModal();render();break;
    case 'schedule':await updateTask(data.taskId,t=>{t.plannedDate=u.day;t.plannedStartMinute=minute(data.time);});closeModal();break;
    case 'event':{
      const title=(data.title??'').trim();if(!title)return;
      const isAllDay=data.allDay==='on';
      const sDate=data.startDate||u.day, eDate=(data.endDate&&data.endDate>=sDate)?data.endDate:sDate;
      let startMillis,endMillis;
      if(isAllDay){
        const [sy,sm,sd]=sDate.split('-').map(Number),[ey,em,ed]=eDate.split('-').map(Number);
        startMillis=+new Date(sy,sm-1,sd,0,0,0,0);
        endMillis=+new Date(ey,em-1,ed+1,0,0,0,0);
      } else {
        startMillis=+new Date(sDate+'T'+(data.startTime||'09:00'));
        endMillis=Math.max(startMillis,+new Date(eDate+'T'+(data.endTime||'10:00')));
      }
      const reminder=data.reminder==='none'?null:Number(data.reminder);
      const latRaw=data.locationLatitude, lngRaw=data.locationLongitude;
      const latNum=latRaw!=='' && latRaw!=null && Number.isFinite(Number(latRaw)) ? Number(latRaw) : null;
      const lngNum=lngRaw!=='' && lngRaw!=null && Number.isFinite(Number(lngRaw)) ? Number(lngRaw) : null;
      const fields={title,startMillis,endMillis,isAllDay,location:(data.location??'').trim(),
        locationLatitude:latNum,locationLongitude:lngNum,
        notes:(data.notes??'').trim(),url:(data.url??'').trim(),colorKey:data.colorKey||'ACCENT',
        recurrenceRule:data.recurrenceRule||null,reminderMinutesBefore:Number.isFinite(reminder)?reminder:null,
        updatedAt:Date.now(),isDeleted:false};
      if(op==='eventics' && id){
        const event=db.calendarEvents.find(row=>row.id===id && !row.isDeleted);
        if(event)download('ZERO-'+sDate+'.ics',exportIcs([],Date.now(),[{...event,...fields}]),'text/calendar;charset=utf-8');
        break;
      }
      await change(s=>{
        const existing=id?s.backup.calendarEvents.find(r=>r.id===id):null;
        if(existing)Object.assign(existing,fields);
        else s.backup.calendarEvents.push(newCalendarEvent(title,fields));
      });
      closeModal();message(tr('web_saved'));break;}
    case 'triagedeadline':{
      if(!triage.length||!data.due)break;
      const stamp=bracketState(triage[0]).dueDate;
      if(stamp!=null&&dateKey(stamp)===data.due)break;
      await updateTask(triage[0],t=>{const d=new Date(t.dueDate??0);const time=t.dueDate!=null&&!t.isAllDay?String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0'):'';setDue(t,data.due,time);});
      triage.shift();refreshTriage();break;}
    case 'triagefolder':{
      if(!triage.length)break;
      const tid=triage[0],taskTitle=bracketState(tid)?.title??'';
      await change(s=>{const t=s.backup.tasks.find(t=>t.id===tid);t.parentTaskId=null;
        for(const row of treeRows(s.backup.tasks,t.id)){row.folderId=data.folder||null;row.updatedAt=Date.now();}
        if(data.folder)s.prefs.triageFolders=[...new Set([data.folder,...(s.prefs.triageFolders??[])])].slice(0,3);
      },{undoKey:'undo_task_moved',undoName:taskTitle,triageRestoreId:tid});triage.shift();refreshTriage();break;}
    case 'startfocus':await change(s=>{startFocus(s,id,data.mode);});focus(id);break;
    case 'batchmove':case 'batchtag':case 'batchdate':{
      let skipped=false,affected=0;
      await change(s=>{
        const readOnly=new Set(s.cloud?.readOnlyTaskIds??[]);
        const tasks=s.backup.tasks.filter(t=>!t.isDeleted);
        const selected=tasks.filter(t=>u.chosen.has(t.id));
        const editable=selected.filter(t=>!readOnly.has(t.id) &&
          (key!=='batchmove' || !treeRows(tasks,t.id).some(child=>readOnly.has(child.id))));
        skipped=editable.length<selected.length;
        if(key==='batchmove'){
          const branches=editable.map(task=>treeRows(tasks,task.id));
          const covered=new Set(branches.flatMap(branch=>branch.slice(1).map(task=>task.id)));
          for(const branch of branches){
            const root=branch[0];
            if(covered.has(root.id) || root.folderId===(data.folder||null))continue;
            root.parentTaskId=null;
            for(const child of branch){child.folderId=data.folder||null;child.updatedAt=Date.now();}
            affected+=1;
          }
          return;
        }
        for(const t of editable) {
          if(key==='batchtag'){
            if(!s.backup.taskTagCrossRefs.some(r=>r.taskId===t.id&&r.tagId===data.tag)){
              s.backup.taskTagCrossRefs.push({taskId:t.id,tagId:data.tag});
              affected+=1;
            }
          }
          if(key==='batchdate'){
            const old=new Date(t.dueDate??0),time=t.dueDate!=null&&!t.isAllDay?String(old.getHours()).padStart(2,'0')+':'+String(old.getMinutes()).padStart(2,'0'):'';
            setDue(t,data.due,time);
            affected+=1;
          }
          t.updatedAt=Date.now();
        }
      },{undo:()=>affected>0 ? {key:key==='batchmove'?'undo_batch_moved':key==='batchtag'?'undo_batch_tagged':'undo_batch_rescheduled',args:[affected]} : null});
      closeModal();render();if(skipped)message(tr('vault_batch_read_only_skipped'));break;
    }
    case 'aiconfig':{if(op==='test'){const res=await useService(opts=>aiTest(data,opts));if(res.current)message(tr('settings_ai_test_ok',data.model));}
      else {cfg.ai=data;sessionStorage.setItem(connectionKey(),JSON.stringify(cfg));message(tr('web_saved'));}break;}
    case 'dav':{
      cfg.dav={url:data.url,username:data.username,password:data.password};
      sessionStorage.setItem(connectionKey(),JSON.stringify(cfg));
      if(op==='push'){confirmChange(tr('settings_webdav_push'),tr('web_cloud_replace'),async()=>{
        dialog('dav',tr('settings_webdav_push'),'');const res=await useService(opts=>webdavPush(cfg.dav,exported(),opts));
        if(res.current){await change(s=>{s.prefs.lastWebDavPushAt=Date.now();},{paint:false});message(tr('webdav_status_push_ok'));showSettings('data');}});}
      else if(op==='pull'){const res=await useService(opts=>webdavPull(cfg.dav,opts));if(res.current)preview(res.value);}
      else {const res=await useService(opts=>webdavTest(cfg.dav,opts));if(res.current)message(tr('webdav_status_test_ok'));}
      break;}
    case 'saveTemplate':{
      const name=(data.name??'').trim();
      if(!name)return;
      await change(s=>{
        const tpl=buildTemplateFromSubtree(s.backup,id,name);
        if(tpl){s.backup.taskTemplates??=[];s.backup.taskTemplates.push(tpl);}
      },{paint:false});
      closeModal();message(tr('template_saved'));break;}
    case 'applyTemplate':{
      let created=null;
      await change(s=>{
        const tpl=(s.backup.taskTemplates??[]).find(r=>r.id===id && !r.isDeleted);
        if(tpl) created=instantiateTemplate(s.backup,tpl,{startDate:data.startDate||dateKey(),folderId:data.folderId||null});
      });
      closeModal();if(created)openTask(created.id);message(tr('template_created'));break;}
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
  const table=type==='tag'?'tags':'folders';
  const movedName=state.backup[table].find(r=>r.id===id)?.name??'';
  let moved=false;
  await change(s=>{moved=moveGroup(s.backup[table],id,target,zone);},
    {undo:()=>moved?{key:type==='tag'?'undo_tag_moved':'undo_folder_moved',args:[movedName]}:null});
}));
function haptic(override) {const ms=hapticDurationMs(override ?? state?.prefs.haptics);if(ms>0)navigator.vibrate?.(ms);}
const scrollingOrDragging=installTaskGestures({
  getState:()=>state,getUi:()=>u,perform:guarded(action),haptic,
  move:guarded(async(id,parent,before)=>{
    await change(s=>{if(!moveTask(s.backup.tasks,id,parent,before,u.page!=='folder' && u.page!=='inbox'))throw Error('web_conflict');},{undoKey:'undo_task_moved',undoName:bracketState(id).title});
  })
});
let hold,voiceHold,voiceLongFired=false;
function cancelHold(){
  if(hold){clearTimeout(hold.timeout);hold.el.classList.remove('holding');hold=null;}
  if(voiceHold){clearTimeout(voiceHold);voiceHold=null;}
}
// A WebKit tap blurs the title on mousedown, moving the save button before mouseup.
document.addEventListener('mousedown',e=>{
  if(e.button===0 && e.target.closest('.quick-send'))e.preventDefault();
});
document.addEventListener('pointerdown',e=>{
  // Keep the title focused while tapping quick controls, including on touch keyboards.
  if(e.button===0 && e.target.closest('[data-form=quick] :is([data-action=quickplan],[data-action=quicktoken],[data-action=capturetools],[data-action=continuous],[data-action=captureai])'))e.preventDefault();
  const quickVoice=e.button===0 && e.target.closest('[data-form=quick] .quick-voice');
  if(quickVoice){
    cancelHold();
    voiceLongFired=false;
    voiceHold=setTimeout(()=>{voiceHold=null;voiceLongFired=true;action('captureai','voice',quickVoice);},450);
    return;
  }
  const el=e.target.closest('[data-action="complete"]');if(!el||e.button!==0)return;
  if(el.closest('.listpane') && (state.prefs.antiMisclick==='swipe' || scrollingOrDragging()))return;
  cancelHold();el.setPointerCapture?.(e.pointerId);el.classList.add('holding');
  hold={el,x:e.clientX,y:e.clientY,timeout:setTimeout(guarded(async()=>{cancelHold();if(el.closest('.listpane')&&scrollingOrDragging())return;if(!await savePendingDetail())return;haptic();await action('complete',el.dataset.id,el);}),300)};
});
document.addEventListener('pointermove',e=>{if(hold && Math.hypot(e.clientX-hold.x,e.clientY-hold.y)>10)cancelHold();});
for(const event of ['pointerup','pointercancel','lostpointercapture'])document.addEventListener(event,cancelHold);
window.addEventListener('blur',cancelHold);
async function savePendingDetail(){
  const pending=document.querySelector('dialog[open] form[data-form=detail][data-dirty]')??root.querySelector('form[data-form=detail][data-dirty]');
  if(pending){
    if(!pending.reportValidity())return false;
    const data=getForm(pending),tags=new FormData(pending).getAll('tagId');
    await updateTask(pending.dataset.id,(t,b)=>applyDetail(t,b,data,tags),{paint:false});
    pending.elements.description.value=state.backup.tasks.find(t=>t.id===pending.dataset.id).description??'';
    pending.elements.newCheck.value='';
    pending.querySelector('[data-action=addcheck]').disabled=true;
    delete pending.dataset.dirty;
  }
  return true;
}
document.addEventListener('click',guarded(async e=>{
  const dateButton=e.target.closest('[data-edit-date]');
  if(dateButton){
    const form=dateButton.closest('form');
    const open=dateButton.getAttribute('aria-expanded')!=='true';
    for(const btn of form.querySelectorAll('[data-edit-date]')) btn.setAttribute('aria-expanded',String(open && btn===dateButton));
    for(const editor of form.querySelectorAll('[data-date-editor]')) editor.hidden=!(open && editor.dataset.dateEditor===dateButton.dataset.editDate);
    const reminder=form.querySelector('[data-reminder-block]') ?? form.elements.reminder.closest('label');
    const deadline=form.querySelector('[data-date-editor="deadline"]');
    (deadline.hidden?form.querySelector('[data-reminder-home]'):deadline).append(reminder);
    return;
  }
  const el=e.target.closest('[data-action]');if(!el)return;
  if(el.dataset.action==='projectcompleted'){
    const expanded=el.getAttribute('aria-expanded')!=='true';
    u.revealedProject=expanded?el.dataset.id:null;
    el.setAttribute('aria-expanded',String(expanded));
    el.closest('.project-subtasks').dataset.hideCompleted=String(!expanded);
    return;
  }
  if(el.dataset.action==='complete' && e.detail!==0)return;
  if(el.classList.contains('quick-voice') && voiceLongFired){voiceLongFired=false;return;}
  if(!['undo','delete','purge'].includes(el.dataset.action)&&!await savePendingDetail())return;
  await action(el.dataset.action,el.dataset.id,el);
}));
document.addEventListener('submit',guarded(async e=>{
  const f=e.target.closest('form[data-form]');if(!f)return;e.preventDefault();
  if(f.dataset.submitting)return;f.dataset.submitting='yes';
  try{await submitForm(f,e.submitter?.value);}finally{delete f.dataset.submitting;}
}));
document.addEventListener('change',guarded(async e=>{
  const el=e.target;
  const eventForm=el.closest('form[data-form=event]');
  if(eventForm && el.name==='allDay'){
    for(const n of ['startTime','endTime'])eventForm.elements[n]?.closest('.field')?.toggleAttribute('hidden',el.checked);
    return;
  }
  const detailForm=el.closest('form[data-form=detail]');
  if(detailForm && ['due','dueTime','reminder'].includes(el.name)){
    const draft={...bracketState(detailForm.dataset.id)}, data=getForm(detailForm);
    applyDeadlineFields(draft,data);
    const past=draft.reminderAt!=null && draft.reminderAt<=Date.now();
    detailForm.querySelector('[data-reminder-preview]').textContent=
      [reminderStamp(draft.reminderAt) || (draft.dueDate==null && draft.installmentReminderRule ? tr('installment_reminder_pending') : ''),past?tr('reminder_time_passed'):''].filter(Boolean).join(' · ');
  }
  if(detailForm && ['plannedDate','plannedTime','due','dueTime'].includes(el.name)){
    const plan=el.name.startsWith('planned'), fields=detailForm.elements;
    detailForm.querySelector(`[data-edit-date="${plan?'plan':'deadline'}"] small`).textContent=
      detailDateValue((plan?fields.plannedDate:fields.due).value,(plan?fields.plannedTime:fields.dueTime).value,plan);
  } else if(detailForm && el.name==='estimatedMinutes'){
    el.parentElement.querySelector('small').textContent=el.selectedOptions[0].text;
  } else if(detailForm && el.name==='priority'){
    el.parentElement.dataset.priority=el.value;
    el.previousElementSibling.textContent=el.value==='4'?tr('detail_priority'):el.selectedOptions[0].text;
  } else if(detailForm && (el.name==='recurrenceRule' || el.name==='recurrenceMode')){
    const wrap=detailForm.querySelector('[data-recur-mode-wrap]');
    const ruleSelect=detailForm.elements.recurrenceRule, modeSelect=detailForm.elements.recurrenceMode;
    const hintEl=detailForm.querySelector('[data-recur-hint]');
    if(wrap && ruleSelect && modeSelect){
      const parsedRule=parseRecurrenceRule(ruleSelect.value);
      wrap.hidden=!parsedRule;
      if(el.name==='recurrenceRule' && parsedRule && (parsedRule.byDays.length || parsedRule.byMonthDay!=null)){
        modeSelect.value='fixed';
      } else if(el.name==='recurrenceMode' && modeSelect.value==='completion'){
        if(ruleSelect.value==='FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR') ruleSelect.value='FREQ=WEEKLY';
        else if(ruleSelect.value==='FREQ=MONTHLY;BYMONTHDAY=-1') ruleSelect.value='FREQ=MONTHLY';
      }
      if(hintEl) hintEl.textContent=tr(modeSelect.value==='completion'?'recur_mode_completion_hint':'recur_mode_fixed_hint');
    }
  }
  if(el.name==='quickDate'){
    u.quickPlan=el.value;
    render();
    root.querySelector('form[data-form=quick] [name=title]')?.focus();
    return;
  }
  if(el.name==='import' && el.files?.[0]){
    const gen=epoch,file=el.files[0];
    try{const data=JSON.parse(await file.text());if(epoch===gen)preview(data);}
    catch{message(tr('backup_invalid'));el.value='';}
  } else if(el.matches('[data-attachment-input]') && el.files?.[0]){
    const tid=el.dataset.attachmentInput,file=el.files[0];
    try {
      const jpeg=await compressImageToBase64(file);
      if(!jpeg){message(tr('detail_attachment_error'));return;}
      await change(s=>{s.backup.taskAttachments=s.backup.taskAttachments.filter(a=>a.taskId!==tid).concat({taskId:tid,jpeg});});
      if(modal.open)openTask(tid);
    } catch {message(tr('detail_attachment_error'));} finally {el.value='';}
  } else if(el.matches('[data-files-input]') && el.files?.length){
    const tid=el.dataset.filesInput;
    try {
      const existingCount=(state.backup.taskFiles??[]).filter(f=>f.taskId===tid).length;
      const slots=Math.max(0,6-existingCount);
      if(!slots){message(tr('detail_file_limit'));return;}
      const files=Array.from(el.files).slice(0,slots);
      if(el.files.length>slots) message(tr('detail_file_limit'));
      const decoded=[];
      for(const file of files){
        const item=await fileToBase64Limited(file);
        if(!item){message(tr('detail_attachment_error'));continue;}
        if(item.tooLarge){message(tr('detail_file_too_large'));continue;}
        decoded.push({id:crypto.randomUUID(),taskId:tid,fileName:item.fileName,mimeType:item.mimeType,sizeBytes:item.sizeBytes,data:item.dataBase64,createdAt:Date.now()});
      }
      if(decoded.length){
        await change(s=>{s.backup.taskFiles=[...(s.backup.taskFiles??[]),...decoded];});
        if(modal.open && modalKey==='task')openTask(tid);
      }
    } catch {message(tr('detail_attachment_error'));} finally {el.value='';}
  } else if(el.matches('[data-check]')){
    const f=el.closest('form'), stored=el.closest('.checkrow').dataset;
    const scroll=f.querySelector('.detailbody').scrollTop;
    const row={index:Number(el.dataset.check),label:stored.label,done:stored.done==='true'};
    const data=getForm(f),tags=new FormData(f).getAll('tagId');
    await updateTask(el.dataset.id,(t,db)=>{
      applyDetail(t,db,data,tags);
      t.description=editChecklistRow(t.description,row,'toggle');
    },{paint:false});
    openTask(el.dataset.id);
    (modal.open?modal:root).querySelector('.detailbody').scrollTop=scroll;
  }
}));
document.addEventListener('input',e=>{
  const invitation=e.target.closest('form[data-form=cloudInvite]');
  if(invitation && e.target.name==='recipient') {
    delete invitation.dataset.person;
    delete invitation.dataset.nickname;
    invitation.querySelector('button[type=submit]').textContent=tr('cloud_find');
    invitation.querySelector('[data-invite-result]').hidden=true;
    invitation.querySelector('button[type=submit]').hidden=false;
  }
  const quick=e.target.closest('form[data-form=quick]');
  if(quick && e.target.name==='title'){
    u.quickText=e.target.value;
    const filled=String(!!u.quickText.trim());
    if(quick.dataset.filled!==filled){quick.dataset.filled=filled;fitQuickPlans(quick.querySelector('.quick-plans'));}
  }
  const edit=e.target.closest('form[data-form=detail]');if(edit && e.target.name!=='commentBody')edit.dataset.dirty='true';
  if(e.target.closest('form[data-form=checklistEdit]'))e.target.setCustomValidity('');
  if(edit && e.target.name==='newCheck'){
    e.target.rows=Math.min(4,e.target.value.split('\n').length);
    edit.querySelector('[data-action=addcheck]').disabled=!e.target.value.trim();
  }
  const evForm=e.target.closest('form[data-form=event]');
  if(evForm && e.target.name==='location'){
    if(evForm.elements.locationLatitude) evForm.elements.locationLatitude.value='';
    if(evForm.elements.locationLongitude) evForm.elements.locationLongitude.value='';
    syncEventDirectionsLink(evForm);
    schedulePlaceSuggest(evForm, e.target.value, false);
  }
  const placeForm=e.target.closest('form[data-form=place]');
  if(placeForm && e.target.name==='placeSearch'){
    schedulePlaceSuggest(placeForm, e.target.value, false);
  }
  if(e.target.name==='search') {
    u.search=e.target.value;
    const caret=e.target.selectionStart;render();
    const f=root.querySelector('[name=search]');f.focus();try{f.setSelectionRange(caret,caret);}catch{}
  }
});
modal.addEventListener('cancel',guarded(async e=>{e.preventDefault();if(await savePendingDetail())dismissDialog();}));
let draggedPlanTaskId='';
root.addEventListener('dragstart',e=>{
  const item=e.target.closest('[data-plan-task]');
  if(!item) return;
  draggedPlanTaskId=item.dataset.planTask;
  e.dataTransfer?.setData('text/plain',draggedPlanTaskId);
  if(e.dataTransfer) e.dataTransfer.effectAllowed='move';
});
root.addEventListener('dragover',e=>{
  const slot=e.target.closest('[data-drop-hour]');
  if(!slot || !draggedPlanTaskId) return;
  e.preventDefault();
  if(e.dataTransfer) e.dataTransfer.dropEffect='move';
  slot.dataset.dropActive='true';
});
root.addEventListener('dragleave',e=>{
  const slot=e.target.closest('[data-drop-hour]');
  if(slot && !slot.contains(e.relatedTarget)) delete slot.dataset.dropActive;
});
root.addEventListener('drop',guarded(async e=>{
  const slot=e.target.closest('[data-drop-hour]');
  if(!slot) return;
  delete slot.dataset.dropActive;
  const tid=draggedPlanTaskId || e.dataTransfer?.getData('text/plain');
  draggedPlanTaskId='';
  if(!tid) return;
  e.preventDefault();
  const hour=Number(slot.dataset.dropHour);
  if(!Number.isInteger(hour) || hour<0 || hour>23) return;
  await updateTask(tid,t=>{
    t.plannedDate=u.day;
    t.plannedStartMinute=hour*60+((t.plannedStartMinute??0)%60);
  });
}));
root.addEventListener('dragend',()=>{
  draggedPlanTaskId='';
  for(const slot of root.querySelectorAll('[data-drop-active]')) delete slot.dataset.dropActive;
});
document.addEventListener('keydown',e=>{
  if(e.key==='Enter' && !e.shiftKey && !e.isComposing && e.target.matches('form[data-form=detail] [name=newCheck]')){
    e.preventDefault();
    e.target.form.querySelector('[data-action=addcheck]').click();
    return;
  }
  if(e.key==='Enter' && !e.isComposing && e.target.matches('form[data-form=place] [name=placeSearch], form[data-form=event] [name=location]')){
    e.preventDefault();
    e.target.form?.querySelector('[data-action=placesearch]')?.click();
    return;
  }
  if(e.key==='Escape' && !modal.open) {if(u.drawer){u.drawer=false;render();}else if(u.selected)guarded(async()=>{if(await savePendingDetail()){u.selected=null;render();}})();return;}
  if(!(e.ctrlKey||e.metaKey)) return;
  const key=e.key.toLowerCase();
  if(key==='z' && !e.shiftKey && !e.altKey && !modal.open && !e.target.closest('input, textarea, select, [contenteditable="true"]')){
    if(undoStack.length){e.preventDefault();guarded(action)('undo','');}
    return;
  }
  const cmd={n:['capture',''],f:['search',''],',':['settings',''],'1':['nav','inbox'],'2':['nav','today'],'3':['nav','calendar'],'4':['nav','matrix'],'5':['nav','all']}[key];
  if(cmd){e.preventDefault();guarded(action)(...cmd);}
});
const refresh=guarded(async()=>{
  if(modal.open || document.activeElement?.closest('form') || document.querySelector('form[data-dirty]') || !state)return;
  const latest=await read();
  if(latest.revision!==state.revision){state=latest;render();}
});
broadcast?.addEventListener('message',refresh);
window.addEventListener('focus',refresh);
document.addEventListener('visibilitychange',()=>{if(!document.hidden)refresh();else cancelHold();});
systemDark.addEventListener('change',()=>{if(!state)return;if(!document.querySelector('form[data-dirty]')){render();if(modalKey==='settings')showSettings(modalId);}else design();});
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
    for(const t of open){
      const allTriggers=Array.from(new Set([t.reminderAt,...(t.extraReminders??[])].filter(v=>v!=null)));
      for(const trigger of allTriggers){
        const sig=t.id+'/'+trigger;
        if(!t.reminderDisabled && now>=trigger && now-trigger<60000 && !sent.has(sig)){
          sent.add(sig);message(tr('web_deadline_alert',t.title));}}}
    for(const ev of db.calendarEvents??[]){
      if(ev.isDeleted || ev.reminderMinutesBefore==null)continue;
      const trigger=ev.startMillis-ev.reminderMinutesBefore*60000, sig='ev:'+ev.id+'/'+trigger;
      if(now>=trigger && now-trigger<60000 && !sent.has(sig)){
        sent.add(sig);message(ev.location?`${ev.title} · ${ev.location}`:ev.title);}}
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
  selectWorkspace(account.session()?.id);
  state=await openWorkspace();
  applySyncedPreferencesFromBackup(state);
  try{Object.assign(cfg,JSON.parse(sessionStorage.getItem(connectionKey())??'{}'));}catch{}
  render();
  registerOffline().catch(()=>{});
  const pending=new URLSearchParams(location.hash.slice(1)).get('invite');
  if(pending){sessionStorage.setItem('zero-pending-invite',pending);history.replaceState(null,'',location.pathname+location.search);}
  const loginPage=location.pathname==='/login/' || location.pathname==='/login';
  if(loginPage)history.replaceState(null,'','/'+location.search+location.hash);
  if(sessionStorage.getItem('zero-pending-invite'))showSettings('account');
  if(account.session()){
    realtimeWatcher.start();
    if(cloudConfig.vapidPublicKey){
      restoreWebPush(account.session().id,account.rpc,()=>account.session()?.id).then(enabled=>{pushEnabled=enabled;if(modalKey==='settings' && modalId==='account')showSettings('account');}).catch(()=>{});
    }
  }
  autoSync();
  setInterval(()=>{if(!cloudRealtimeLive||Date.now()-(cloudSyncedAt??0)>=45000)autoSync();},15000);
  window.addEventListener('online',()=>{realtimeWatcher.refresh();autoSync();});
  window.addEventListener('offline',()=>realtimeWatcher.refresh());
  document.addEventListener('visibilitychange',()=>{realtimeWatcher.refresh();if(!document.hidden)autoSync();});
  const share=new URLSearchParams(location.search);
  const shared=[share.get('title'),share.get('text'),share.get('url')].filter(Boolean).join(' ');
  const shortcut=share.get('shortcut');
  const openTaskId=share.get('task');
  if(shared){history.replaceState(null,'',location.pathname);dialog('capture',tr('web_capture'),captureDialog(state.backup,u,'',shared));}
  else if(shortcut){
    history.replaceState(null,'',location.pathname);
    if(shortcut==='capture') dialog('capture',tr('web_capture'),captureDialog(state.backup,u));
    else if(shortcut==='now') navigate('now');
    else if(shortcut==='triage'){triage=triageItems(state.backup.tasks).map(t=>t.id);refreshTriage();}
  } else if(openTaskId && state.backup.tasks.some(t=>t.id===openTaskId && !t.isDeleted)){
    history.replaceState(null,'',location.pathname);
    navigate('all');
    openTask(openTaskId);
  }
} catch(err){root.innerHTML=`<main class="pad"><h1>ZERO</h1><p>${tr('web_storage_unavailable')}</p></main>`;console.error(err);}
