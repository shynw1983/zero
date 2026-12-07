import {checklistLabel} from './checklist.mjs';
import {tr,esc,icon,btn,formLabel,input,select,textArea,fmtDate,clockTime,minute,priority,named,pathsFor,checklist,lang} from './ui.mjs';
import {dateKey,localDay,overdue,triageItems,treeRows,treeRowsFrom,taskCardLocations,weeklyCalibration,parseRecurrenceRule,serializeRecurrenceRule,expandCalendarEventsForRange,EVENT_COLORS} from './model.mjs';
import {quickCapsule} from './quick-input.mjs';
export function formatFileSize(bytes=0) {
  if(bytes>=1048576) return (bytes/1048576).toFixed(1)+' MB';
  if(bytes>=1024) return Math.max(1,Math.round(bytes/1024))+' KB';
  return bytes+' B';
}
export const pages={now:['web_now','now'],all:['nav_all_tasks','all'],inbox:['nav_inbox','inbox'],assigned:['nav_assigned_to_me','people'],today:['nav_today','today'],tomorrow:['nav_tomorrow','cal'],week:['nav_next_7_days','cal'],calendar:['nav_calendar','cal'],matrix:['nav_matrix','matrix'],review:['weekly_review_title','review'],trash:['nav_trash','trash']};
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
    return (children.get(id)??[]).map(r=>`<div data-droptype="${key}" data-group="${esc(r.id)}" class="treerow ${u.page===key&&u.scope===r.id?'active':''}" style="--depth:${Math.min(depth,4)}">
      ${children.get(r.id)?.length?btn('expandgroup',tr(r.isExpanded===false?'cd_expand':'cd_collapse'),{id:key+':'+r.id,art:r.isExpanded===false?'arrow':'down',only:true,cls:'expandgroup'}):''}${btn('scope',r.name,{id:key+':'+r.id,art:key,cls:'treeopen'})}<button type="button" class="grip" data-grab="${esc(r.id)}" data-kind="${key}" data-action="editgroup" data-id="${key}:${esc(r.id)}" aria-label="${esc(tr('cd_drag_reorder')+' · '+r.name)}">${icon('grip')}</button></div>${r.isExpanded===false?'':level(r.id,depth+1)}`).join('');
  }
  return `<div class="sectionlabel" data-droptype="${key}"><span>${esc(tr(tag?'section_tags':'section_folders'))}</span>${btn('newgroup',tr(tag?'cd_create_root_tag':'cd_create_root_folder'),{id:key,art:'plus',only:true})}</div>${level(null,0)||`<p class="tree-empty">${esc(tr(tag?'tags_empty_hint':'folders_empty_hint'))}</p>`}`;
}
export function sidebar(db,u,savedFilters=[]) {
  const count=page=>listTasks(db,{...u,page,scope:null,filters:{},search:''}).filter(t=>!t.isCompleted).length;
  const triage=triageItems(db.tasks).length;
  const sameView=v=>u.sort===(v.sort??'manual')&&JSON.stringify(u.filters??{})===JSON.stringify(v.filters??{});
  const savedSection=savedFilters.length?`<div class="sectionlabel"><span>${esc(tr('vault_saved_views_section'))}</span></div>`+
    savedFilters.map(v=>`<button type="button" data-action="applyfilterview" data-id="${esc(v.id)}" class="navitem ${sameView(v)?'active':''}">${icon('sort')}<span>${esc(v.name||tr('vault_saved_filter_short'))}</span></button>`).join(''):'';
  return `<aside class="side" aria-label="${tr('mode_vault')}"><header class="sidehead"><b class="dot-title">ZERO</b><div class="side-tools">
  ${btn('cycleaccent',tr('settings_section_accent'),{only:true,cls:'accent-button'})}${btn('toggletheme',tr('cd_toggle_theme'),{art:'moon',only:true})}${btn('settings',tr('cd_open_settings'),{art:'gear',only:true})}</div></header>
  <div class="sidenav">${triage?`<div class="triagelink">${btn('triage',tr('triage_title'),{art:'triage'})}<small>${tally(triage)}</small></div>`:''}
  ${u.unreadActivityCount>0?`<div class="triagelink">${btn('markactivityread',tr('activity_unread_badge',u.unreadActivityCount),{art:'people'})}<small>${tally(u.unreadActivityCount)}</small></div>`:''}
  ${['inbox','assigned','today','tomorrow','week','calendar','all','matrix'].map(key=>navLink(key,tr(pages[key][0]),pages[key][1],['calendar','matrix'].includes(key)?null:count(key)||null,u)).join('')}
  ${btn('templates',tr('templates_title'),{art:'all',cls:'navitem'})}
  ${savedSection}${sideTree(db,'folders',u)}${sideTree(db,'tags',u)}</div>
  <footer class="sidefoot"><small>${tr('section_folders')} <b>${tally(named(db.folders).length)}</b></small>${navLink('trash',tr('nav_trash'),'trash',db.tasks.filter(t=>t.isDeleted).length||null,u)}</footer></aside>`;
}
function taskButton(task,u,cls) {
  const shared=u.sharedTaskIds?.has(task.id);
  const label=shared?esc(tr('task_shared')):'';
  return btn('task',task.title,{id:task.id,cls,art:shared?'people':'',
    attr:shared?`aria-description="${label}" title="${label}"`:''});
}
function sharingMark(task,u) {
  if(!u.sharedTaskIds?.has(task.id))return '';
  const label=esc(tr('task_shared'));
  return `<span class="task-sharing-mark" role="img" aria-label="${label}" title="${label}">${icon('people')}</span>`;
}
function locationBadge(type,name) {
  if(!name)return '';
  const description=esc(tr(type==='project'?'task_card_project':'task_card_folder',name));
  return `<span class="row-location" data-location="${type}" role="img" aria-label="${description}" title="${description}">${icon(type)}<span>${esc(name)}</span></span>`;
}

function recurrenceLabel(raw) {
  const rule = parseRecurrenceRule(raw);
  if (!rule) return tr('recur_none');
  let core;
  if (rule.freq === 'WEEKLY' && rule.interval === 1 && rule.byDays.join(',') === 'MO,TU,WE,TH,FR') core = tr('recur_weekdays');
  else if (rule.freq === 'MONTHLY' && rule.byMonthDay === -1 && rule.interval === 1) core = tr('recur_month_end');
  else if (rule.interval === 1 && !rule.byDays.length && !rule.byMonthDay) {
    core = tr({DAILY:'recur_daily',WEEKLY:'recur_weekly',MONTHLY:'recur_monthly'}[rule.freq] ?? 'detail_recurrence');
  } else core = serializeRecurrenceRule({...rule, scheduleMode: 'fixed'});
  return rule.scheduleMode === 'completion' ? `${core} · ${tr('recur_mode_completion')}` : core;
}
export function taskRow(t,db,u,{grip=false,indent=0,location}={}) {
  const readOnly=Boolean(u.readOnlyTaskIds?.has(t.id));
  const edit=taskButton(t,u,'rowtitle');
  const dateLabel=stamp=>fmtDate(stamp,{weekday:'short',month:'numeric',day:'numeric'});
  const meta=[!t.parentTaskId && t.projectStartMonth,t.plannedDate && tr('quick_plan_date',dateLabel(t.plannedDate+'T12:00')),
    t.dueDate!=null && tr('quick_deadline_date',dateLabel(t.dueDate)),t.priority<4&&priority(t.priority),
    t.assigneeName?'@'+t.assigneeName:'',readOnly?tr('task_read_only_badge'):''].filter(Boolean).join(' · ');
  const repeatRule = parseRecurrenceRule(t.recurrenceRule);
  const repeatBadge = repeatRule ? `<span class="meta-repeat" title="${esc(recurrenceLabel(t.recurrenceRule))}" aria-label="${esc(recurrenceLabel(t.recurrenceRule))}">${icon('repeat')}</span>` : '';
  const q=(u.search??'').trim().toLocaleLowerCase();
  const snippet=(q && !String(t.title||'').toLocaleLowerCase().includes(q))
    ? [t.firstStep, ...String(t.description||'').split('\n'), t.assigneeName ? '@'+t.assigneeName : '']
      .find(line=>line && String(line).toLocaleLowerCase().includes(q))?.trim() ?? ''
    : '';
  const roAttr=readOnly?'disabled':'';
  const choice=u.batch ? btn('choose',tr(readOnly?'task_read_only_badge':'list_select'),{id:t.id,only:true,art:readOnly?'lock':u.chosen.has(t.id)?'check':'',cls:'check',attr:roAttr}) :
    t.isDeleted ? btn('restore',tr('action_restore'),{id:t.id,art:'trash',only:true,attr:roAttr}) : btn('complete',tr(t.isCompleted?'cd_reopen_task':'cd_complete_task'),{id:t.id,art:t.isCompleted?'check':'',only:true,cls:'check',attr:roAttr});
  return `<div class="taskrow ${t.isCompleted?'done':''} ${u.selected===t.id?'selected':''} ${readOnly?'readonly':''}" data-row="${esc(t.id)}" data-priority="${t.priority??4}" style="--depth:${Math.min(indent,4)}">
    ${choice}<div class="taskbody">${edit}${snippet?`<small class="search-snippet">${esc(snippet)}</small>`:''}${meta || repeatBadge || location?`<small class="taskmeta">${meta?`<span>${esc(meta)}</span>`:''}${repeatBadge}${locationBadge('project',location?.project)}${locationBadge('folder',location?.folder)}</small>`:''}</div>
    ${t.isDeleted?(readOnly?'':btn('purge',tr('action_delete_forever'),{id:t.id,art:'close',only:true})):grip?btn('rowoptions',tr('cd_task_actions'),{id:t.id,art:'grip',cls:'rowgrip',only:true,attr:'data-task-grip'}):''}</div>`;
}

export const isTaskList = page => !['calendar','matrix','trash','review','now'].includes(page);

function isAssignedToCurrentUser(t,u) {
  if(!t.assigneeId && !t.assigneeName) return false;
  if(u.accountId && t.assigneeId===u.accountId) return true;
  if(u.accountNickname && t.assigneeName) return t.assigneeName.toLowerCase()===u.accountNickname.toLowerCase();
  return !u.accountId && !u.accountNickname && Boolean(t.assigneeName);
}

export function listTasks(db,u,hideCompleted = true) {
  const today=dateKey(),criteria=u.filters??{},search=u.search.toLocaleLowerCase();
  const hideByDefault = hideCompleted && isTaskList(u.page) && !Object.hasOwn(criteria,'status') && !search;
  const searchIncludeDone = u.searchIncludeCompleted !== false;
  const tags=new Set(db.taskTagCrossRefs.filter(r=>r.tagId===u.scope).map(r=>r.taskId));
  const tagNames=search?new Map(pathsFor(db.tags)):new Map(),folderNames=search?new Map(pathsFor(db.folders)):new Map();
  const tagsFor=new Map();
  if(search)for(const ref of db.taskTagCrossRefs){if(!tagsFor.has(ref.taskId))tagsFor.set(ref.taskId,[]);tagsFor.get(ref.taskId).push('#'+(tagNames.get(ref.tagId)??''));}
  let source = db.tasks.filter(t => Boolean(t.isDeleted) === (u.page === 'trash'));
  if (u.page === 'folder' || u.page === 'inbox') {
    const folder = u.page === 'folder' ? u.scope : null;
    const roots = source.filter(t => !t.parentTaskId && (t.folderId ?? null) === folder);
    source = treeRowsFrom(source,roots.map(t => t.id));
  }
  return source.filter(t=>{
    if(u.page==='tag' && !tags.has(t.id)) return false;
    if(u.page==='assigned' && !isAssignedToCurrentUser(t,u)) return false;
    if(u.page==='today' && !(t.plannedDate===today || (t.dueDate!=null && dateKey(t.dueDate)===today) || overdue(t))) return false;
    if(u.page==='tomorrow' || u.page==='week'){
      const start=dateKey(localDay(u.page==='tomorrow'?1:0)),end=dateKey(localDay(u.page==='tomorrow'?2:7));
      if(![t.plannedDate,t.dueDate!=null?dateKey(t.dueDate):null].some(d=>d&&d>=start&&d<end))return false;
    }
    if((hideByDefault || (search && !searchIncludeDone)) && t.isCompleted) return false;
    if(criteria.status==='open' && t.isCompleted || criteria.status==='done' && !t.isCompleted) return false;
    if(criteria.priority && t.priority!==+criteria.priority) return false;
    if(criteria.assigned && !isAssignedToCurrentUser(t,u)) return false;
    if(criteria.date==='today' && !(t.plannedDate===today || (t.dueDate!=null && dateKey(t.dueDate)===today) || overdue(t)))return false;
    if(criteria.date==='week' && ![t.plannedDate,t.dueDate!=null?dateKey(t.dueDate):null].some(day=>day && day>=today && day<dateKey(localDay(7))))return false;
    if(criteria.date==='late'&&!overdue(t) || criteria.date==='none'&&(t.dueDate!=null||t.plannedDate)) return false;
    return !search || [t.title,t.description,t.firstStep??'',t.assigneeName??'','/'+(folderNames.get(t.folderId)??''),...(tagsFor.get(t.id)??[])].join(' ').toLocaleLowerCase().includes(search);
  }).sort((a,b)=>Number(a.isCompleted)-Number(b.isCompleted) ||
    (u.sort==='priority'?a.priority-b.priority:u.sort==='due'?(a.dueDate??Infinity)-(b.dueDate??Infinity):u.sort==='month'?(a.parentTaskId?'':a.projectStartMonth??'').localeCompare(b.parentTaskId?'':b.projectStartMonth??''):u.sort==='created'?b.createdAt-a.createdAt:0) || a.sortOrder-b.sortOrder);
}
function eventColorCss(colorKey) {
  return EVENT_COLORS[colorKey] ?? EVENT_COLORS.ACCENT;
}
function eventCard(occ, dayKey) {
  const ev = occ.event, stripe = eventColorCss(ev.colorKey);
  const s = new Date(occ.occurrenceStartMillis), e = new Date(occ.occurrenceEndMillis);
  const pad = n => String(n).padStart(2, '0');
  const fmtHm = d => `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  const fmtMdHm = d => `${pad(d.getMonth() + 1)}/${pad(d.getDate())} ${fmtHm(d)}`;
  const timeText = ev.isAllDay ? tr('cal_google_all_day')
    : (occ.occurrenceEndMillis <= occ.occurrenceStartMillis
      ? (dateKey(s) === dayKey ? fmtHm(s) : fmtMdHm(s))
      : tr('cal_google_time_range', dateKey(s) === dayKey ? fmtHm(s) : fmtMdHm(s), dateKey(e) === dayKey ? fmtHm(e) : fmtMdHm(e)));
  const loc = ev.location?.trim()
    ? `<div class="cal-event-loc">${icon('pin')}<span>${esc(ev.location.trim())}</span></div>` : '';
  const rep = ev.recurrenceRule ? `<span class="cal-event-rep" aria-hidden="true">${icon('repeat')}</span>` : '';
  return `<button type="button" class="cal-event-card" data-action="editevent" data-id="${esc(ev.id)}" style="--ev-color:${stripe}">` +
    `<span class="cal-event-stripe" aria-hidden="true"></span>` +
    `<div class="cal-event-body"><div class="cal-event-top"><strong>${esc(ev.title || tr('cal_google_untitled'))}</strong>${rep}</div>` +
    `<small class="cal-event-time">${esc(timeText)}</small>${loc}</div></button>`;
}
export function calendarView(db,u,weekStart='monday') {
  const date=new Date(u.day+'T12:00'),mode=u.calMode??'month';
  const startDow=weekStart==='sunday'?0:weekStart==='saturday'?6:1;
  const expandedDay=mode==='month'&&u.calExpandedDay&&u.calExpandedDay.slice(0,7)===u.day.slice(0,7)?u.calExpandedDay:null;
  const first=mode==='month'?new Date(date.getFullYear(),date.getMonth(),1,12):date;
  const offset=(first.getDay()-startDow+7)%7, start=localDay(-offset,first);
  const count=mode==='month'?Math.ceil((new Date(date.getFullYear(),date.getMonth()+1,0).getDate()+offset)/7)*7:7;
  const rangeStartKey=dateKey(start), rangeEndKey=dateKey(localDay(count-1,start));
  const eventsByDate=expandCalendarEventsForRange(db.calendarEvents??[],rangeStartKey,rangeEndKey);
  const items=active(db),todayKey=dateKey(),onDay=(t,day)=>t.plannedDate===day || (t.dueDate!=null && dateKey(t.dueDate)===day);
  const selected=items.filter(t=>onDay(t,u.day)).sort((a,b)=>(a.plannedStartMinute??-1)-(b.plannedStartMinute??-1));
  const selectedEvents=eventsByDate.get(u.day)??[];
  const tabs=['month','week','day'].map(v=>btn('calmode',tr('cal_mode_'+v),{id:v,cls:mode===v?'active':''})).join('');
  const period=mode==='month'?u.day.slice(0,7).replace('-','.'):mode==='day'?u.day.replaceAll('-','.'):[0,6].map(n=>dateKey(localDay(n,start)).slice(5).replace('-','.')).join(' – ');
  const header=`<header class="cal-head"><div class="cal-period">${btn('drawer',tr('cd_open_drawer'),{art:'menu',only:true,cls:'mobilemenu'})}
    ${btn('calstep',tr('cd_prev_period'),{id:'-1',art:'prev',only:true})}<b>${esc(period)}</b>${btn('calstep',tr('cd_next_period'),{id:'1',art:'arrow',only:true})}</div><div class="cal-views"><div class="cal-tabs">${tabs}</div>
    ${btn('day',tr('cal_today_short'),{id:todayKey,cls:u.day!==todayKey?'cal-today active':'cal-today',attr:u.day===todayKey&&(!mode.startsWith('month')||expandedDay===todayKey)?'disabled':''})}
    ${btn('newevent',tr('cal_event_new'),{id:u.day,art:'plus',only:true,cls:'cal-new-btn'})}</div></header>`;
  const dueHere=t=>t.dueDate!=null && dateKey(t.dueDate)===u.day;
  const agenda=mode==='day'?selected.filter(t=>(dueHere(t)&&t.isAllDay)||(t.plannedDate===u.day&&t.plannedStartMinute==null)):selected;
  const agendaEvents=mode==='day'?selectedEvents.filter(o=>o.event.isAllDay):selectedEvents;
  const locations=taskCardLocations(items,selected,new Map(pathsFor(db.folders)));
  const agendaEventRows=agendaEvents.map(o=>eventCard(o,u.day)).join('');
  const agendaRows=agendaEventRows+agenda.map(t=>taskRow(t,db,u,{location:locations.get(t.id)})).join('');
  const pendingLabel=esc(tr('cal_pending_count',tally(selected.filter(t=>!t.isCompleted).length)));
  const inlineAgenda=`<section class="cal-inline-agenda" data-day="${esc(u.day)}"><header><h2>${esc(fmtDate(date,{weekday:'short',month:'short',day:'numeric'}))}</h2>
    <small>${pendingLabel}</small>${btn('newevent',tr('cal_event_new'),{id:u.day,art:'plus',only:true})}${btn('togglecal',tr('cd_collapse_calendar'),{art:'down',only:true,cls:'cal-close'})}</header>
    <div class="cal-inline-body" data-more="false"><div class="cal-inline-scroll">${agendaRows||`<p class="emptyline">${tr('cal_day_empty')}</p>`}</div><div class="cal-scroll-hint" aria-hidden="true">${icon('down')}</div></div></section>`;
  let body='';
  if(mode==='month'){
    const dayNodes=Array.from({length:count},(_,i)=>{
      const d=localDay(i,start),key=dateKey(d),dayItems=items.filter(t=>onDay(t,key)),incomplete=dayItems.filter(t=>!t.isCompleted);
      const dayEvents=eventsByDate.get(key)??[];
      const hasOverdue=incomplete.some(t=>key<todayKey||overdue(t));
      const miniEntries=[
        ...dayEvents.map(o=>`<span class="cal-mini-pill event" style="--ev-color:${eventColorCss(o.event.colorKey)}">${esc(o.event.title)}</span>`),
        ...incomplete.map(t=>`<span class="cal-mini-pill${(key<todayKey||overdue(t))?' overdue':''}">${esc(t.title)}</span>`)
      ];
      const pills=miniEntries.slice(0,2).join('')+(miniEntries.length>2?`<span class="cal-mini-more">+${miniEntries.length-2}</span>`:'');
      const dotCls=hasOverdue?'overdue':(incomplete.length||dayEvents.length)?'occupied':'';
      const cls=['cal-day-cell',key===expandedDay?'active':'',key===todayKey?'istoday':'',dotCls,d.getMonth()!==date.getMonth()?'othermonth':''].filter(Boolean).join(' ');
      return `<button type="button" class="${cls}" data-action="day" data-id="${esc(key)}" aria-expanded="${key===expandedDay}" title="${esc(tr('web_task_count',dayItems.length+dayEvents.length))}"><span class="cal-num">${d.getDate()}</span><span class="cal-markers"><span class="cal-mini-list" aria-hidden="${Boolean(expandedDay)}">${pills}</span><span class="cal-dots" aria-hidden="true"></span></span></button>`;
    });
    const weeks=[];
    for(let i=0;i<dayNodes.length;i+=7){
      const rowDays=Array.from({length:7},(_,j)=>dateKey(localDay(i+j,start)));
      const open=rowDays.includes(expandedDay);
      weeks.push(`<div class="cal-week-row">${dayNodes.slice(i,i+7).join('')}</div>
        <div class="cal-agenda-slot${open?' open':''}" data-week="${rowDays[0]}">${open?inlineAgenda:''}</div>`);
    }
    const wd=`<div class="cal-weekdays">${Array.from({length:7},(_,i)=>`<small>${esc(fmtDate(localDay(i,start),{weekday:'narrow'}))}</small>`).join('')}</div>`;
    body=`<div class="cal-month${expandedDay?' has-drawer':''}">${wd}<div class="cal-month-rows" style="--week-count:${weeks.length}">${weeks.join('')}</div></div>`;
  } else {
    const days=Array.from({length:count},(_,i)=>{
      const d=localDay(i,start),key=dateKey(d),dayItems=items.filter(t=>onDay(t,key)),dayEvents=eventsByDate.get(key)??[],n=dayItems.length+dayEvents.length;
      const hasOverdue=dayItems.some(t=>!t.isCompleted && (key<todayKey || overdue(t)));
      return btn('day',String(d.getDate()),{id:key,cls:[key===u.day?'active':'',key===todayKey?'istoday':'',hasOverdue?'overdue':n?'occupied':''].filter(Boolean).join(' '),attr:`title="${esc(tr('web_task_count',n))}"`});
    }).join('');
    const grid=mode==='day'?'':`<div class="cal-shell"><div class="calendar">${Array.from({length:7},(_,i)=>`<small>${esc(fmtDate(localDay(i,start),{weekday:'narrow'}))}</small>`).join('')}${days}</div></div>`;
    const slots=mode!=='day'?'':Array.from({length:24},(_,hour)=>{
      const time=clockTime(hour*60),entries=[];
      for(const occ of selectedEvents){
        if(occ.event.isAllDay)continue;
        const eff=Math.max(occ.occurrenceStartMillis,+localDay(0,new Date(u.day+'T12:00')));
        if(new Date(eff).getHours()===hour){
          entries.push([eff,null,occ]);
        }
      }
      for(const task of selected){
        if(task.plannedDate===u.day&&task.plannedStartMinute!=null&&Math.floor(task.plannedStartMinute/60)===hour){
          const d=new Date(u.day+'T00:00');d.setMinutes(task.plannedStartMinute);
          entries.push([+d,task,null,tr('plan_time_range',clockTime(task.plannedStartMinute),clockTime((task.plannedStartMinute+(task.estimatedMinutes??15))%1440)),tr('calendar_plan_marker'),true]);
        }
        if(dueHere(task)&&!task.isAllDay){const d=new Date(task.dueDate);if(d.getHours()===hour){const m=hour*60+d.getMinutes();entries.push([+d,task,null,clockTime(m),tr('calendar_deadline_marker'),false]);}}
      }
      const lines=entries.sort((a,b)=>a[0]-b[0]).map(([,task,occ,label,kind,isPlan])=>{
        if(occ) return eventCard(occ,u.day);
        const ops=isPlan&&!task.isCompleted ? `<div class="cal-entry-ops">${btn('shiftplan',tr('calendar_shift_earlier'),{id:task.id+':-30',art:'up',only:true})}${btn('shiftplan',tr('calendar_shift_later'),{id:task.id+':30',art:'down',only:true})}</div>` : '';
        const drag=isPlan&&!task.isCompleted ? ` draggable="true" data-plan-task="${esc(task.id)}"` : '';
        return `<div class="cal-entry-row"${drag}><button type="button" class="cal-entry" data-action="task" data-id="${esc(task.id)}"><small>${esc(kind+' · '+label)}</small><span class="cal-entry-title">${sharingMark(task,u)}${esc(task.title)}</span></button>${ops}</div>`;
      }).join('');
      return `<div class="timeslot" data-drop-hour="${hour}">${btn('slotaction',time,{id:time,attr:`title="${esc(tr('cal_slot_action_title',time))}"`})}<div>${lines}</div></div>`;
    }).join('');
    body=`${grid}<section class="cal-agenda"><header><h2>${esc(mode==='day'?tr('cal_all_day_header'):fmtDate(date,{weekday:'short',month:'short',day:'numeric'}))}</h2>
      <small>${pendingLabel}</small>${btn('newevent',tr('cal_event_new'),{id:u.day,art:'plus',only:true})}</header>
      ${agendaRows||`<p class="emptyline">${tr(mode==='day'?'cal_all_day_empty':'cal_day_empty')}</p>`}</section>${slots}`;
  }
  return header+`<div class="listcontent cal-content${mode==='month'?' cal-content-month':''}">${body}</div>`;
}

export function weeklyView(db,u,weekStart='monday') {
  const tab=u.reviewTab??'week';
  const tabs=`<div class="cal-tabs review-tabs">${[['week','review_tab_week'],['month','review_tab_month'],['archive','review_tab_archive']].map(([id,k])=>`<button type="button" data-action="reviewtab" data-id="${id}" aria-pressed="${tab===id}">${esc(tr(k))}</button>`).join('')}</div>`;
  const today=localDay(),startDow=weekStart==='sunday'?0:weekStart==='saturday'?6:1;
  const items=active(db), item=(t,label=t.title)=>btn('task',label,{id:t.id});
  if(tab==='archive') {
    const months=new Map();
    for(const t of items.filter(r=>r.isCompleted&&r.completedAt!=null)) {
      const d=new Date(t.completedAt),ym=`${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}`;
      if(!months.has(ym))months.set(ym,{tasks:[],seconds:0});
      months.get(ym).tasks.push(t);
    }
    for(const s of (db.focusSessions??[]).filter(r=>!r.isDeleted && r.completedAt!=null)) {
      const d=new Date(s.completedAt),ym=`${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}`;
      if(!months.has(ym))months.set(ym,{tasks:[],seconds:0});
      months.get(ym).seconds+=(s.durationSeconds||0);
    }
    const keys=[...months.keys()].sort((a,b)=>b.localeCompare(a));
    const body=keys.length ? keys.map(ym=>{
      const entry=months.get(ym);
      const mins=Math.floor(entry.seconds/60);
      const rows=entry.tasks.sort((a,b)=>b.completedAt-a.completedAt).slice(0,25).map(t=>item(t)).join('');
      return `<section class="review-section"><h3>${esc(tr('review_archive_month_row',ym,entry.tasks.length,mins))}</h3>${rows||`<p class="emptyline">${esc(tr('weekly_review_none'))}</p>`}</section>`;
    }).join('') : `<p class="emptyline">${esc(tr('review_archive_empty'))}</p>`;
    return `<div class="review-pane">${tabs}${body}</div>`;
  }
  const monthStart=new Date(today.getFullYear(),today.getMonth(),1), monthEnd=new Date(today.getFullYear(),today.getMonth()+1,1);
  const start=tab==='month'?monthStart:localDay(-((today.getDay()-startDow+7)%7),today);
  const end=tab==='month'?monthEnd:localDay(7,start);
  const endDisplay=tab==='month'?new Date(monthEnd.getTime()-86400000):localDay(6,start);
  const completed=items.filter(t=>t.isCompleted&&t.completedAt>=+start&&t.completedAt<+end).sort((a,b)=>b.completedAt-a.completedAt);
  const cal=weeklyCalibration(db,+start,+end);
  const minutes=cal.totalFocusMinutes;
  const groups=items.filter(t=>!t.parentTaskId).map(root=>{
    const members=treeRows(items,root.id);
    return {root,project:members.length>1||root.projectStartMonth,late:members.filter(t=>overdue(t)).length};
  }).filter(g=>g.late).sort((a,b)=>b.late-a.late);
  const section=(key,rows,empty='weekly_review_none')=>`<section class="review-section"><h3>${esc(tr(key))}</h3>${rows.join('')||`<p class="emptyline">${esc(tr(empty))}</p>`}</section>`;
  const bias=cal.biasPercent??0,biasLabel=bias>0?'+'+bias+'%':bias+'%';
  const calSummary=cal.entries.length?`<p class="calibration-summary">${esc(tr('weekly_review_calibration_summary',cal.totalEstimatedMinutes,cal.totalActualMinutes,biasLabel))}</p>`:'';
  const calRows=cal.entries.map(e=>item(e.task,tr('weekly_review_calibration_item',e.task.title,e.estimatedMinutes,e.actualMinutes)));
  const focusRows=cal.projectBreakdown.map(e=>item(e.root,tr('weekly_review_focus_item',e.root.title,e.minutes)));
  return `<div class="review-pane">${tabs}<p>${esc(tr('weekly_review_dates',fmtDate(start),fmtDate(endDisplay)))}</p><p>${tr('weekly_review_summary',completed.length,minutes)}</p>
    <section class="review-section"><h3>${esc(tr('weekly_review_calibration_title'))}</h3>${calSummary}${calRows.join('')||`<p class="emptyline">${esc(tr('weekly_review_calibration_empty'))}</p>`}</section>
    ${section('weekly_review_focus_breakdown',focusRows)}
    ${section('section_completed_tasks',completed.map(t=>item(t)))}
    ${section('weekly_review_deferred',items.filter(t=>!t.isCompleted&&t.deferCount>=2).sort((a,b)=>b.deferCount-a.deferCount).map(t=>item(t,tr('weekly_review_deferred_item',t.title,t.deferCount))))}
    ${section('weekly_review_projects',groups.filter(g=>g.project).map(g=>item(g.root,tr('weekly_review_project_item',g.root.title,g.late))))}
    ${section('section_overdue_tasks',groups.filter(g=>!g.project).map(g=>item(g.root)))}</div>`;
}

function matrixView(rows,u) {
  return `<div class="priority-board">${[1,2,3,4].map(n=>{
    const tasks=rows.filter(t=>t.priority===n&&!t.isCompleted);
    return `<section data-level="${n}" class="matrix-group"><header>${btn('quadrant',tr('matrix_q'+n+'_title')+' · '+tasks.length,{id:String(n),art:'down',cls:'matrix-toggle',attr:`aria-expanded="${!u.collapsedQuadrants?.has(n)}"`})}
      ${btn('prioritycapture',tr('shortcut_quick_input'),{art:'plus',only:true,id:String(n)})}</header>
      <div class="matrix-tasks ${u.collapsedQuadrants?.has(n)?'folded':''}">${tasks.map(t=>taskButton(t,u,t.id===u.selected?'selected':'')).join('')}</div></section>`;
  }).join('')}</div>`;
}
function listBody(rows,db,u,hideCompleted) {
  if(!rows.length) return `<div class="empty-list"><strong>00</strong><span>${tr(u.search?'search_empty_hint':u.page==='trash'?'trash_empty_hint':Object.keys(u.filters??{}).length?'vault_filter_no_results':'empty_tasks_hint')}</span></div>`;
  const ids=new Set(rows.map(t=>t.id)),children=new Map();
  const hiddenParents=hideCompleted && ['all','inbox','folder'].includes(u.page) && !u.search && !Object.keys(u.filters??{}).length
    ? new Map(db.tasks.filter(t=>!t.isDeleted && t.isCompleted).map(t=>[t.id,t.parentTaskId])) : new Map();
  for(const row of rows) {
    let ancestor=row.parentTaskId;
    const seen=new Set();
    while(hiddenParents.has(ancestor) && !seen.has(ancestor)){
      seen.add(ancestor);
      ancestor=hiddenParents.get(ancestor);
    }
    const parent=ids.has(ancestor)?ancestor:null;
    if(!children.has(parent))children.set(parent,[]);
    children.get(parent).push(row);
  }
  const folderScope=u.page==='folder' && !u.search?u.scope:null;
  const locations=isTaskList(u.page)?taskCardLocations(db.tasks,rows,new Map(pathsFor(db.folders)),folderScope):new Map();
  function branch(parent,depth) {
    return (children.get(parent)??[]).map(t=>taskRow(t,db,u,{grip:u.sort==='manual',indent:depth,location:locations.get(t.id)})+branch(t.id,depth+1)).join('');
  }
  return `<div class="taskcards">${branch(null,0)}</div>`;
}
function formatCompactMinutes(minutes) {
  const h=Math.floor(minutes/60),m=minutes%60;
  return h>0&&m>0?`${h}h ${m}m`:h>0?`${h}h`:`${m}m`;
}
function todayEditorial(rows,db,u,state) {
  const cap=Math.max(60,Number(state.prefs.capacity)||240);
  const activeRows=rows.filter(t=>!t.isCompleted);
  const overdueRows=activeRows.filter(t=>overdue(t));
  const regularRows=activeRows.filter(t=>!overdue(t));
  const completedRows=rows.filter(t=>t.isCompleted);
  const scheduled=regularRows.reduce((sum,t)=>sum+(t.estimatedMinutes??15),0);
  const overdueMin=overdueRows.reduce((sum,t)=>sum+(t.estimatedMinutes??15),0);
  const pct=Math.round((scheduled/cap)*100);
  const fillPct=Math.min(100,Math.max(0,(scheduled/cap)*100));
  const overduePct=Math.min(Math.max(0,100-fillPct),Math.max(0,(overdueMin/cap)*100));
  const overloaded=scheduled>cap;
  const dateLabel=fmtDate(localDay(),{month:'numeric',day:'numeric',weekday:'short'});
  const ruler=`<section class="today-editorial">
    <div class="today-title-row"><div><h1>${esc(tr('nav_today'))}</h1><small>${tally(activeRows.length)}</small></div><span class="today-date">${esc(dateLabel)}</span></div>
    <div class="micro-ruler ${overloaded?'overloaded':''}">
      <div class="micro-ruler-track"><span class="micro-ruler-fill" style="width:${fillPct}%"></span>${overduePct>0?`<span class="micro-ruler-overdue" style="width:${overduePct}%"></span>`:''}</div>
      <div class="micro-ruler-meta"><span>${esc(formatCompactMinutes(scheduled))} / ${esc(formatCompactMinutes(cap))}${overdueMin>0?`<span class="overdue-chip">${esc(tr('today_overdue_short',formatCompactMinutes(overdueMin)))}</span>`:''}</span><small>${pct}%</small></div>
    </div>
  </section>`;
  const locations=taskCardLocations(db.tasks,rows,new Map(pathsFor(db.folders)),null);
  const renderRows=list=>list.map(t=>taskRow(t,db,u,{grip:u.sort==='manual',location:locations.get(t.id)})).join('');
  const todayKey=dateKey();
  const canPlanToday=overdueRows.some(t=>!t.plannedDate||t.plannedDate<todayKey);
  const overdueSec=overdueRows.length?`<div class="section-head overdue"><span class="section-dot"></span><b>${esc(tr('section_overdue_tasks'))}</b><small>${tally(overdueRows.length)}</small><span class="spacer"></span>${canPlanToday?btn('planoverduetoday',tr('plan_overdue_today'),{art:'today',cls:'action-pill tinted section-action'}):''}</div><div class="taskcards">${renderRows(overdueRows)}</div>`:'';
  const todaySec=regularRows.length?`${overdueRows.length?`<div class="section-head"><b>${esc(tr('nav_today'))}</b><small>${tally(regularRows.length)}</small></div>`:''}<div class="taskcards">${renderRows(regularRows)}</div>`:'';
  const doneSec=completedRows.length?`<div class="section-head done"><b>${esc(tr('section_completed_tasks'))}</b><small>${tally(completedRows.length)}</small></div><div class="taskcards">${renderRows(completedRows)}</div>`:'';
  return ruler+overdueSec+todaySec+doneSec;
}
export function vault(state,u) {
  const db=state.backup,rows=listTasks(db,u,state.prefs.hideCompletedTasks);
  const standard=isTaskList(u.page);
  const filtered=Object.keys(u.filters??{}).length>0;
  const total=filtered?rows.length:rows.filter(t=>!t.isCompleted).length;
  const triageCount=triageItems(db.tasks).length;
  const isTodayEditorial=u.page==='today' && !u.searchOpen && !filtered;
  const showCompactTriage=triageCount>0 && !u.searchOpen && !filtered && (u.page==='today'||u.page==='inbox');
  let filterBar='';
  if (standard && filtered) {
    const {status,date,priority:level,assigned}=u.filters;
    const terms=[tr('vault_filter_current'),
      tr(status==='done'?'section_completed_tasks':status==='open'?'vault_filter_open':'vault_filter_any_status'),
      tr(date==='late'?'vault_filter_overdue':date==='none'?'vault_filter_no_date':'vault_filter_any_date')];
    if (level) terms.push(priority(Number(level)));
    if (assigned) terms.push(tr('filter_assigned_to_me'));
    filterBar='<div class="toolbar filter-summary">'+btn('filters',terms.join(' · '),{art:'sort',cls:'action-pill tinted'})+
      btn('clearfilters',tr('action_clear'),{art:'close',only:true,cls:'flat'})+'</div>';
  }
  const triagePill=showCompactTriage?`<button type="button" class="triage-pill" data-action="triage"><span class="triage-dot ${rows.some(t=>!t.isCompleted&&overdue(t))?'urgent':''}"></span><span>${esc(tr('triage_pill_compact',triageCount))}</span>${icon('arrow')}</button>`:'';
  const head=`<header class="vaulthead"><div class="vaultbar">${btn('drawer',tr('cd_open_drawer'),{art:'menu',only:true,cls:'mobilemenu'})}${isTodayEditorial?'':`<h1>${esc(titleOf(db,u))}</h1>${standard?`<small>${tally(total)}</small>`:''}`}<div class="spacer"></div>
    ${triagePill}${standard?btn('filters',tr('list_filter'),{art:'sort',cls:filtered?'wide-action action-pill tinted':'wide-action action-pill'})+btn('focus',tr('cd_enter_focus'),{art:'clock',only:true,cls:'wide-action'}):''}
    ${btn('search',tr('cd_search_tasks'),{art:u.searchOpen?'close':'search',only:true})}
    ${btn('listmenu',tr('more_options'),{art:'more',only:true})}</div>
    ${filterBar}${u.searchOpen?`<div class="search-row"><label class="searchbox">${icon('search')}${input('search',u.search,'search',`aria-label="${esc(tr('cd_search_tasks'))}" placeholder="${esc(tr('search_placeholder'))}"`)}</label>${btn('togglesearchdone',tr('search_include_completed'),{cls:'action-pill'+(u.searchIncludeCompleted!==false?' tinted':''),attr:`aria-pressed="${u.searchIncludeCompleted!==false}"`})}</div>`:''}</header>`;
  let content;
  if(u.page==='calendar')return calendarView(db,u,state.prefs.weekStart??'monday')+`<div class="capture-dock">${quickCapsule(u)}</div>`;
  else if(u.page==='review')content=weeklyView(db,u,state.prefs.weekStart??'monday');
  else if(u.page==='matrix')content=matrixView(rows,u);
  else if(isTodayEditorial && rows.length)content=todayEditorial(rows,db,u,state);
  else content=listBody(rows,db,u,state.prefs.hideCompletedTasks!==false);
  const tools=u.batch?`<div class="toolbar">${esc(tr('web_selected',u.chosen.size))}${btn('chooseall',tr('vault_batch_select_all'))}${u.chosen.size?btn('batchactions',tr('vault_batch_actions',u.chosen.size)):''}${btn('batch',tr('action_cancel'))}</div>`:'';
  return head+tools+`<div class="listcontent ${standard||u.page==='trash'?'plain-list':''}">${content}</div>`+
    (u.page!=='trash'&&!u.batch?`<div class="capture-dock">${quickCapsule(u)}</div>`:'');
}
export {titleOf};

export function reminderStamp(millis) {
  return millis==null ? '' : fmtDate(millis,{year:'numeric',month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'});
}

export function detailDateValue(date, time, isPlan) {
  if(!date) return tr(isPlan?'plan_unset':'detail_no_due_date');
  return [fmtDate(date+'T12:00',{month:'numeric',day:'numeric',weekday:'short'}),time].filter(Boolean).join(' ');
}

export function detail(db,t,u,hideCompleted = true) {
  if(!t) return `<div class="nochoice"><h3>${tr('detail_no_selection_title')}</h3><p>${tr('detail_no_selection_hint')}</p></div>`;
  if(t.isDeleted) return `<h2>${esc(t.title)}</h2><div class="wrap">${btn('restore',tr('action_restore'),{id:t.id})}${btn('purge',tr('action_delete_forever'),{id:t.id})}</div>`;
  const subs=treeRows(active(db),t.id).slice(1), checks=checklist(t.description);
  const completedCount=subs.filter(s=>s.isCompleted).length;
  const canReveal=hideCompleted && u.page!=='now' && completedCount>0;
  const revealed=u.revealedProject===t.id;
  const depths=new Map([[t.id,-1]]);
  const subRows=subs.map(sub=>{
    const indent=(depths.get(sub.parentTaskId)??-1)+1;
    depths.set(sub.id,indent);
    return taskRow(sub,db,u,{indent});
  }).join('');
  const tagIds=new Set(db.taskTagCrossRefs.filter(r=>r.taskId===t.id).map(r=>r.tagId));
  const date=t.dueDate==null?'':dateKey(t.dueDate),due=new Date(t.dueDate??0),time=t.isAllDay?'':clockTime(due.getHours()*60+due.getMinutes());
  const ownIds=new Set(treeRows(db.tasks,t.id).map(v=>v.id));
  const parsedRepeat = parseRecurrenceRule(t.recurrenceRule);
  const baseRepeat = parsedRepeat ? serializeRecurrenceRule({...parsedRepeat, scheduleMode: 'fixed'}) : '';
  const repeat=[['','recur_none'],['FREQ=DAILY','recur_daily'],['FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR','recur_weekdays'],['FREQ=WEEKLY','recur_weekly'],['FREQ=MONTHLY','recur_monthly'],['FREQ=MONTHLY;BYMONTHDAY=-1','recur_month_end']].map(([v,k])=>[v,tr(k)]);
  if(baseRepeat && !repeat.some(([v])=>v===baseRepeat)) repeat.push([baseRepeat,baseRepeat]);
  const repeatMode = parsedRepeat?.scheduleMode ?? 'fixed';
  const urls=(t.description??'').match(/https?:\/\/[^\s<>()[\]]+/g)??[];
  const folder=db.folders.find(f=>f.id===t.folderId),parent=db.tasks.find(r=>r.id===t.parentTaskId);
  const selectFolder=formLabel(tr('web_folder'),select('folderId',[['',tr('nav_inbox')],...pathsFor(db.folders)],t.folderId));
  const dateButton=(kind,label,value)=>`<button type="button" class="summaryfield" data-edit-date="${kind}" aria-expanded="false"><span>${esc(label)}</span><small>${esc(value)}</small></button>`;
  const reminderChoices = [['keep',tr('web_keep_reminder')],['off',tr('reminder_off')],
    ...[[0,'on_time'],[5,'5m_before'],[15,'15m_before'],[60,'1h_before'],[1440,'1d_before'],
      [10080,'7d_before'],[20160,'14d_before']].map(([minutes,key])=>[minutes,tr('reminder_'+key)])];
  const extras=(t.extraReminders??[]).filter(ts=>ts!==t.reminderAt);
  const totalReminders=(t.reminderAt!=null?1:0)+extras.length;
  const reminder=`<div data-reminder-block>${formLabel(tr('detail_reminder'),`<div class="reminder-controls">${select('reminder',reminderChoices,'keep')}${btn('addreminder',tr('reminder_add_more'),{id:t.id,art:'plus',only:true,attr:(t.dueDate==null||t.reminderDisabled||totalReminders>=5?'disabled':'')})}</div>`
    +`<small data-reminder-preview aria-live="polite">${esc(reminderStamp(t.reminderAt) || (t.dueDate==null && t.installmentReminderRule && !t.reminderDisabled ? tr('installment_reminder_pending') : ''))}</small>`)}
    ${extras.length?`<div class="extra-reminders">${extras.map(ts=>`<button type="button" class="chip extra-reminder-chip" data-action="removeextrareminder" data-id="${esc(t.id)}" data-reminder="${esc(ts)}">${esc(reminderStamp(ts))} ×</button>`).join('')}</div>`:''}</div>`;

  const readOnly=Boolean(u.readOnlyTaskIds?.has(t.id));
  const comments=(db.taskComments??[]).filter(c=>c.taskId===t.id && !c.isDeleted).sort((a,b)=>(a.createdAt??0)-(b.createdAt??0));
  const selfName=u.accountNickname||'ZERO';
  const commentsHtml=`<section class="contentblock comments-panel"><h3>${esc(tr('detail_comments_title'))} <small>${comments.length}</small></h3>`+
    (comments.length?`<div class="comments-list">${comments.map(c=>`<div class="comment-row ${c.kind==='ACTIVITY'?'activity':''}"><div><strong>${esc(c.authorName||'ZERO')}</strong><small>${esc(fmtDate(c.createdAt,{month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'}))}</small></div><p>${esc(c.body)}</p>${c.kind!=='ACTIVITY'?btn('delcomment',tr('action_delete'),{id:t.id,attr:`data-comment-id="${esc(c.id)}"`,art:'close',only:true}):''}</div>`).join('')}</div>`:`<p class="emptyline">${esc(tr('comment_empty'))}</p>`)+
    `<div class="comment-compose">${input('commentBody','','text',`placeholder="${esc(tr('comment_input_hint'))}"`)}${btn('addcomment',tr('comment_send'),{id:t.id,cls:'primary'})}</div></section>`;
  const estimates=[['',tr('plan_unset')],...Array.from(new Set([5,25,60,120,t.estimatedMinutes].filter(Boolean))).map(n=>[n,tr('web_min',n)])];
  return `<form data-form="detail" data-id="${esc(t.id)}" class="detailform ${readOnly?'readonly-form':''}"><header class="detailbar">
  ${btn('closeDetail',tr('cd_back_to_list'),{art:'prev',only:true,cls:'detailback'})}
  ${btn('folderpick',folder?.name??tr('nav_inbox'),{art:'folder',id:t.id,cls:'folderchip'})}<div class="spacer"></div>
  ${btn('execstarter',tr('detail_start_2min'),{art:'play',id:t.id,cls:'tinted'})}${btn('rowoptions',tr('cd_task_actions'),{art:'more',id:t.id,only:true})}</header>
  <div class="detailbody">
  ${parent?btn('task',tr('task_parent_link',parent.title),{id:parent.id,art:'prev',cls:'parentlink action-pill'}):''}
  ${readOnly?`<div class="readonly-banner">${esc(tr('task_read_only_badge'))}</div>`:''}
  <div class="detailheading">
    ${sharingMark(t,u)}
    ${input('title',t.title,'text',`class="detailtitle" aria-label="${esc(tr('web_title'))}" required maxlength="4096" ${readOnly?'disabled':''}`)}
    <label class="prioritypick" data-priority="${Number(t.priority)}">
      ${icon('flag')}<span>${esc(t.priority===4?tr('detail_priority'):priority(t.priority))}</span>
      ${select('priority',priorityChoices.map(([v,f])=>[v,f()]),t.priority,`aria-label="${esc(tr('detail_priority'))}"`)}
    </label>
  </div>
  <div class="detailsummary">
    ${dateButton('plan',tr('plan_task_title'),detailDateValue(t.plannedDate,clockTime(t.plannedStartMinute),true))}
    ${dateButton('deadline',tr('deadline'),detailDateValue(date,time,false))}
    <label class="summaryfield estimate"><span>${tr('detail_estimate')}</span><small>${esc(t.estimatedMinutes==null?tr('plan_unset'):tr('web_min',t.estimatedMinutes))}</small>${select('estimatedMinutes',estimates,t.estimatedMinutes,`aria-label="${esc(tr('detail_estimate'))}"`)}</label>
  </div>
  <div class="dateeditor" data-date-editor="plan" hidden><div class="pair">${formLabel(tr('plan_date_label'),input('plannedDate',t.plannedDate,'date'))}${formLabel(tr('plan_start_time_label'),input('plannedTime',clockTime(t.plannedStartMinute),'time'))}</div></div>
  <div class="dateeditor" data-date-editor="deadline" hidden><div class="pair">${formLabel(tr('detail_date_only'),input('due',date,'date'))}${formLabel(tr('web_time'),input('dueTime',time,'time'))}</div></div>
  <section class="contentblock noteblock">${formLabel(tr('detail_markdown_notes'),textArea('description',t.description,`rows="1" placeholder="${esc(tr('detail_note_hint'))}"`))}
    ${urls.map(url=>`<a class="link" href="${esc(url)}" target="_blank" rel="noreferrer">${esc(url)}</a>`).join('')}
  ${db.taskAttachments.filter(a=>a.taskId===t.id).map(a=>`<img class="attachment" alt="${esc(tr('ai_capture_image_attached'))}" src="data:image/jpeg;base64,${esc(a.jpeg)}">`).join('')}
  ${(()=>{const hasAtt=db.taskAttachments.some(a=>a.taskId===t.id);return t.isDeleted?'':`<input type="file" accept="image/*" data-attachment-input="${esc(t.id)}" hidden><div class="wrap attachment-actions">${btn('addattachment',tr(hasAtt?'detail_replace_attachment':'detail_add_attachment'),{id:t.id})}${hasAtt?btn('removeattachment',tr('detail_remove_attachment'),{id:t.id,cls:'danger'}):''}</div>`;})()}
  ${(()=>{const files=(db.taskFiles??[]).filter(f=>f.taskId===t.id);return (files.length || !t.isDeleted)?`<div class="taskfiles"><div class="taskfiles-head"><span>${esc(tr('detail_files_title'))} (${files.length}/6)</span>${!t.isDeleted && files.length<6 ? `<input type="file" multiple accept="image/*,application/pdf,text/plain,text/markdown,.md,.txt,.pdf,.csv" data-files-input="${esc(t.id)}" hidden>${btn('addfile',tr('detail_add_file'),{id:t.id,art:'plus'})}` : ''}</div>${files.map(f=>`<div class="taskfile-row">${f.mimeType?.startsWith('image/')?`<img class="taskfile-thumb" alt="${esc(f.fileName)}" src="data:${esc(f.mimeType)};base64,${esc(f.data)}">`:''}<a class="taskfile-link" href="data:${esc(f.mimeType||'application/octet-stream')};base64,${esc(f.data)}" download="${esc(f.fileName)}"><span>${esc(f.fileName)}</span><small>${esc(formatFileSize(f.sizeBytes))} · ${esc(f.mimeType||'')}</small></a>${t.isDeleted?'':btn('removefile',tr('detail_file_remove'),{id:t.id,attr:`data-file-id="${esc(f.id)}"`,art:'close',only:true})}</div>`).join('')}</div>`:'';})()}
  </section>
  <section class="contentblock"><div class="stepheading"><label for="step-${esc(t.id)}">${tr('now_first_step_label')}</label>${btn('breakdown',tr('detail_ai_breakdown_btn'),{id:t.id})}</div>${input('firstStep',t.firstStep,'text',`id="step-${esc(t.id)}"`)}</section>
  <section class="contentblock">
    <h3 class="checkheading"><span>${tr('detail_checklist_title')}</span><small>${checks.filter(c=>c.done).length} / ${checks.length}</small>${btn('checkmenu',tr('checklist_actions'),{art:'more',only:true,id:t.id})}</h3>
    ${checks.some(c=>!c.done||u.hideChecked!==t.id)?`<div class="detailchecks">${checks.filter(c=>!c.done||u.hideChecked!==t.id).map(c=>{
      const label=checklistLabel(c.label);
      return `<div class="checkrow" data-line="${c.index}" data-label="${esc(c.label)}" data-done="${c.done}"><label class="checkline"><input type="checkbox" data-check="${c.index}" data-id="${esc(t.id)}" ${c.done?'checked':''} ${readOnly?'disabled':''}><span>${esc(label.name)}</span></label>
        ${readOnly?'':((label.quantity?btn('checkquantity',label.quantity,{id:t.id,cls:'checkamount'}):'')+btn('checkrowmenu',tr('detail_checklist_item_actions'),{id:t.id,art:'more',only:true}))}</div>`;
    }).join('')}</div>`:''}
    <div class="detailadd">${textArea('newCheck','','rows="1" enterkeyhint="done" aria-label="'+esc(tr('detail_add_checklist_item'))+'" placeholder="'+esc(tr('checklist_input_hint'))+'"')}
      ${btn('addcheck',tr('detail_add_checklist_item'),{art:'plus',only:true,id:t.id,attr:'disabled'})}</div>
  </section>
  <section class="contentblock project-subtasks" data-hide-completed="${canReveal && !revealed}"><h3>${tr('detail_subtasks')} <small>${completedCount} / ${subs.length}</small></h3>
    ${canReveal?btn('projectcompleted',tr('vault_project_completed_count',completedCount),{id:t.id,art:'down',cls:'project-reveal action-pill',attr:`aria-expanded="${revealed}"`}):''}
    ${subRows}${btn('child',tr('cd_add_nested_subtask'),{art:'plus',id:t.id,cls:'childadd'})}</section>
  <div class="propertybody">
    <div data-reminder-home>${reminder}</div>
  ${formLabel(tr('detail_recurrence'),select('recurrenceRule',repeat,baseRepeat))}
    <div class="recur-mode-wrap" data-recur-mode-wrap ${parsedRepeat ? '' : 'hidden'}>${formLabel(tr('recur_mode_label'),select('recurrenceMode',[['fixed',tr('recur_mode_fixed')],['completion',tr('recur_mode_completion')]],repeatMode))}<small class="recur-hint" data-recur-hint>${esc(tr(repeatMode==='completion'?'recur_mode_completion_hint':'recur_mode_fixed_hint'))}</small></div>
    <details><summary>${tr('recur_custom')}</summary>${formLabel(tr('recur_rrule_hint'),input('customRule','','text','placeholder="FREQ=WEEKLY;BYDAY=MO,FR"'))}</details>
    ${t.recurrenceRule&&!t.isCompleted?btn('skiprepeat',tr('task_skip_occurrence'),{id:t.id}):''}
  ${selectFolder}${formLabel(tr('web_parent'),select('parentTaskId',[['',tr('web_root')],...active(db).filter(r=>!ownIds.has(r.id)).map(r=>[r.id,r.title])],t.parentTaskId))}
  ${!t.parentTaskId?formLabel(tr('project_month_title'),input('projectStartMonth',t.projectStartMonth,'month')):''}
  ${named(db.tags).length?`<fieldset><legend>${tr('detail_tags')}</legend>${pathsFor(db.tags).map(([id,name])=>`<label class="checkline"><input type="checkbox" name="tagId" value="${esc(id)}" ${tagIds.has(id)?'checked':''}>${esc(name)}</label>`).join('')}</fieldset>`:''}
  ${db.tags.some(tag=>tag.isPlaceTag&&!tag.isDeleted)?formLabel(tr('place_trigger_mode_label'),select('placeTriggerOverride',[['',tr('place_trigger_follow_tag')],['ENTER',tr('place_trigger_enter')],['EXIT',tr('place_trigger_exit')],['BOTH',tr('place_trigger_both')]],t.placeTriggerOverride)):''}
  <div class="assignee-box">${formLabel(tr('detail_assignee'),input('assigneeName',t.assigneeName??'','text',`placeholder="${esc(tr('assignee_custom_hint'))}" ${readOnly?'disabled':''}`))}${readOnly?'':`<div class="wrap">${btn('assignme',tr('assignee_me',selfName),{id:t.id})}${t.assigneeName?btn('clearassignee',tr('action_clear'),{id:t.id}):''}</div>`}</div>
  </div>
  ${commentsHtml}
  ${readOnly?'':`<button type="submit" class="primary detail-save">${tr('action_save')}</button>`}</div></form>`;
}
