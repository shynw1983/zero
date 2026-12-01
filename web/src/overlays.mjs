import {btn, esc, fmtDate, icon, pathsFor, priority, select, tr} from './ui.mjs';
import {dateKey, overdue, triageItems} from './model.mjs';

const count = value => String(value).padStart(2,'0');
const modes = {
  TWO_MIN_STARTER: ['focus_tab_two_min','focus_hint_two_min','focus_btn_start_two_min','02:00'],
  POMODORO: ['focus_tab_pomodoro','focus_hint_pomodoro','focus_btn_start_pomodoro','25:00'],
  STOPWATCH: ['focus_tab_stopwatch','focus_hint_stopwatch','focus_btn_start_stopwatch','00:00']
};

const overlayGlyphs={
  reset:'<path d="M19 10a7 7 0 1 1-3-4M18.8 3v6h-6"/>',
  skip:'<path d="m6 5 9 7-9 7zm11 0v14"/>',
  pause:'<path d="M8 5v14m8-14v14" stroke-width="3.5"/>'
};
function overlayButton(action,label,options) {
  const {id='',art,cls='',only=false}=options;
  if(!Object.hasOwn(overlayGlyphs,art))return btn(action,label,options);
  return `<button type="button" data-action="${esc(action)}" data-id="${esc(id)}" class="${esc(cls)}" aria-label="${esc(label)}">
    <svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${overlayGlyphs[art]}</svg>${only?'':'<span>'+esc(label)+'</span>'}</button>`;
}

function overlayTool(key, action, art, id='') {
  return overlayButton(action,tr(key),{id,art,only:true,cls:'overlay-tool'});
}

function triageFolders(db,current,recentIds) {
  const paths=pathsFor(db.folders);
  if(!paths.length) return '';
  const names=new Map(paths);
  const first=[...new Set([...recentIds,...paths.map(([id])=>id)])].filter(id=>names.has(id)).slice(0,3);
  return `<section class="triage-filing"><div class="triage-filing-head"><span>${esc(tr('triage_recent_folders'))}</span>
    <details class="triage-pick"><summary>${esc(tr('triage_more_folders'))}</summary>
      <form data-form="triagefolder"><label>${esc(tr('triage_file_to_folder'))}${select('folder',[['',tr('nav_inbox')],...paths],current.folderId)}</label>
      <button type="submit">${esc(tr('action_apply'))}</button></form></details></div>
    <div class="triage-folder-line">${first.map(id=>`<form data-form="triagefolder"><input type="hidden" name="folder" value="${esc(id)}">
      <button type="submit">${icon('folder')}<span>${esc(names.get(id))}</span></button></form>`).join('')}</div></section>`;
}

export function triageOverlay(db, ids, recentFolderIds=[]) {
  const task=db.tasks.find(t=>t.id===ids[0]);
  const head=`<header class="triage-head"><div><i></i><h2>${esc(tr('triage_title'))}</h2><b>${count(ids.length)}</b></div>${overlayTool('action_close','close','close')}</header>`;
  const undo='<div class="triage-undo" aria-live="polite"></div>';
  if(!task) {
    const remaining=triageItems(db.tasks).length>0;
    return `<section class="triage-screen">${head}<div class="triage-empty"><article><strong>00</strong>
      <h3>${esc(tr(remaining?'triage_session_done_title':'triage_all_clear_title'))}</h3>
      <p>${esc(tr(remaining?'triage_session_done_desc':'triage_all_clear_desc'))}</p>
      ${btn('close',tr(remaining?'action_close':'triage_enter_now'))}</article></div>${undo}</section>`;
  }
  const tagIds=new Set(db.taskTagCrossRefs.filter(link=>link.taskId===task.id).map(link=>link.tagId));
  const tags=db.tags.filter(tag=>!tag.isDeleted && tagIds.has(tag.id)).slice(0,4);
  const late=overdue(task);
  const date=late?fmtDate(task.dueDate,{month:'short',day:'numeric',...(task.isAllDay===false?{hour:'numeric',minute:'2-digit'}:{})}):'';
  const reason=late?tr('triage_reason_overdue',date):tr('triage_reason_unfiled');
  const controls=[['skip','triage_skip_short','skip'],['today','nav_today','up'],['tomorrow','nav_tomorrow','clock']];
  return `<section class="triage-screen" data-triage-task="${esc(task.id)}">${head}
    <p class="triage-hint" aria-live="polite">${esc(tr('triage_gesture_hint'))}</p>
    <div class="triage-card-area"><article class="triage-card"><h3>${esc(task.title)}</h3>
      <small class="${late?'triage-late':''}">${esc(reason)}</small>
      ${(task.deferCount??0)>=3?`<p class="triage-deferred-hint">${esc(tr('triage_deferred_hint',task.deferCount))}</p>`:''}
      ${task.description?`<p>${esc(task.description)}</p>`:''}
      ${tags.length?`<div class="triage-tags">${tags.map(tag=>`<span>#${esc(tag.name)}</span>`).join('')}</div>`:''}
    </article></div><div class="triage-dock">
    ${triageFolders(db,task,recentFolderIds)}
    <div class="triage-secondary"><form data-form="triagedeadline" data-id="${esc(task.id)}">
        <label class="triage-date">${esc(tr('vault_batch_reschedule_single'))}
          <input type="date" name="due" aria-label="${esc(tr('vault_batch_reschedule_single'))}" data-prior="${task.dueDate==null?'':dateKey(task.dueDate)}" value="${task.dueDate==null?'':dateKey(task.dueDate)}"></label></form>
      <details class="triage-more"><summary>${esc(tr('more_options'))}</summary>${btn('triageaction',tr('action_delete'),{id:'trash',art:'trash'})}</details></div>
    <div class="triage-bottom">${controls.map(([id,key,art])=>overlayButton('triageaction',tr(key),{id,art,cls:'triage-'+id})).join('')}</div>
    </div>${undo}</section>`;
}

export function focusOverlay(state,id,selectedMode='TWO_MIN_STARTER') {
  const timer=state.timer, task=state.backup.tasks.find(t=>t.id===(timer?timer.taskId:id));
  const mode=timer?.mode??(Object.hasOwn(modes,selectedMode)?selectedMode:'TWO_MIN_STARTER');
  const [,hintKey,startKey,initial]=modes[mode];
  const totalSeconds=state.backup.focusSessions.filter(s=>!s.isDeleted&&dateKey(s.completedAt)===dateKey()).reduce((sum,s)=>sum+s.durationSeconds,0);
  const status=timer ? tr(timer.start?'focus_status_running':'focus_status_paused') : tr(hintKey);
  const tabs=Object.entries(modes).map(([value,[key]])=>btn('focusmode',tr(key),{id:value,attr:`aria-pressed="${value===mode}"`,cls:value===mode?'selected':''})).join('');
  const start=`<form data-form="startfocus" data-id="${esc(task?.id??'')}" class="focus-main-form">
    <input type="hidden" name="mode" value="${esc(mode)}"><button type="submit" class="focus-main">${icon('play')}${esc(tr(startKey))}</button></form>`;
  const pause=timer?overlayButton('pausefocus',tr(timer.start?'focus_btn_pause':'focus_btn_resume'),
    {id:task?.id??'',art:timer.start?'pause':'play',cls:'focus-main '+(timer.start?'is-running':'')}):'';
  return `<section class="single-focus" data-mode="${esc(mode)}">
    <header class="single-focus-head"><div><i></i><h2>${esc(tr('focus_header_label'))}</h2></div>
      <span>${esc(tr('focus_today_minutes',count(Math.floor(totalSeconds/60))))}</span>${overlayTool('cd_exit_focus',timer?'finishfocus':'close','close')}</header>
    <div class="single-focus-center"><div class="focus-modes" role="group" aria-label="${esc(tr('web_focus'))}">${tabs}</div>
      <div class="focus-task">${task && task.priority<4?`<small data-priority="${esc(task.priority)}">${esc(priority(task.priority))}</small>`:''}
      <h3>${esc(task?.title??tr('focus_free_session'))}</h3></div>
      <div class="focus-dial"><svg viewBox="0 0 236 236" fill="none" aria-hidden="true">
        <circle cx="118" cy="118" r="115" stroke="var(--line)" stroke-width=".75"/>
        <circle class="focus-arc" cx="118" cy="118" r="115" stroke="var(--accent)" stroke-width="3" stroke-linecap="round" pathLength="1" stroke-dasharray="1" stroke-dashoffset="1" transform="rotate(-90 118 118)"/>
      </svg><div><b data-timer>${initial}</b><small class="focus-status" aria-live="polite">${esc(status)}</small></div></div>
      ${mode==='TWO_MIN_STARTER'&&timer?`<section class="focus-prompt" hidden><p>${esc(tr('focus_prompt_continue_desc'))}</p>${btn('execcontinue',tr('focus_btn_continue_pomodoro'),{id:task?.id??''})}</section>`:''}
    </div><div class="focus-controls">${overlayTool('cd_reset_timer','focusreset','reset',task?.id??'')}
      ${pause}${timer?`<div class="focus-restart" hidden>${start}</div>`:start}
      ${task&&!task.isCompleted?overlayTool('cd_complete_task','complete','check',task.id):''}</div></section>`;
}

export function updateOverlayClock(modal,seconds,target) {
  const focus=modal.querySelector('.single-focus');
  if(!focus)return;
  const stopwatch=focus.dataset.mode==='STOPWATCH', finished=!stopwatch && seconds>=target;
  const progress=stopwatch?(seconds%60)/60:Math.min(1,seconds/target);
  focus.querySelector('.focus-arc').style.strokeDashoffset=String(1-progress);
  if(!finished)return;
  const status=focus.querySelector('.focus-status'), starter=focus.dataset.mode==='TWO_MIN_STARTER';
  const message=tr(starter?'focus_status_two_min_done':'focus_status_pomodoro_done');
  if(status.textContent!==message)status.textContent=message;
  status.classList.add('finished');
  const prompt=focus.querySelector('.focus-prompt');
  if(prompt)prompt.hidden=false;
  const pause=focus.querySelector('[data-action=pausefocus]'),restart=focus.querySelector('.focus-restart');
  if(pause)pause.hidden=true;
  if(restart)restart.hidden=false;
}

let toastObserver;
export function mountAndroidOverlay(modal) {
  toastObserver?.disconnect();
  const triage=modal.querySelector('.triage-screen');
  if(!triage)return;
  const toast=document.querySelector('#toast');
  if(toast) {
    const mirror=()=>{
      const host=triage.querySelector('.triage-undo');
      if(!host)return;
      host.replaceChildren(...(toast.querySelector('[data-action=undo]')?[...toast.childNodes].map(n=>n.cloneNode(true)):[]));
    };
    mirror();toastObserver=new MutationObserver(mirror);
    toastObserver.observe(toast,{childList:true,subtree:true});
  }
  const card=triage.querySelector('.triage-card'),hint=triage.querySelector('.triage-hint');
  if(!card)return;
  const date=triage.querySelector('input[name=due]');
  date.addEventListener('change',()=>{if(date.value && date.value!==date.dataset.prior)date.form.requestSubmit();});
  const choice=(x,y,threshold)=>y< -threshold && Math.abs(y)>Math.abs(x)?'today':x>threshold?'tomorrow':x< -threshold?'skip':'';
  let start;
  function reset() {
    start=null;card.classList.remove('is-moving');
    card.style.removeProperty('transform');card.removeAttribute('data-gesture');
    hint.textContent=tr('triage_gesture_hint');
  }
  card.addEventListener('pointerdown',e=>{
    if(!e.isPrimary || e.button!==0)return;
    start=[e.clientX,e.clientY];card.setPointerCapture(e.pointerId);card.classList.add('is-moving');
  });
  card.addEventListener('pointermove',e=>{
    if(!start||!e.isPrimary)return;
    const x=e.clientX-start[0],y=e.clientY-start[1],chosen=choice(x,y,110);
    card.style.transform=`translate(${x}px,${y}px) rotate(${Math.max(-8,Math.min(8,x/35))}deg)`;
    if(card.dataset.gesture===chosen)return;
    card.dataset.gesture=chosen;
    hint.textContent=tr(chosen?'triage_action_'+chosen:'triage_gesture_hint');
  });
  card.addEventListener('pointerup',e=>{
    if(!start||!e.isPrimary)return;
    const chosen=choice(e.clientX-start[0],e.clientY-start[1],130);
    reset();
    if(chosen)triage.querySelector('[data-action="triageaction"][data-id="'+chosen+'"]').click();
  });
  card.addEventListener('pointercancel',reset);card.addEventListener('lostpointercapture',reset);
}
