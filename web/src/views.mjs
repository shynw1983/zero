import {tr,esc,icon,btn,formLabel,input,select,textArea,fmtDate,clockTime,minute,priority,named,pathsFor,checklist,lang} from './ui.mjs';
import {runway,dateKey,localDay,overdue,triageItems,treeRows} from './model.mjs';
import {navigationUrl} from './integrations.mjs';
export const pages={now:['web_now','now'],all:['nav_all_tasks','all'],inbox:['nav_inbox','inbox'],today:['nav_today','today'],tomorrow:['nav_tomorrow','cal'],week:['nav_next_7_days','cal'],calendar:['nav_calendar','cal'],matrix:['nav_matrix','matrix'],review:['weekly_review_title','review'],trash:['nav_trash','trash']};
export const priorityChoices=[1,2,3,4].map(i=>[i,()=>priority(i)]);
const active=db=>db.tasks.filter(t=>!t.isDeleted);
const titleOf=(db,u)=>pages[u.page] ? tr(pages[u.page][0]) : (db[u.page==='folder'?'folders':'tags'].find(r=>r.id===u.scope)?.name??tr('web_vault'));
const tally=(n)=>String(n).padStart(2,'0');
function navLink(key,label,art,count,u) {
  return `<button type="button" data-action="nav" data-id="${esc(key)}" class="navitem ${key===u.page?'active':''}" ${key===u.page?'aria-current="page"':''}>${icon(art)}<span>${esc(label)}</span>${count==null?'':`<small>${count}</small>`}</button>`;
}
function sideTree(db,table,u) {
  const tag=table==='tags',key=tag?'tag':'folder',children=new Map();
  for(const row of named(db[table])) {
    const p=row.parentId??null;
    if(!children.has(p)) children.set(p,[]);
    children.get(p).push(row);
  }
  function level(id,depth) {
    return (children.get(id)??[]).map(r=>`<div data-droptype="${key}" data-group="${esc(r.id)}" class="treerow ${u.page===key&&u.scope===r.id?'active':''}" style="--depth:${Math.min(depth,5)}">
      ${btn('scope',r.name,{id:key+':'+r.id,art:key,cls:'treeopen'})}<button type="button" class="grip" data-grab="${esc(r.id)}" data-kind="${key}" data-action="editgroup" data-id="${key}:${esc(r.id)}" aria-label="${esc(tr('cd_drag_reorder')+' · '+r.name)}">${icon('more')}</button></div>${r.isExpanded===false?'':level(r.id,depth+1)}`).join('');
  }
  return `<div class="sectionlabel" data-droptype="${key}"><span>${esc(tr(tag?'section_tags':'section_folders'))}</span>${btn('newgroup',tr(tag?'cd_create_root_tag':'cd_create_root_folder'),{id:key,art:'plus',only:true})}</div>${level(null,0)}`;
}
export function sidebar(db,u,version) {
  const tasks=active(db).filter(t=>!t.isCompleted);
  return `<aside class="side"><div class="brand"><img src="/art/favicon.svg" width="34" height="34" alt=""><b>ZERO</b></div>
    <div class="sidenav"><div class="sectionlabel">${esc(tr('web_workspace'))}</div>
    ${Object.entries(pages).map(([key,[label,art]])=>navLink(key,tr(label),art,key==='inbox'?tasks.filter(t=>!t.folderId&&!t.parentTaskId).length:null,u)).join('')}
    ${sideTree(db,'folders',u)}${sideTree(db,'tags',u)}</div>
    <div class="sidefoot">${btn('settings',tr('web_settings'),{art:'gear'})}<small>v${esc(version)}</small></div></aside>`;
}
export function taskRow(t,db,u) {
  const edit=btn('task',t.title,{id:t.id,cls:'rowtitle'});
  const meta=[!t.parentTaskId && t.projectStartMonth,t.plannedDate && tr('quick_plan_date',t.plannedDate),t.dueDate!=null && tr('quick_deadline_date',fmtDate(t.dueDate)),t.priority<4 && priority(t.priority),db.folders.find(f=>f.id===t.folderId)?.name].filter(Boolean).join(' · ');
  const choice=u.batch ? btn('choose',tr('list_select'),{id:t.id,only:true,art:u.chosen.has(t.id)?'check':'',cls:'check'}) :
    t.isDeleted ? btn('restore',tr('action_restore'),{id:t.id,art:'trash',only:true}) : btn('complete',tr(t.isCompleted?'cd_reopen_task':'now_hold_complete'),{id:t.id,art:t.isCompleted?'check':'',only:true,cls:'check'});
  return `<div class="taskrow ${t.isCompleted?'done':''} ${u.selected===t.id?'selected':''}">${choice}<div class="taskbody">${edit}${meta?`<small>${esc(meta)}</small>`:''}</div>${t.isDeleted?btn('purge',tr('action_delete_forever'),{id:t.id,art:'close',only:true}):''}</div>`;
}
function budget(result,prefs,db) {
  const done=active(db).filter(t=>t.completedAt!=null && dateKey(t.completedAt)===dateKey()).length;
  const focused=Math.round(db.focusSessions.filter(s=>!s.isDeleted && dateKey(s.completedAt)===dateKey()).reduce((n,s)=>n+s.durationSeconds,0)/60);
  const percent=Math.min(100,Math.round(100*result.scheduled/prefs.capacity));
  return `<section class="panel metrics"><div class="panelhead">${icon('review')}<h2>${esc(tr('web_overview'))}</h2></div>
    <div class="budget"><span>${esc(tr('web_scheduled'))}</span><div class="metric"><strong>${result.scheduled}</strong><small>/ ${esc(tr('web_min',prefs.capacity))}</small></div><div class="ruler" role="meter" aria-label="${esc(tr('web_budget'))}" aria-valuemin="0" aria-valuemax="${prefs.capacity}" aria-valuenow="${Math.min(prefs.capacity,result.scheduled)}"><i style="width:${percent}%"></i></div>${result.overdue?`<small>${esc(tr('section_overdue_tasks'))} · ${esc(tr('web_min',result.overdue))}</small>`:''}</div>
    <div class="stat"><span>${esc(tr('web_done'))}</span><b>${tally(done)}</b></div>
    <div class="stat"><span>${esc(tr('web_focus_time'))}</span><b>${esc(tr('web_min',focused))}</b></div></section>`;
}
export function nowView(state,u) {
  const {backup:db,prefs}=state,result=runway(db.tasks,u),current=result.queue[0],remaining=result.queue.slice(1);
  const triage=triageItems(db.tasks);
  return `<div class="nowgrid"><div class="stack"><section class="focuscard ${esc(prefs.execution)}">
    <div class="cardcap">${icon('now')}<span>${esc(tr('web_current'))}</span><b>${esc(prefs.execution.toUpperCase())}</b></div>
    <img class="orbit" src="/art/orbit.svg" alt=""><div class="focuscopy"><h2>${esc(current?.title??tr('web_clear'))}</h2><p>${esc(current?([priority(current.priority),current.estimatedMinutes?tr('web_min',current.estimatedMinutes):'',db.folders.find(f=>f.id===current.folderId)?.name].filter(Boolean).join(' · ')):tr('web_clear_hint'))}</p></div>
    ${current?.firstStep && !current.firstStepCompleted?btn('firststep',current.firstStep,{id:current.id,art:'bolt',cls:'tiny'}):''}
    <div class="cardactions">${current?btn('complete',tr('now_hold_complete'),{id:current.id,art:'check',cls:'primary'})+btn('task',tr('cd_open_task_detail'),{id:current.id}):btn('capture',tr('web_add'),{art:'plus',cls:'primary'})+btn('nav',tr('web_browse'),{id:'all'})}
    ${result.queue.length>1?btn('skip',tr('now_skip_card'),{id:current.id}):''}</div></section>
    ${prefs.execution==='atlas'?atlasView(db,u):''}
    ${prefs.execution==='runway'&&result.queue.length?`<section class="panel pad"><div class="panelhead"><h2>${tr('web_queue')}</h2></div><div class="effortline">${result.queue.map(t=>btn('task',t.title,{id:t.id,attr:`style="flex-grow:${Math.max(1,Number(t.estimatedMinutes)||15)}" title="${esc(tr('web_min',t.estimatedMinutes??15))}"`})).join('')}</div></section>`:''}
    <section class="panel"><div class="panelhead">${icon('sort')}<h2>${esc(tr('web_next'))}</h2><small>${tally(remaining.length)}</small></div>
    ${remaining.length?remaining.map(t=>taskRow(t,db,u)).join(''):`<div class="emptyline">${icon('all')}${esc(tr('web_queue_empty'))}</div>`}</section></div>
    <div class="stack">${budget(result,prefs,db)}<div class="panel shortcutpanel">${btn('triage',tr('now_start_triage'),{art:'triage'})}<b>${tally(triage.length)}</b></div>
    <div class="panel shortcutpanel">${btn('focus',tr('web_focus'),{art:'clock',id:current?.id??''})}${state.timer?'<b data-timer></b>':''}</div></div></div>`;
}
export function atlasGroups(db,u) {
  const todayIds=new Set(runway(db.tasks).queue.map(t=>t.id));
  const tasks=active(db).filter(t=>!t.isCompleted && (!u.atlasToday || todayIds.has(t.id)));
  const places=db.tagPlaces.filter(p=>p.isEnabled!==false && db.tags.some(t=>t.id===p.tagId&&t.isPlaceTag&&!t.isDeleted));
  const linked=places.map(p=>({p,tasks:tasks.filter(t=>db.taskTagCrossRefs.some(r=>r.taskId===t.id&&r.tagId===p.tagId))})).filter(g=>g.tasks.length);
  return linked;
}
export function atlasView(db,u) {
  const linked=atlasGroups(db,u);
  const chosen=linked.find(g=>g.p.id===u.place)??linked[0];
  const controls=`<div class="wrap">${btn('atlasscope',tr(u.atlasToday?'atlas_scope_today':'atlas_scope_all'))}${btn('atlaslocate',tr('atlas_recenter'),{art:'pin',only:true})}${btn('mapsettings',tr('atlas_map_settings'),{art:'gear',only:true})}</div>`;
  if(!chosen) return `<section class="panel pad"><h2>${tr('atlas_empty_title')}</h2>${controls}${btn('newgroup',tr('cd_create_root_tag'),{id:'tag',art:'plus'})}</section>`;
  const {p}=chosen;

  return `<section class="panel pad"><h2>${tr('web_places')}</h2>${controls}<div class="wrap">${linked.map(g=>btn('atlasplace',g.p.label,{id:g.p.id,art:'pin',cls:g===chosen?'active':''})).join('')}</div>
  <div id="atlas-map"></div><div data-map-status class="hint" role="status"></div>
  <div class="wrap">${['apple','google','amap'].map(provider=>`<a target="_blank" rel="noopener noreferrer" href="${esc(navigationUrl(p,provider))}">${esc(provider==='apple'?'Apple Maps':tr(provider==='amap'?'atlas_amap_title':'atlas_map_google'))}</a>`).join('')}</div>
  ${chosen.tasks.map(t=>taskRow(t,db,u)).join('')}</section>`;
}
export function listTasks(db,u) {
  const today=dateKey(),criteria=u.filters??{},search=u.search.toLocaleLowerCase();
  const tags=new Set(db.taskTagCrossRefs.filter(r=>r.tagId===u.scope).map(r=>r.taskId));
  return db.tasks.filter(t=>Boolean(t.isDeleted)===(u.page==='trash')).filter(t=>{
    if(u.page==='inbox' && (t.folderId||t.parentTaskId)) return false;
    if(u.page==='folder' && t.folderId!==u.scope || u.page==='tag' && !tags.has(t.id)) return false;
    if(u.page==='today' && !(t.plannedDate===today || (t.dueDate!=null && dateKey(t.dueDate)===today) || overdue(t))) return false;
    if(u.page==='tomorrow' || u.page==='week'){
      const start=dateKey(localDay(u.page==='tomorrow'?1:0)),end=dateKey(localDay(u.page==='tomorrow'?2:7));
      if(![t.plannedDate,t.dueDate!=null?dateKey(t.dueDate):null].some(d=>d&&d>=start&&d<end))return false;
    }
    if(criteria.status==='open' && t.isCompleted || criteria.status==='done' && !t.isCompleted) return false;
    if(criteria.priority && t.priority!==+criteria.priority) return false;
    if(criteria.date==='late'&&!overdue(t) || criteria.date==='none'&&(t.dueDate!=null||t.plannedDate)) return false;
    return !search || (t.title+' '+t.description).toLocaleLowerCase().includes(search);
  }).sort((a,b)=>Number(a.isCompleted)-Number(b.isCompleted) ||
    (u.sort==='priority'?a.priority-b.priority:u.sort==='due'?(a.dueDate??Infinity)-(b.dueDate??Infinity):u.sort==='month'?(a.parentTaskId?'':a.projectStartMonth??'').localeCompare(b.parentTaskId?'':b.projectStartMonth??''):u.sort==='created'?b.createdAt-a.createdAt:0) || a.sortOrder-b.sortOrder);
}
export function calendarView(db,u) {
  const date=new Date(u.day+'T12:00'),mode=u.calMode??'month';
  const first=mode==='month'?new Date(date.getFullYear(),date.getMonth(),1,12):date;
  const offset=(first.getDay()+6)%7, start=localDay(-offset,first);
  const count=mode==='month'?Math.ceil((new Date(date.getFullYear(),date.getMonth()+1,0).getDate()+offset)/7)*7:7;
  const items=active(db),onDay=(t,day)=>t.plannedDate===day || (t.dueDate!=null && dateKey(t.dueDate)===day);
  const selected=items.filter(t=>onDay(t,u.day)).sort((a,b)=>(a.plannedStartMinute??-1)-(b.plannedStartMinute??-1));
  const tabs=['month','week','day'].map(v=>btn('calmode',tr('cal_mode_'+v),{id:v,cls:mode===v?'active':''})).join('');
  const days=Array.from({length:count},(_,i)=>{
    const d=localDay(i,start),key=dateKey(d),n=items.filter(t=>onDay(t,key)).length;
    return btn('day',String(d.getDate()),{id:key,cls:[key===u.day?'active':'',n?'occupied':'',d.getMonth()!==date.getMonth()?'othermonth':''].join(' '),attr:`title="${esc(tr('web_task_count',n))}"`});
  }).join('');
  const header=`<section class="panel pad"><div class="wrap">${tabs}</div><div class="panelhead"><h2>${esc(fmtDate(date,{year:'numeric',month:'long'}))}</h2>${btn('calstep',tr('cd_prev_period'),{id:'-1',art:'prev',only:true})}${btn('calstep',tr('cd_next_period'),{id:'1',art:'arrow',only:true})}${btn('day',tr('nav_today'),{id:dateKey()})}</div>
    <div class="calendar">${Array.from({length:7},(_,i)=>`<small>${esc(fmtDate(localDay(i,start),{weekday:'narrow'}))}</small>`).join('')}${days}</div></section>`;
  const agenda=selected.map(t=>`<div class="agendaitem"><small>${esc(t.plannedDate===u.day?clockTime(t.plannedStartMinute)||tr('web_all_day'):tr('deadline'))}</small>${taskRow(t,db,u)}</div>`).join('');
  const slots=mode!=='day'?'':Array.from({length:24},(_,hour)=>{
    const time=clockTime(hour*60);
    const tasks=selected.filter(t=>t.plannedDate===u.day && t.plannedStartMinute!=null && Math.floor(t.plannedStartMinute/60)===hour);
    return `<div class="timeslot">${btn('schedule',time,{id:time,attr:`title="${esc(tr('calendar_plan_slot',time))}"`})}<div>${tasks.map(t=>taskRow(t,db,u)).join('')}</div></div>`;
  }).join('');
  return header+`<section class="panel"><div class="panelhead"><h2>${esc(fmtDate(date,{weekday:'short',month:'short',day:'numeric'}))}</h2>${btn('schedule',tr('calendar_plan_slot',u.day),{art:'plus',only:true})}</div>${agenda||`<p class="emptyline">${tr('cal_day_empty')}</p>`}${slots}</section>`;
}

function weeklyView(db,u) {
  const today=localDay(), start=localDay(-((today.getDay()+6)%7));
  const items=active(db),completed=items.filter(t=>t.completedAt>=+start).length;
  const minutes=Math.round(db.focusSessions.filter(s=>!s.isDeleted && s.completedAt>=+start).reduce((sum,s)=>sum+s.durationSeconds,0)/60);
  const projects=items.filter(t=>!t.parentTaskId && treeRows(items,t.id).some(row=>overdue(row)));
  return `<section class="panel pad"><div class="eyebrow">${esc(fmtDate(start))} — ${esc(fmtDate(localDay(6,start)))}</div><h2>${esc(tr('weekly_review_summary',completed,minutes))}</h2></section>${[['weekly_review_projects',projects],['weekly_review_deferred',items.filter(t=>!t.isCompleted && t.deferCount>=2)]].map(([key,list])=>`<section class="panel"><div class="panelhead"><h2>${tr(key)}</h2></div>${list.map(t=>taskRow(t,db,u)).join('')||`<p class="emptyline">${tr('weekly_review_none')}</p>`}</section>`).join('')}`;
}
export function vault(state,u) {
  const db=state.backup,rows=listTasks(db,u);
  if(u.page==='calendar') return calendarView(db,u);
  if(u.page==='review') return weeklyView(db,u);
  const toolbar=`<div class="toolbar"><label class="searchbox">${icon('search')}${input('search',u.search,'search',`aria-label="${esc(tr('cd_search_tasks'))}" placeholder="${esc(tr('search_placeholder'))}"`)}</label>${btn('filters',tr('web_filters'),{art:'sort'})}${u.page==='trash'?'':btn('batch',tr(u.batch?'action_cancel':'list_select'))}</div>`;
  const batch=u.batch?`<div class="toolbar">${esc(tr('web_selected',u.chosen.size))}${btn('chooseall',tr('vault_batch_select_all'))}${u.chosen.size?btn('batchactions',tr('vault_batch_actions')):''}</div>`:'';
  const body=u.page==='matrix' ? `<div class="board">${[1,2,3,4].map(i=>`<section class="panel"><div class="panelhead"><h2>${esc(priority(i))}</h2><small>${rows.filter(t=>t.priority===i&&!t.isCompleted).length}</small></div>${rows.filter(t=>t.priority===i&&!t.isCompleted).map(t=>taskRow(t,db,u)).join('')}</section>`).join('')}</div>` :
    `<section class="panel"><div class="panelhead">${icon(pages[u.page]?.[1]??u.page)}<h2>${esc(titleOf(db,u))}</h2><small>${tally(rows.length)}</small></div>${rows.map(t=>taskRow(t,db,u)).join('')||`<div class="emptyline">${icon('all')}${tr(u.search?'search_empty_hint':u.page==='trash'?'trash_empty_hint':'web_empty_list')}</div>`}</section>`;
  return toolbar+batch+body;
}
export {titleOf};
export function detail(db,t,u) {
  if(!t) return `<div class="nochoice">${icon('all')}<h3>${tr('detail_no_selection_title')}</h3><p>${tr('detail_no_selection_hint')}</p></div>`;
  if(t.isDeleted) return `<h2>${esc(t.title)}</h2><div class="wrap">${btn('restore',tr('action_restore'),{id:t.id})}${btn('purge',tr('action_delete_forever'),{id:t.id})}</div>`;
  const subs=active(db).filter(row=>row.parentTaskId===t.id), checks=checklist(t.description);
  const tagIds=new Set(db.taskTagCrossRefs.filter(r=>r.taskId===t.id).map(r=>r.tagId));
  const date=t.dueDate==null?'':dateKey(t.dueDate),due=new Date(t.dueDate??0),time=t.isAllDay?'':clockTime(due.getHours()*60+due.getMinutes());
  const ownIds=new Set(treeRows(db.tasks,t.id).map(v=>v.id));
  const repeat=[['','recur_none'],['FREQ=DAILY','recur_daily'],['FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR','recur_weekdays'],['FREQ=WEEKLY','recur_weekly'],['FREQ=MONTHLY','recur_monthly']].map(([v,k])=>[v,tr(k)]);
  if(t.recurrenceRule && !repeat.some(([v])=>v===t.recurrenceRule)) repeat.push([t.recurrenceRule,t.recurrenceRule]);
  const urls=(t.description??'').match(/https?:\/\/[^\s<>()[\]]+/g)??[];
  return `<form data-form="detail" data-id="${esc(t.id)}" class="stack detailform"><div class="detailbar">${btn('donow',tr('plan_start_now'),{art:'play',id:t.id})}${btn('plantoday',tr('plan_do_today'),{id:t.id})}${btn('closeDetail',tr('action_close'),{art:'close',only:true})}</div>
  ${formLabel(tr('web_title'),input('title',t.title,'text','required maxlength="4096"'))}
  <div class="children"><h3>${tr('detail_subtasks')}</h3>${subs.map(s=>taskRow(s,db,u)).join('')}${btn('child',tr('cd_add_nested_subtask'),{art:'plus',id:t.id})}</div>
  <div class="children"><h3>${tr('detail_checklist_title')}</h3>${checks.map(c=>`<label class="checkline"><input type="checkbox" data-check="${c.index}" data-id="${esc(t.id)}" ${c.done?'checked':''}><span>${esc(c.label)}</span></label>`).join('')}${formLabel(tr('detail_add_checklist_item'),input('newCheck'))}</div>
  ${formLabel(tr('detail_markdown_notes'),textArea('description',t.description))}
  ${urls.map(url=>`<a class="link" href="${esc(url)}" target="_blank" rel="noreferrer">${esc(url)}</a>`).join('')}
  ${db.taskAttachments.filter(a=>a.taskId===t.id).map(a=>`<img class="attachment" alt="${esc(tr('ai_capture_image_attached'))}" src="data:image/jpeg;base64,${esc(a.jpeg)}">`).join('')}
  ${formLabel(tr('now_first_step_label'),input('firstStep',t.firstStep))}
  ${db.tags.some(tag=>tag.isPlaceTag&&!tag.isDeleted)?formLabel(tr('place_trigger_mode_label'),select('placeTriggerOverride',[['',tr('place_trigger_follow_tag')],['ENTER',tr('place_trigger_enter')],['EXIT',tr('place_trigger_exit')],['BOTH',tr('place_trigger_both')]],t.placeTriggerOverride)):''}
  <fieldset><legend>${tr('plan_task_title')}</legend><div class="pair">${formLabel(tr('plan_date_label'),input('plannedDate',t.plannedDate,'date'))}${formLabel(tr('plan_start_time_label'),input('plannedTime',clockTime(t.plannedStartMinute),'time'))}</div></fieldset>
  <fieldset><legend>${tr('deadline')}</legend><div class="pair">${formLabel(tr('detail_date_only'),input('due',date,'date'))}${formLabel(tr('web_time'),input('dueTime',time,'time'))}</div>
  ${formLabel(tr('detail_recurrence'),select('recurrenceRule',repeat,t.recurrenceRule))}<details><summary>${tr('recur_custom')}</summary>${formLabel(tr('recur_rrule_hint'),input('customRule','','text','placeholder="FREQ=WEEKLY;BYDAY=MO,FR"'))}</details>${t.recurrenceRule&&!t.isCompleted?btn('skiprepeat',tr('task_skip_occurrence'),{id:t.id}):''}${formLabel(tr('detail_reminder'),select('reminder',[['keep',tr('web_keep_reminder')],['off',tr('reminder_off')],['0',tr('reminder_on_time')],['15',tr('reminder_15m_before')],['60',tr('reminder_1h_before')]],'keep'))}</fieldset>
  <div class="pair">${formLabel(tr('detail_priority'),select('priority',priorityChoices.map(([v,f])=>[v,f()]),t.priority))}${formLabel(tr('detail_effort'),select('estimatedMinutes',[['','—'],...[5,25,60,120,...(t.estimatedMinutes&&![5,25,60,120].includes(t.estimatedMinutes)?[t.estimatedMinutes]:[])].map(n=>[n,tr('web_min',n)])],t.estimatedMinutes))}</div>
  ${formLabel(tr('web_folder'),select('folderId',[['',tr('nav_inbox')],...pathsFor(db.folders)],t.folderId))}
  ${formLabel(tr('web_parent'),select('parentTaskId',[['',tr('web_root')],...active(db).filter(r=>!ownIds.has(r.id)).map(r=>[r.id,r.title])],t.parentTaskId))}
  ${!t.parentTaskId?formLabel(tr('project_month_title'),input('projectStartMonth',t.projectStartMonth,'month')):''}
  ${named(db.tags).length?`<fieldset><legend>${tr('detail_tags')}</legend>${pathsFor(db.tags).map(([id,name])=>`<label class="checkline"><input type="checkbox" name="tagId" value="${esc(id)}" ${tagIds.has(id)?'checked':''}>${esc(name)}</label>`).join('')}</fieldset>`:''}
  <div class="wrap">${btn('breakdown',tr('web_breakdown'),{id:t.id})}${btn('delete',tr('cd_delete_task'),{id:t.id,art:'trash'})}</div>
  <button type="submit" class="primary">${tr('action_save')}</button></form>`;
}
