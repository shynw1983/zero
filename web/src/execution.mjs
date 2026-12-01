import {btn, esc, tr} from './ui.mjs';
import {rollingEstimationBias, runway, triageItems} from './model.mjs';
import {quickCapsule} from './quick-input.mjs';

const glyphs = {
  palette: '<path d="M12 3a9 9 0 0 0 0 18h1.1a2.3 2.3 0 0 0 1.6-3.9 1.05 1.05 0 0 1 .75-1.8h1.4A4.2 4.2 0 0 0 21 11a8.5 8.5 0 0 0-9-8Z" fill="currentColor"/><g fill="var(--surface,#141417)"><circle cx="7.4" cy="10.4" r="1.4"/><circle cx="11" cy="7.2" r="1.4"/><circle cx="15.7" cy="8.2" r="1.4"/><circle cx="17.6" cy="12" r="1.3"/></g>',
  pause: '<path d="M7.5 5v14M16.5 5v14" stroke="currentColor" stroke-width="4.5"/>',
  skip: '<path d="m5 5 10 7-10 7zm11.5 0h2v14h-2z" fill="currentColor"/>',
  start: '<path d="m6.5 4 12 8-12 8z" fill="currentColor"/>'
};
const glyph = name => '<svg class="icon" viewBox="0 0 24 24" aria-hidden="true">' + glyphs[name] + '</svg>';

function actionButton(action, label, {id='', symbol, cls='', only=false}={}) {
  return '<button type="button" data-action="'+esc(action)+'" data-id="'+esc(id)+'" class="'+esc(cls)+'" aria-label="'+esc(label)+'">'+
    (symbol?glyph(symbol):'')+(only?'':'<span>'+esc(label)+'</span>')+'</button>';
}

function header(theme, queue, activeId, triageCount) {
  const title=tr(theme==='monolith'?'now_monolith':'now_header_title');
  const index=queue.findIndex(task=>task.id===activeId);
  return `<header class="exec-header">
    <div class="exec-heading"><i aria-hidden="true"></i><h1>${esc(title)}</h1>
    ${index<0?'':`<small data-exec-counter>${counter(index,queue.length)}</small>`}</div>
    <div class="exec-tools">
      ${triageCount?btn('triage',tr('now_triage_pill',triageCount),{art:'triage',cls:'exec-triage'}):''}
      ${actionButton('themes',tr('cd_switch_execute_theme'),{symbol:'palette',cls:'exec-tool exec-palette',only:true})}
      ${btn('settings',tr('cd_open_settings'),{art:'gear',cls:'exec-tool',only:true})}
    </div></header>`;
}
const counter=(index,total)=>String(index+1).padStart(2,'0')+' / '+String(total).padStart(2,'0');

function emptyState(triageCount,showGuide=false) {
  return `<div class="exec-empty"><h2>${esc(tr('now_empty_title'))}</h2><p>${esc(tr('now_empty_desc'))}</p>
    <div class="exec-empty-actions">${triageCount?btn('triage',tr('now_start_triage'),{cls:'exec-primary'}):''}
    ${btn('nav',tr('now_open_vault'),{id:'all'})}${showGuide?btn('openGuide',tr('onboarding_open_guide'),{cls:'exec-guide'}):''}</div></div>`;
}

function folderBadge(folders, id) {
  const folder=folders.get(id);
  if(!folder) return '';
  const names=[folder.name],seen=new Set([folder.id]);
  let parent=folders.get(folder.parentId);
  while(parent && !seen.has(parent.id)) {
    seen.add(parent.id); names.unshift(parent.name); parent=folders.get(parent.parentId);
  }
  const dot=/^#[0-9a-f]{6}$/i.test(folder.colorHex)?`<i style="background:${folder.colorHex}"></i>`:'';
  return `${dot}<span>${esc(names.join(' / '))}</span>`;
}
const minutes=n=>n>=60?Math.floor(n/60)+'h'+(n%60?n%60+'m':''):Math.max(0,n)+'m';

function timerTools(task,timer) {
  const id=task.id,running=Boolean(timer.start);
  return `<div class="exec-timer" data-mode="${esc(timer.mode)}">
    <button type="button" data-action="focus" data-id="${esc(id)}" aria-label="${esc(tr('web_focus'))}"><b data-timer></b></button>
    ${timer.mode==='STOPWATCH'?'':'<div class="exec-progress"><i></i></div>'}
    <div class="exec-timer-actions">${btn('finishfocus',tr('now_exit_flow'),{id,art:'close',only:true,cls:'exec-exit'})}
    ${actionButton('pausefocus',tr(running?'focus_btn_pause':'focus_btn_resume'),{id,symbol:running?'pause':'start',cls:'exec-pause',only:true})}
    ${timer.mode==='TWO_MIN_STARTER'?btn('execcontinue',tr('focus_btn_continue_pomodoro'),{id,cls:'exec-continue'}):''}
    ${btn('complete',tr('cd_complete_task'),{id,art:'check',only:true,cls:'exec-primary'})}</div></div>`;
}

export function updateExecutionClock(root, seconds, limit) {
  for(const timer of root.querySelectorAll('.exec-timer')) {
    const ratio=Number.isFinite(limit)?Math.min(1,Math.max(0,seconds/limit)):0;
    timer.style.setProperty('--timer-fraction',String(ratio));
    timer.classList.toggle('is-prompt',timer.dataset.mode==='TWO_MIN_STARTER' && ratio>=1);
  }
}

function monolith(task, context, timer, triageCount, showGuide=false, aiReady=false) {
  if(!task) return '<section class="exec-monolith">'+emptyState(triageCount,showGuide)+'</section>';
  const id=esc(task.id), folder=folderBadge(context.folders,task.folderId), parent=context.tasks.get(task.parentTaskId);
  const flowing=timer?.taskId===task.id;
  const estimate=Number(task.estimatedMinutes);
  const effort=estimate===5?'micro':estimate===25?'medium':estimate>=60?'heavy':'unset';
  const nudge=!flowing&&(task.deferCount??0)>=3?`<button type="button" class="anti-procrastination-nudge" data-action="${aiReady?'breakdown':'monoactions'}" data-id="${id}">${esc(tr('anti_procrastination_nudge',task.deferCount))}</button>`:'';
  return `<section class="exec-monolith ${flowing?'flowing':''}" data-exec-task="${id}" data-effort="${effort}">
    <div class="mono-center">
      ${folder||estimate?`<small class="exec-caption">${folder}${folder&&estimate?' · ':''}${estimate?esc(estimate+'m'):''}</small>`:''}
      <div class="mono-titles">${parent?`<p class="exec-parent">↳ ${esc(parent.title)}</p>`:''}
        ${btn('monoactions',task.title,{id:task.id,cls:'mono-title'})}</div>
      ${flowing?timerTools(task,timer):(task.firstStep?`<p class="mono-step">${esc(task.firstStep)}</p>`:'')+nudge}
    </div>
    ${flowing?'':`<p class="mono-hint">${esc(tr('monolith_gesture_hint'))}</p>`}
  </section>`;
}

function runwayTask(task, offset, duration, activeId, over, context, timer, index, aiReady=false) {
  const active=task.id===activeId,folder=folderBadge(context.folders,task.folderId),parent=context.tasks.get(task.parentTaskId);
  const height=duration<=5?48:duration<=15?60:duration<=30?82:124;
  const props=`data-runway-id="${esc(task.id)}" data-index="${index}" class="runway-row ${active?'is-active':''} ${over?'is-over':''}" style="--row-height:${height}px"`;
  const flowing=timer?.taskId===task.id;
  const nudge=!flowing&&(task.deferCount??0)>=3?`<button type="button" class="anti-procrastination-nudge" data-action="${aiReady?'breakdown':'task'}" data-id="${esc(task.id)}">${esc(tr('anti_procrastination_nudge',task.deferCount))}</button>`:'';
  return `<div ${props}>
    <span class="runway-axis">${minutes(offset)}</span>
    <article class="runway-block"><div class="runway-line">
      <i class="runway-priority" data-priority="${esc(task.priority)}"></i>
      <button type="button" class="runway-title" data-action="task" data-id="${esc(task.id)}"><span>${esc(task.title)}</span>
      ${parent?`<small class="exec-parent">↳ ${esc(parent.title)}</small>`:''}</button>
      ${folder?`<small class="runway-folder exec-caption">${folder}</small>`:''}
      <span class="runway-duration"><span class="runway-now">● ${esc(tr('mode_now'))} · </span>${minutes(duration)}</span>
    </div>${nudge}<div class="runway-actions">
    ${flowing?timerTools(task,timer):
      actionButton('execstarter',tr('detail_start_2min'),{id:task.id,symbol:'start',cls:'start'})+
      actionButton('skip',tr('now_skip_card'),{id:task.id,symbol:'skip',cls:'skip',only:false})+
      btn('complete',tr('now_hold_complete'),{id:task.id,art:'check',cls:'hold'})}
    </div></article></div>`;
}

function realityPaceHtml(allocated, capacity, bias) {
  if(!bias || allocated<=0) return '';
  const realistic=Math.max(1,Math.round(allocated*bias.multiplier));
  const biasLabel=bias.biasPercent>0?'+'+bias.biasPercent+'%':bias.biasPercent+'%';
  const overBudget=realistic>capacity && allocated<=capacity;
  const label=tr(overBudget?'runway_reality_over_capacity':'runway_reality_adjusted',minutes(realistic),overBudget?minutes(capacity):biasLabel);
  return `<div class="runway-reality ${overBudget?'is-over':''}">${esc(label)}</div>`;
}

function runwayStage(queue, activeId, context, timer, triageCount, capacity, showGuide=false, bias=null, aiReady=false) {
  if(!queue.length) return '<section class="exec-runway">'+emptyState(triageCount,showGuide)+'</section>';
  let sum=0, limitPlaced=false;
  const limitRail=`<div class="runway-limit"><span>${esc(tr('runway_limit_label',minutes(capacity)))}</span></div>`;
  const slots=[];
  for(const [index,item] of queue.entries()) {
    const duration=Math.max(1,Number(item.estimatedMinutes)||15),over=sum+duration>capacity;
    if(over && !limitPlaced) {slots.push(limitRail);limitPlaced=true;}
    slots.push(runwayTask(item,sum,duration,activeId,over,context,timer,index,aiReady));
    sum+=duration;
  }
  if(!limitPlaced) slots.push(sum===capacity?limitRail:`<div class="runway-footer"><i></i>${esc(tr('runway_capacity_summary',minutes(sum),minutes(capacity),minutes(capacity-sum)))}</div>`);
  const pace=realityPaceHtml(sum,capacity,bias);
  if(pace) slots.push(pace);
  return `<section class="exec-runway"><div class="runway-track"><div class="runway-scroll">${slots.join('')}</div><div class="runway-reticle" aria-hidden="true"></div></div></section>`;
}

export function executionView(state,u,cfg={}) {
  const db=state.backup,queue=runway(db.tasks,u).queue;
  const theme=state.prefs.execution==='runway'?'runway':'monolith';
  const task=queue.find(item=>item.id===u.executionFocus)??queue[0];
  const triageCount=triageItems(db.tasks).length;
  const context={folders:new Map(db.folders.map(f=>[f.id,f])),tasks:new Map(db.tasks.map(t=>[t.id,t]))};
  const showGuide=!state.prefs.onboardingDone && !db.tasks.some(t=>!t.isDeleted);
  const aiReady=Boolean(cfg?.ai?.apiKey);
  const bias=rollingEstimationBias(db);
  const stage=theme==='runway'?runwayStage(queue,task?.id,context,state.timer,triageCount,state.prefs.capacity,showGuide,bias,aiReady):monolith(task,context,state.timer,triageCount,showGuide,aiReady);
  return `<div class="native-execution ${theme==='runway'?'runway-theme':'monolith-theme'} ${task&&state.timer?.taskId===task.id?'exec-flowing':''}">
    ${header(theme,queue,task?.id,triageCount)}${stage}<div class="exec-dock">${quickCapsule(u,{plans:true})}</div></div>`;
}

export function executionTaskActions(task) {
  const id=task.id;
  const tier=[[5,'5','micro'],[25,'25','medium'],[60,'60','heavy'],[120,'120','extended']];
  return `<div class="mono-sheet"><div class="mono-sheet-links">
    ${btn('breakdown',tr('detail_ai_breakdown_btn'),{art:'bolt',id,only:true})}
    ${btn('task',tr('cd_open_task_detail'),{art:'arrow',id,only:true})}</div>
    <form data-form="execoptions" data-id="${esc(id)}">
      <fieldset class="exec-tiers"><legend>${esc(tr('detail_effort'))}</legend>${tier.map(([n,key,label])=>`<label><input type="radio" name="estimatedMinutes" value="${n}" ${task.estimatedMinutes===n?'checked':''}><span>${esc(tr('effort_duration_'+key))} · ${esc(tr('effort_'+label))}</span></label>`).join('')}
        <label class="exec-effort-none"><input type="radio" name="estimatedMinutes" value="" ${task.estimatedMinutes==null?'checked':''}><span>${esc(tr('plan_unset'))}</span></label>
        ${task.estimatedMinutes!=null&&!tier.some(([n])=>n===task.estimatedMinutes)?`<label><input type="radio" name="estimatedMinutes" value="${esc(task.estimatedMinutes)}" checked><span>${esc(minutes(task.estimatedMinutes))}</span></label>`:''}</fieldset>
      <label class="mono-step-field"><span>${esc(tr('now_first_step_label'))}</span><input type="text" name="firstStep" value="${esc(task.firstStep??'')}" placeholder="${esc(tr('now_first_step_placeholder'))}"></label>
      ${task.firstStep&&!task.firstStepCompleted?btn('firststep',task.firstStep,{art:'check',id}):''}
      <button type="submit">${esc(tr('action_save'))}</button>
    </form><div class="mono-sheet-actions">
      ${actionButton('skip',tr('now_skip_card'),{symbol:'skip',id})}
      ${actionButton('execstarter',tr('detail_start_2min'),{symbol:'start',id})}
      ${btn('complete',tr('now_hold_complete'),{id,art:'check'})}
      ${btn('focus',tr('web_focus'),{id,art:'clock'})}
    </div></div>`;
}

// Runway uses a centered, independently scrolling list. Expanding just the selected
// block keeps every other block's height proportional to the estimated effort.
function mountRunway(view, u, dispatch) {
  const scroll=view.querySelector('.runway-scroll');
  if(!scroll) return;
  const rows=[...scroll.querySelectorAll('[data-runway-id]')], label=view.querySelector('[data-exec-counter]');
  let current=rows.find(row=>row.classList.contains('is-active'))??rows[0];
  let settle;
  const distance=row=>{
    const bounds=row.getBoundingClientRect(), rail=scroll.getBoundingClientRect();
    return bounds.top+bounds.height/2-(rail.top+scroll.clientHeight/2);
  };
  function center(row,smooth=false) {
    scroll.scrollBy({top:distance(row),behavior:smooth && !matchMedia('(prefers-reduced-motion: reduce)').matches?'smooth':'instant'});
  }
  function activate(row) {
    if(row===current) return;
    current.classList.remove('is-active');current=row;current.classList.add('is-active');
    u.executionFocus=current.dataset.runwayId;
    label.textContent=counter(Number(current.dataset.index),rows.length);
    center(current);
  }
  const align=()=>center(current);
  requestAnimationFrame(()=>{if(view.isConnected)align();});
  scroll.addEventListener('scroll',()=>{
    clearTimeout(settle);
    settle=setTimeout(()=>{
      if(!view.isConnected || !scroll.clientHeight) return;
      const closest=rows.reduce((a,b)=>Math.abs(distance(a))<=Math.abs(distance(b))?a:b);
      activate(closest);
    },110);
  },{passive:true});
  scroll.addEventListener('click',event=>{
    const row=event.target.closest('[data-runway-id]');
    if(!row) return;
    if(row===current) {
      if(event.target.closest('.runway-block') && !event.target.closest('button')) dispatch('task',row.dataset.runwayId);
      return;
    }
    event.stopPropagation(); event.preventDefault();
    center(row,true);
  },true);
}

function mountMonolith(view, state, u, dispatch) {
  const stage=view.querySelector('.exec-monolith[data-exec-task]');
  if(!stage||stage.classList.contains('flowing'))return;
  const id=stage.dataset.execTask, queue=runway(state.backup.tasks,u).queue;
  let press, delay, suppressClick=false;
  function release(){clearTimeout(delay);press=null;stage.classList.remove('charging');}
  stage.addEventListener('pointerdown',event=>{
    if(!event.isPrimary || event.button!==0)return;
    release();
    suppressClick=false;
    press={x:event.clientX,y:event.clientY,start:performance.now(),moved:false};
    delay=setTimeout(()=>{
      stage.classList.add('charging');
      delay=setTimeout(()=>{
        if(!view.isConnected) return;
        suppressClick=true;release();dispatch('execstarter',id);
      },260);
    },95);
  });
  stage.addEventListener('pointermove',event=>{
    if(!press || !event.isPrimary)return;
    if(Math.hypot(event.clientX-press.x,event.clientY-press.y)>18){
      press.moved=true;clearTimeout(delay);stage.classList.remove('charging');
    }
  });
  stage.addEventListener('pointerup',event=>{
    if(!press||!event.isPrimary)return;
    const dx=event.clientX-press.x,dy=event.clientY-press.y,elapsed=Math.max(1,performance.now()-press.start);
    const moved=press.moved;
    release();
    if(!moved||Math.abs(dy)>=Math.abs(dx)||queue.length<2) return;
    if(Math.abs(dx)>=72 || (Math.abs(dx)>=25 && Math.abs(dx/elapsed)>=0.75)){
      suppressClick=true;
      const index=queue.findIndex(t=>t.id===id);
      dispatch('execselect',queue[(index+(dx<0?1:-1)+queue.length)%queue.length].id);
    }
  });
  stage.addEventListener('pointerleave',event=>{if(event.pointerType==='mouse')release();});
  stage.addEventListener('pointercancel',release);
  stage.addEventListener('click',event=>{if(suppressClick){suppressClick=false;event.preventDefault();event.stopPropagation();}},true);
}

/** Wire the stage after inserting executionView into root. */
export function mountExecution(root, state, u, dispatch) {
  const view=root.querySelector('.native-execution');
  if(!view)return;
  mountRunway(view,u,dispatch);
  mountMonolith(view,state,u,dispatch);
}
