export const SCHEMA = 10;
export function dateKey(input = Date.now()) {
  const d = new Date(input);
  return [d.getFullYear(), d.getMonth()+1, d.getDate()].map((n,i)=>i ? String(n).padStart(2,'0') : n).join('-');
}
export function localDay(offset = 0, now = Date.now()) {
  const d = new Date(now);
  d.setHours(0,0,0,0);
  d.setDate(d.getDate()+offset);
  return d;
}
export const emptyBackup = () => ({app:'ZERO',schemaVersion:SCHEMA,exportedAt:Date.now(),
  tasks:[],folders:[],tags:[],tagPlaces:[],taskTagCrossRefs:[],focusSessions:[],taskAttachments:[],calendarEvents:[],
  taskFiles:[],taskTemplates:[],syncedPreferences:[],taskComments:[]});
export function newCalendarEvent(title, fields = {}) {
  const now = Date.now();
  const startMillis = fields.startMillis ?? now;
  const endMillis = Math.max(startMillis, fields.endMillis ?? (startMillis + 3600000));
  return {id:crypto.randomUUID(), title:String(title??'').trim(), startMillis, endMillis, isAllDay:false,
    location:'', locationLatitude:null, locationLongitude:null, notes:'', url:'', colorKey:'ACCENT',
    recurrenceRule:null, reminderMinutesBefore:15, createdAt:now, updatedAt:now, isDeleted:false, ...fields};
}
export function newTask(title, fields = {}) {
  const now = Date.now();
  return {id:crypto.randomUUID(), title, description:'', parentTaskId:null, folderId:null, priority:4,
    isCompleted:false, completedAt:null, dueDate:null, isAllDay:true, reminderAt:null, reminderDisabled:false,
    recurrenceRule:null, recurrenceAnchor:null, plannedDate:null, plannedStartMinute:null,
    firstStep:null, firstStepCompleted:false, estimatedMinutes:null, sortOrder:now, createdAt:now,
    updatedAt:now, isDeleted:false, placeTriggerOverride:null, projectStartMonth:null, deferCount:0,
    extraReminders:[], assigneeId:null, assigneeName:null, ...fields};
}
// Old drag operations could leave a branch unfiled under a filed parent.
export function repairLegacySubtaskFolders(state) {
  const {tasks, folders} = state.backup;
  if (state.subtaskFoldersRepaired || !tasks.some(task => !task.isDeleted)) return false;
  const validFolders = new Set(folders.filter(folder => !folder.isDeleted).map(folder => folder.id));
  const pending = [], unfiledChildren = new Map();
  for (const task of tasks) {
    if (task.isDeleted) continue;
    if (validFolders.has(task.folderId)) pending.push(task);
    else if (task.folderId == null && task.parentTaskId) {
      if (!unfiledChildren.has(task.parentTaskId)) unfiledChildren.set(task.parentTaskId, []);
      unfiledChildren.get(task.parentTaskId).push(task);
    }
  }
  const now = Date.now();
  while (pending.length) {
    const parent = pending.pop();
    for (const child of unfiledChildren.get(parent.id) ?? []) {
      child.folderId = parent.folderId;
      child.updatedAt = now;
      pending.push(child);
    }
  }
  state.subtaskFoldersRepaired = true;
  return true;
}

export function validateBackup(input) {
  const db = structuredClone(input);
  const reject = () => { throw Error('backup_invalid'); };
  if (!db || !Number.isInteger(db.schemaVersion) || db.schemaVersion<1 || db.schemaVersion>SCHEMA ||
      ('app' in db && db.app!=='ZERO')) reject();
  if (!('tagPlaces' in db) && db.schemaVersion<3) db.tagPlaces=[];
  if (!('taskAttachments' in db)) db.taskAttachments=[];
  if (!('calendarEvents' in db)) db.calendarEvents=[];
  if (!('taskFiles' in db)) db.taskFiles=[];
  if (!('taskTemplates' in db)) db.taskTemplates=[];
  if (!('syncedPreferences' in db)) db.syncedPreferences=[];
  if (!('taskComments' in db)) db.taskComments=[];
  const required = {tasks:['id','title'],folders:['id','name'],tags:['id','name'],tagPlaces:['id','tagId','label'],
    taskTagCrossRefs:['taskId','tagId'],taskAttachments:['taskId','jpeg'],focusSessions:['id'],calendarEvents:['id','title'],
    taskFiles:['id','taskId','fileName','data'],taskTemplates:['id','name','itemsJson'],
    syncedPreferences:['id','payload'],taskComments:['id','taskId','body']};
  for (const [table,fields] of Object.entries(required)) {
    if (!Array.isArray(db[table])) reject();
    const ids = new Set();
    for (const row of db[table]) {
      if (!row || fields.some(key=>typeof row[key]!=='string') || ('id' in row && (!row.id || ids.has(row.id)))) reject();
      ids.add(row.id);
      if (table==='tagPlaces' && (!Number.isFinite(row.latitude)||!Number.isFinite(row.longitude))) reject();
      if (table==='taskAttachments' && (!row.jpeg || row.jpeg.length%4===1 || !/^[A-Za-z0-9+/]+={0,2}$/.test(row.jpeg))) reject();
      if (table==='taskFiles' && (!row.data || row.data.length%4===1 || !/^[A-Za-z0-9+/]+={0,2}$/.test(row.data))) reject();
      if (table==='calendarEvents' && (!Number.isFinite(row.startMillis) || !Number.isFinite(row.endMillis))) reject();
    }
  }
  for (const task of db.tasks) {
    for(const key of ['description','folderId','parentTaskId','firstStep','recurrenceRule','plannedDate','projectStartMonth','placeTriggerOverride','installmentReminderRule','assigneeId','assigneeName']){
      if(task[key]!=null && typeof task[key]!=='string')reject();
    }
    if(task.extraReminders!=null){
      if(!Array.isArray(task.extraReminders) || task.extraReminders.some(n=>!Number.isFinite(n)))reject();
      task.extraReminders=[...new Set(task.extraReminders)].sort((a,b)=>a-b).slice(0,5);
    }
    for(const key of ['dueDate','reminderAt','completedAt','estimatedMinutes','plannedStartMinute','recurrenceAnchor','sortOrder','deferCount']){
      if(task[key]!=null && !Number.isFinite(task[key]))reject();
    }
    for(const key of ['dueDate','completedAt','recurrenceAnchor'])if(task[key]!=null && !Number.isFinite(+new Date(task[key])))reject();
    if(task.priority!=null && ![1,2,3,4].includes(task.priority))reject();
    if(task.plannedDate && (!/^\d{4}-\d{2}-\d{2}$/.test(task.plannedDate) || !Number.isFinite(Date.parse(task.plannedDate))))task.plannedDate=null;
    if(task.plannedStartMinute!=null && (!Number.isInteger(task.plannedStartMinute)||task.plannedStartMinute<0||task.plannedStartMinute>1439))task.plannedStartMinute=null;
  }
  const taskIds=new Set(db.tasks.map(t=>t.id)),folderIds=new Set(db.folders.map(t=>t.id)),tagIds=new Set(db.tags.map(t=>t.id));
  for(const t of db.tasks)if(!folderIds.has(t.folderId))t.folderId=null;
  for(const s of db.focusSessions) {
    if(s.durationSeconds!=null && !Number.isFinite(s.durationSeconds))reject();
    if(!taskIds.has(s.taskId))s.taskId=null;
    s.durationSeconds??=0;
  }
  db.taskTagCrossRefs=db.taskTagCrossRefs.filter(r=>taskIds.has(r.taskId)&&tagIds.has(r.tagId));
  db.taskAttachments=db.taskAttachments.filter(r=>taskIds.has(r.taskId));
  db.taskFiles=db.taskFiles.filter(r=>taskIds.has(r.taskId));
  db.taskComments=db.taskComments.filter(r=>taskIds.has(r.taskId));
  db.tagPlaces=db.tagPlaces.filter(r=>tagIds.has(r.tagId));
  for (const [table,parent] of [['tasks','parentTaskId'],['folders','parentId'],['tags','parentId']]) {
    const byId = new Map(db[table].map(r=>[r.id,r])), seen = new Set();
    for (const row of db[table]) {
      if (!byId.has(row[parent])) row[parent]=null;
      const path = new Set();
      let cursor=row;
      while (cursor && !seen.has(cursor.id)) {
        if (path.has(cursor.id)) reject();
        path.add(cursor.id);
        cursor=byId.get(cursor[parent]);
      }
      for (const id of path) seen.add(id);
    }
  }
  db.tasks=db.tasks.map(t=>newTask(t.title,{recurrenceAnchor:t.recurrenceRule ? t.dueDate ?? null : null,
    reminderDisabled:t.dueDate!=null && t.isAllDay===false && t.reminderAt==null,...t}));
  db.calendarEvents=db.calendarEvents.map(ev=>newCalendarEvent(ev.title,{...ev}));
  return Object.assign(db,{app:'ZERO',schemaVersion:SCHEMA});
}
export const overdue = (t, now = Date.now()) => !t.isCompleted && t.dueDate!=null &&
  t.dueDate < (t.isAllDay===false ? +now : +localDay(0,now));
export function runway(tasks,{now=Date.now(),temporary,skipped=[]}={}) {
  const open=tasks.filter(t=>!t.isCompleted && !t.isDeleted), ids=new Map(open.map(t=>[t.id,t]));
  const parents=new Set(open.map(t=>t.parentTaskId));
  function inherit(t,prop,unset=null) {
    while(t) {
      if(t[prop]!=null && t[prop]!==unset) return t;
      t=ids.get(t.parentTaskId);
    }
  }
  const rows=open.filter(t=>!parents.has(t.id)).map(t=>({t,planned:inherit(t,'plannedDate')?.plannedDate===dateKey(now),
    deadline:inherit(t,'dueDate'),priority:inherit(t,'priority',4)?.priority ?? 4}));
  const today=rows.filter(r=>r.planned || (r.deadline && r.deadline.dueDate<+localDay(1,now)));
  let scheduled=0,past=0;
  for(const r of today) {
    if(!r.planned && r.deadline && overdue(r.deadline,now)) past+=r.t.estimatedMinutes ?? 15;
    else scheduled+=r.t.estimatedMinutes ?? 15;
  }
  const pool=today.length ? today : rows.filter(r=>!r.t.folderId && !r.deadline && !r.t.plannedDate);
  const immediate=rows.find(r=>r.t.id===temporary);
  if(immediate && !pool.includes(immediate)) pool.push(immediate);
  const queue=pool.sort((a,b)=>Number(b===immediate)-Number(a===immediate) || skipped.indexOf(a.t.id)-skipped.indexOf(b.t.id) ||
    Number(b.planned)-Number(a.planned) || a.priority-b.priority || (a.deadline?.dueDate ?? Infinity)-(b.deadline?.dueDate ?? Infinity) ||
    a.t.sortOrder-b.t.sortOrder).map(r=>r.t);
  return {queue,scheduled,overdue:past,todayActionIds:new Set(today.map(r=>r.t.id))};
}
// Use the full workspace for ancestry, but only displayed projects for name collisions.
export function taskCardLocations(tasks,visible,folderPaths,currentFolderId=null) {
  const children=new Map(), projectByTask=new Map();
  for(const task of tasks){
    if(task.isDeleted)continue;
    const parent=task.parentTaskId??null;
    if(!children.has(parent))children.set(parent,[]);
    children.get(parent).push(task);
  }
  for(const root of children.get(null)??[]){
    if(!root.title?.trim() || (!children.has(root.id) && !root.projectStartMonth))continue;
    const pending=[root];
    while(pending.length){
      const task=pending.pop();
      projectByTask.set(task.id,root);
      for(const child of children.get(task.id)??[])pending.push(child);
    }
  }
  const foldersByName=new Map();
  for(const task of visible){
    const root=projectByTask.get(task.id);
    if(!root)continue;
    const key=root.title.trim().toLowerCase();
    if(!foldersByName.has(key))foldersByName.set(key,new Set());
    foldersByName.get(key).add(root.folderId??null);
  }
  const locations=new Map();
  for(const task of visible){
    const root=projectByTask.get(task.id);
    const project=root && root.id!==task.id?root:null;
    let folderId=task.folderId;
    if(project)folderId=foldersByName.get(project.title.trim().toLowerCase()).size>1?project.folderId:null;
    const folder=folderId && folderId!==currentFolderId?folderPaths.get(folderId):null;
    if(project || folder)locations.set(task.id,{project:project?.title??null,folder:folder??null});
  }
  return locations;
}

export function treeRows(items,id,parent='parentTaskId') {
  return treeRowsFrom(items,[id],parent);
}
export function treeRowsFrom(items,roots,parent='parentTaskId') {
  const rows=[],pending=[...roots].reverse(),seen=new Set(),byId=new Map(items.map(t=>[t.id,t])),children=new Map();
  for(const t of items) {
    if(!children.has(t[parent])) children.set(t[parent],[]);
    children.get(t[parent]).push(t.id);
  }
  while(pending.length) {
    const next=pending.pop();
    if(!byId.has(next)||seen.has(next)) continue;
    seen.add(next);
    rows.push(byId.get(next));
    for(const child of [...(children.get(next)??[])].reverse()) pending.push(child);
  }
  return rows;
}
function shift(stamp,days) {
  if(stamp==null) return null;
  const d=new Date(stamp);
  d.setDate(d.getDate()+days);
  return +d;
}
const dayReminderLeads = new Set([1, 7, 14]);

export function taskReminderTrigger(due, allDay, minutesBefore, allDayMinutes = 540) {
  const d = new Date(due);
  const days = minutesBefore / 1440;
  const clock = allDay ? [Math.floor(allDayMinutes / 60), allDayMinutes % 60, 0, 0]
    : [d.getHours(), d.getMinutes(), d.getSeconds(), d.getMilliseconds()];
  if (dayReminderLeads.has(days)) {
    return +new Date(d.getFullYear(), d.getMonth(), d.getDate() - days, ...clock);
  }
  if (allDay) d.setHours(...clock);
  return +d - minutesBefore * 60000;
}

const installmentLeads = [0, 5, 15, 60, 1440, 10080, 20160];

export function inheritedReminderRule(task, allDayMinutes = 540) {
  const {dueDate, reminderAt, isAllDay, installmentReminderRule} = task;
  if (reminderAt == null) return dueDate == null ? installmentReminderRule ?? null : null;
  const alarm = new Date(reminderAt), alarmMinute = alarm.getHours() * 60 + alarm.getMinutes();
  if (dueDate == null) return 'clock:0:' + alarmMinute;
  if (resolveInstallmentReminder(installmentReminderRule, dueDate, isAllDay) === reminderAt) return installmentReminderRule;
  const due = new Date(dueDate), clock = isAllDay ? allDayMinutes : due.getHours() * 60 + due.getMinutes();
  const lead = installmentLeads.find(minutes => taskReminderTrigger(dueDate, isAllDay, minutes, clock) === reminderAt);
  if (lead != null) return ['preset', lead, clock].join(':');
  const days = (Date.parse(dateKey(dueDate)) - Date.parse(dateKey(reminderAt))) / 86400000;
  return ['clock', days, alarmMinute].join(':');
}

export function resolveInstallmentReminder(rule, due, allDay) {
  if (typeof rule !== 'string' || due == null) return null;
  const match = /^(preset|clock):(-?[0-9]+):([0-9]+)$/.exec(rule);
  if (!match) return null;
  const value = Number(match[2]), clock = Number(match[3]);
  if (!Number.isSafeInteger(value) || clock > 1439) return null;
  if (match[1] === 'preset') return installmentLeads.includes(value) ? taskReminderTrigger(due, allDay, value, clock) : null;
  const date = new Date(due);
  date.setDate(date.getDate() - value);
  date.setHours(Math.floor(clock / 60), clock % 60, 0, 0);
  return Number.isFinite(+date) ? +date : null;
}

export function moveTaskReminder(oldDue, reminder, newDue, oldAllDay, newAllDay, allDayMinutes = 540) {
  const days = (Date.parse(dateKey(oldDue)) - Date.parse(dateKey(reminder))) / 86400000;
  if (dayReminderLeads.has(days)) {
    if (oldAllDay && newAllDay) {
      const d = new Date(newDue), alarm = new Date(reminder);
      return +new Date(d.getFullYear(), d.getMonth(), d.getDate() - days,
        alarm.getHours(), alarm.getMinutes(), alarm.getSeconds(), alarm.getMilliseconds());
    }
    const lead = days * 1440;
    if (taskReminderTrigger(oldDue, oldAllDay, lead, allDayMinutes) === reminder) {
      return taskReminderTrigger(newDue, newAllDay, lead, allDayMinutes);
    }
  }
  return newDue - (oldDue - reminder);
}

export function shiftExtraReminders(extraReminders, oldDue, newDue, oldAllDay, newAllDay, days, allDayMinutes = 540, disabled = false) {
  if (disabled || newDue == null || !Array.isArray(extraReminders) || !extraReminders.length) return [];
  const next = extraReminders
    .map(ts => oldDue != null ? moveTaskReminder(oldDue, ts, newDue, oldAllDay, newAllDay, allDayMinutes) : (days != null ? ts + days * 86400000 : ts))
    .filter(ts => Number.isFinite(ts));
  return Array.from(new Set(next)).sort((a, b) => a - b).slice(0, 4);
}

export function parseRecurrenceRule(raw) {
  const cleaned = String(raw ?? '').trim().replace(/^RRULE:/i, '');
  if (!cleaned) return null;
  const parts = {};
  for (const entry of cleaned.split(';')) {
    const idx = entry.indexOf('=');
    if (idx <= 0) continue;
    parts[entry.slice(0, idx).trim().toUpperCase()] = entry.slice(idx + 1).trim().toUpperCase();
  }
  const freq = parts.FREQ;
  if (!['DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY'].includes(freq)) return null;
  const parsedInterval = parseInt(parts.INTERVAL, 10);
  const interval = Number.isFinite(parsedInterval) && parsedInterval >= 1 ? parsedInterval : 1;
  const order = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'];
  const byDays = Array.from(new Set((parts.BYDAY ?? '').split(',').map(s => s.trim()).filter(s => order.includes(s))))
    .sort((a, b) => order.indexOf(a) - order.indexOf(b));
  const rawMonthDay = parseInt(parts.BYMONTHDAY, 10);
  const byMonthDay = rawMonthDay === -1 || (rawMonthDay >= 1 && rawMonthDay <= 31) ? rawMonthDay : null;
  const scheduleMode = parts['X-ZERO-FROM'] === 'COMPLETION' ? 'completion' : 'fixed';
  return {freq, interval, byDays, byMonthDay, scheduleMode};
}
export function serializeRecurrenceRule(rule) {
  if (!rule?.freq) return '';
  const parts = [`FREQ=${rule.freq}`];
  const interval = Math.max(1, parseInt(rule.interval, 10) || 1);
  if (interval > 1) parts.push(`INTERVAL=${interval}`);
  const order = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'];
  const byDays = Array.from(new Set((rule.byDays ?? []).filter(d => order.includes(d))))
    .sort((a, b) => order.indexOf(a) - order.indexOf(b));
  if (byDays.length) parts.push(`BYDAY=${byDays.join(',')}`);
  if (rule.byMonthDay === -1 || (rule.byMonthDay >= 1 && rule.byMonthDay <= 31)) {
    parts.push(`BYMONTHDAY=${rule.byMonthDay}`);
  }
  if (rule.scheduleMode === 'completion') parts.push('X-ZERO-FROM=COMPLETION');
  return parts.join(';');
}
function combineDateWithTimeOf(dayDate, timeSourceMillis) {
  const d = localDay(0, dayDate);
  if (timeSourceMillis != null) {
    const src = new Date(timeSourceMillis);
    d.setHours(src.getHours(), src.getMinutes(), src.getSeconds(), src.getMilliseconds());
  }
  return +d;
}
export function nextDue(rule, from, anchor, now) {
  const parsed = typeof rule === 'string' ? parseRecurrenceRule(rule) : rule;
  if (!parsed) return null;
  const step = parsed.interval, d = new Date(from), a = new Date(anchor);
  const days = parsed.byDays.map(s => ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'].indexOf(s)).filter(i => i >= 0).sort((x, y) => x - y);
  const minAllowed = +localDay(0, now);
  do {
    if (parsed.freq === 'DAILY') d.setDate(d.getDate() + step);
    else if (parsed.freq === 'WEEKLY') {
      const day = (d.getDay() + 6) % 7, next = days.find(i => i > day);
      d.setDate(d.getDate() + (days.length ? (next !== undefined ? next - day : 7 * step + days[0] - day) : 7 * step));
    } else if (['MONTHLY', 'YEARLY'].includes(parsed.freq)) {
      d.setDate(1);
      if (parsed.freq === 'MONTHLY') d.setMonth(d.getMonth() + step);
      else d.setFullYear(d.getFullYear() + step, a.getMonth(), 1);
      const lastDay = new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate();
      const targetDay = parsed.freq === 'MONTHLY'
        ? (parsed.byMonthDay === -1 ? lastDay : parsed.byMonthDay ? Math.min(parsed.byMonthDay, lastDay) : Math.min(a.getDate(), lastDay))
        : Math.min(a.getDate(), lastDay);
      d.setDate(targetDay);
    } else return null;
  } while (+d < minAllowed);
  return Number.isFinite(+d) ? +d : null;
}
export function nextDueOnComplete(rule, currentDue, anchor, now = Date.now()) {
  const parsed = typeof rule === 'string' ? parseRecurrenceRule(rule) : rule;
  if (!parsed) return null;
  if (parsed.scheduleMode === 'completion') {
    const base = combineDateWithTimeOf(now, currentDue);
    return nextDue(parsed, base, base, -Infinity);
  }
  const from = currentDue ?? +localDay(0, now);
  return nextDue(parsed, from, anchor ?? from, now);
}
export function nextDueOnSkip(rule, currentDue, anchor, now = Date.now()) {
  const parsed = typeof rule === 'string' ? parseRecurrenceRule(rule) : rule;
  if (!parsed) return null;
  const todayStart = +localDay(0, now), from = currentDue ?? todayStart;
  if (parsed.scheduleMode === 'completion') {
    const base = from < todayStart ? combineDateWithTimeOf(now, currentDue) : from;
    return nextDue(parsed, base, base, -Infinity);
  }
  return nextDue(parsed, from, anchor ?? from, now);
}
export function completeTask(db,id,now=Date.now()) {
  const t=db.tasks.find(t=>t.id===id);
  if(!t || t.isDeleted || t.isCompleted) return;
  Object.assign(t,{isCompleted:true,completedAt:+now,updatedAt:+now});
  const parsed=parseRecurrenceRule(t.recurrenceRule);
  if(!parsed) return;
  const from=t.dueDate ?? +localDay(0,now), anchor=t.recurrenceAnchor ?? from;
  const next=nextDueOnComplete(parsed,t.dueDate,anchor,now);
  if(next==null) return;
  const nextSeriesAnchor=parsed.scheduleMode==='completion' ? next : anchor;
  const days=(Date.parse(dateKey(next))-Date.parse(dateKey(from)))/86400000, links=new Map();
  const occurrenceId='zr1:'+next+':'+id.replace(/^zr1:[0-9]+:/,'');
  if(db.tasks.some(row=>row.id===occurrenceId))return;
  for(const old of treeRows(db.tasks,id).filter(row=>!row.isDeleted)) {
    const root=t===old, due=root ? next : shift(old.dueDate,days);
    const reminder=resolveInstallmentReminder(old.installmentReminderRule,due,old.isAllDay);
    const nextPrimary=old.reminderDisabled ? null : reminder ?? (old.reminderAt!=null && old.dueDate!=null && due!=null ? moveTaskReminder(old.dueDate,old.reminderAt,due,old.isAllDay,old.isAllDay) : shift(old.reminderAt,days));
    const nextExtra=shiftExtraReminders(old.extraReminders,old.dueDate,due,old.isAllDay,old.isAllDay,days,540,old.reminderDisabled).filter(ts=>ts!==nextPrimary);
    const copy=newTask(old.title,{...old,id:root?occurrenceId:crypto.randomUUID(),parentTaskId:root ? old.parentTaskId : links.get(old.parentTaskId),
      dueDate:due,reminderAt:nextPrimary,extraReminders:nextExtra,
      recurrenceAnchor:root ? nextSeriesAnchor : shift(old.recurrenceAnchor,days) ?? due,firstStepCompleted:false,
      plannedDate:null,plannedStartMinute:null,projectStartMonth:null,deferCount:0,isCompleted:false,completedAt:null,createdAt:+now,updatedAt:+now});
    links.set(old.id,copy.id);
    db.tasks.push(copy);
    db.taskTagCrossRefs.push(...db.taskTagCrossRefs.filter(r=>r.taskId===old.id).map(r=>({...r,taskId:copy.id})));
  }
}
export const triageItems=(tasks,now=Date.now())=>tasks.filter(t=>!t.isCompleted && !t.isDeleted &&
  !(t.plannedDate && t.plannedDate>=dateKey(now)) && (overdue(t,now) || (!t.parentTaskId && !t.folderId && t.dueDate==null))
).sort((a,b)=>(a.dueDate ?? Infinity)-(b.dueDate ?? Infinity) || a.createdAt-b.createdAt);

export function skipOccurrence(db,id,now=Date.now()) {
  const root=db.tasks.find(t=>t.id===id);
  const parsed=parseRecurrenceRule(root?.recurrenceRule);
  if(!root||root.isCompleted||root.isDeleted||!parsed)return;
  const current=root.dueDate??root.reminderAt, from=current??+localDay(0,now), anchor=root.recurrenceAnchor??from;
  const next=nextDueOnSkip(parsed,current,anchor,now);
  if(next==null)return;
  const nextSeriesAnchor=parsed.scheduleMode==='completion' ? next : anchor;
  const days=(Date.parse(dateKey(next))-Date.parse(dateKey(from)))/86400000;
  for(const t of treeRows(db.tasks,id).filter(t=>!t.isDeleted)) {
    const oldDue=t.dueDate;
    t.dueDate=t===root?next:shift(t.dueDate,days);
    t.reminderAt=t.reminderDisabled ? null : resolveInstallmentReminder(t.installmentReminderRule,t.dueDate,t.isAllDay) ?? shift(t.reminderAt,days);
    t.extraReminders=shiftExtraReminders(t.extraReminders,oldDue,t.dueDate,t.isAllDay,t.isAllDay,days,540,t.reminderDisabled).filter(ts=>ts!==t.reminderAt);
    t.recurrenceAnchor=t===root?nextSeriesAnchor:shift(t.recurrenceAnchor,days);
    if(t===root)t.deferCount=(t.deferCount??0)+1;
    Object.assign(t,{isCompleted:false,completedAt:null,firstStepCompleted:false,updatedAt:now});
  }
}

export function duplicateTaskSubtree(db,id,copySuffix=' (Copy)',now=Date.now()) {
  const root=db.tasks.find(t=>t.id===id && !t.isDeleted);
  if(!root) return null;
  const sources=treeRows(db.tasks,id).filter(r=>!r.isDeleted);
  const links=new Map();
  let orderBase=db.tasks.reduce((max,t)=>Math.max(max,t.sortOrder??0),0)+1;
  let rootCopy=null;
  for(const old of sources) {
    const isRoot=old===root;
    const copy=newTask(isRoot?old.title+copySuffix:old.title,{
      ...old,
      title:isRoot?old.title+copySuffix:old.title,
      id:crypto.randomUUID(),
      parentTaskId:isRoot?old.parentTaskId:links.get(old.parentTaskId),
      dueDate:null,
      isAllDay:true,
      reminderAt:null,
      extraReminders:[],
      plannedDate:null,
      plannedStartMinute:null,
      recurrenceAnchor:null,
      installmentReminderRule:null,
      projectStartMonth:null,
      deferCount:0,
      firstStepCompleted:false,
      isCompleted:false,
      completedAt:null,
      sortOrder:orderBase++,
      createdAt:+now,
      updatedAt:+now
    });
    links.set(old.id,copy.id);
    db.tasks.push(copy);
    for(const ref of db.taskTagCrossRefs.filter(r=>r.taskId===old.id)) {
      db.taskTagCrossRefs.push({taskId:copy.id,tagId:ref.tagId});
    }
    for(const att of db.taskAttachments.filter(a=>a.taskId===old.id)) {
      db.taskAttachments.push({taskId:copy.id,jpeg:att.jpeg});
    }
    for(const f of (db.taskFiles??[]).filter(r=>r.taskId===old.id).slice(0,6)) {
      db.taskFiles.push({...f,id:crypto.randomUUID(),taskId:copy.id,createdAt:+now});
    }
    if(isRoot) rootCopy=copy;
  }
  return rootCopy;
}

export function weeklyCalibration(db,startMillis,endMillis) {
  const tasks=db.tasks.filter(t=>!t.isDeleted);
  const byId=new Map(tasks.map(t=>[t.id,t]));
  const activeSessions=db.focusSessions.filter(s=>!s.isDeleted && s.durationSeconds>0);
  const weekSessions=activeSessions.filter(s=>s.completedAt>=startMillis && s.completedAt<endMillis);
  const rootOf=task=>{
    let root=task;
    const seen=new Set([task.id]);
    while(root.parentTaskId && byId.has(root.parentTaskId)) {
      const parent=byId.get(root.parentTaskId);
      if(!seen.add(parent.id)) break;
      root=parent;
    }
    return root;
  };
  const projectSeconds=new Map();
  for(const s of weekSessions) {
    const task=s.taskId?byId.get(s.taskId):null;
    if(!task) continue;
    const root=rootOf(task);
    projectSeconds.set(root.id,(projectSeconds.get(root.id)??0)+s.durationSeconds);
  }
  const projectBreakdown=[...projectSeconds.entries()]
    .map(([rid,sec])=>({root:byId.get(rid),minutes:Math.floor(sec/60)}))
    .filter(e=>e.root && e.minutes>0)
    .sort((a,b)=>b.minutes-a.minutes)
    .slice(0,5);
  const totalSecondsByTask=new Map();
  for(const s of activeSessions) {
    if(!s.taskId) continue;
    totalSecondsByTask.set(s.taskId,(totalSecondsByTask.get(s.taskId)??0)+s.durationSeconds);
  }
  const candidateIds=new Set();
  for(const s of weekSessions) if(s.taskId) candidateIds.add(s.taskId);
  for(const t of tasks) if(t.isCompleted && (t.completedAt??0)>=startMillis && (t.completedAt??0)<endMillis) candidateIds.add(t.id);
  const entries=[...candidateIds].map(tid=>{
    const task=byId.get(tid);
    const est=task?.estimatedMinutes;
    const actual=Math.floor((totalSecondsByTask.get(tid)??0)/60);
    if(!task || !(est>0) || actual<=0) return null;
    return {task,estimatedMinutes:est,actualMinutes:actual,deltaMinutes:actual-est};
  }).filter(Boolean).sort((a,b)=>Math.abs(b.deltaMinutes)-Math.abs(a.deltaMinutes)).slice(0,5);
  const totalEstimatedMinutes=entries.reduce((s,e)=>s+e.estimatedMinutes,0);
  const totalActualMinutes=entries.reduce((s,e)=>s+e.actualMinutes,0);
  const biasPercent=totalEstimatedMinutes>0?Math.round(((totalActualMinutes-totalEstimatedMinutes)*100)/totalEstimatedMinutes):null;
  return {
    totalFocusMinutes:Math.floor(weekSessions.reduce((s,r)=>s+r.durationSeconds,0)/60),
    sessionCount:weekSessions.length,
    projectBreakdown,
    entries,
    totalEstimatedMinutes,
    totalActualMinutes,
    biasPercent
  };
}

function pad2(n) {return String(n).padStart(2,'0');}
function icsStampUtc(ms) {
  const d=new Date(ms);
  return `${d.getUTCFullYear()}${pad2(d.getUTCMonth()+1)}${pad2(d.getUTCDate())}T${pad2(d.getUTCHours())}${pad2(d.getUTCMinutes())}${pad2(d.getUTCSeconds())}Z`;
}
function icsLocalDate(dateStr) {return dateStr.replace(/-/g,'');}
function icsNextDate(dateStr) {
  const [y,m,d]=dateStr.split('-').map(Number);
  const dt=new Date(y,m-1,d+1);
  return `${dt.getFullYear()}${pad2(dt.getMonth()+1)}${pad2(dt.getDate())}`;
}
function icsLocalDateTime(dateStr,totalMinutes) {
  const [y,m,d]=dateStr.split('-').map(Number);
  const clamped=Math.max(0,Math.min(23*60+59,totalMinutes));
  const dt=new Date(y,m-1,d,Math.floor(clamped/60),clamped%60,0);
  return `${dt.getFullYear()}${pad2(dt.getMonth()+1)}${pad2(dt.getDate())}T${pad2(dt.getHours())}${pad2(dt.getMinutes())}00`;
}
function escapeIcsText(value) {
  return String(value??'').replace(/\\/g,'\\\\').replace(/\r\n?/g,'\n').replace(/\n/g,'\\n').replace(/;/g,'\\;').replace(/,/g,'\\,');
}

export const EVENT_COLORS = {
  ACCENT: 'var(--accent)',
  BLUE: '#2563EB',
  SAGE: '#2E6F5E',
  AMBER: '#B45309',
  CORAL: '#C2410C',
  VIOLET: '#6D28D9'
};

export function expandCalendarEventsForRange(events, rangeStartKey, rangeEndKey) {
  const byDate = new Map();
  if (!Array.isArray(events) || !events.length || rangeEndKey < rangeStartKey) return byDate;
  const [sy, sm, sd] = rangeStartKey.split('-').map(Number);
  const [ey, em, ed] = rangeEndKey.split('-').map(Number);
  const rangeStartMs = +new Date(sy, sm - 1, sd, 0, 0, 0, 0);
  const rangeEndExclMs = +new Date(ey, em - 1, ed + 1, 0, 0, 0, 0);

  const pushOcc = (event, occStart, occEnd) => {
    if (event.isAllDay) {
      const sKey = dateKey(occStart);
      const endD = new Date(Math.max(occStart, occEnd));
      const eAdj = (occEnd > occStart && endD.getHours() === 0 && endD.getMinutes() === 0)
        ? new Date(occEnd - 1) : endD;
      const eKey = dateKey(eAdj) < sKey ? sKey : dateKey(eAdj);
      if (eKey < rangeStartKey || sKey > rangeEndKey) return;
      let cur = new Date((sKey < rangeStartKey ? rangeStartKey : sKey) + 'T12:00');
      const last = eKey > rangeEndKey ? rangeEndKey : eKey;
      while (dateKey(cur) <= last) {
        const k = dateKey(cur);
        if (!byDate.has(k)) byDate.set(k, []);
        byDate.get(k).push({event, occurrenceStartMillis: occStart, occurrenceEndMillis: occEnd});
        cur.setDate(cur.getDate() + 1);
      }
      return;
    }
    const effEnd = occEnd <= occStart ? occStart + 1 : occEnd;
    if (occStart >= rangeEndExclMs || effEnd <= rangeStartMs) return;
    let cur = new Date(Math.max(rangeStartMs, +localDay(0, occStart)));
    const lastMs = Math.min(rangeEndExclMs - 1, effEnd - 1);
    while (+cur <= lastMs) {
      const k = dateKey(cur);
      const dayStart = +cur;
      const dayEnd = +new Date(cur.getFullYear(), cur.getMonth(), cur.getDate() + 1, 0, 0, 0, 0);
      if (occStart < dayEnd && effEnd > dayStart) {
        if (!byDate.has(k)) byDate.set(k, []);
        byDate.get(k).push({event, occurrenceStartMillis: occStart, occurrenceEndMillis: occEnd});
      }
      cur.setDate(cur.getDate() + 1);
    }
  };

  for (const event of events) {
    if (event.isDeleted) continue;
    const rule = parseRecurrenceRule(event.recurrenceRule);
    if (!rule) {
      pushOcc(event, event.startMillis, event.endMillis);
      continue;
    }
    const duration = Math.max(0, event.endMillis - event.startMillis);
    let cursor = event.startMillis, guard = 0;
    while (cursor < rangeEndExclMs && guard < 4096) {
      pushOcc(event, cursor, cursor + duration);
      const next = nextDue(rule, cursor, event.startMillis, -Infinity);
      if (next == null || next <= cursor) break;
      cursor = next;
      guard++;
    }
  }
  for (const [, list] of byDate) {
    list.sort((a, b) => Number(!a.event.isAllDay) - Number(!b.event.isAllDay) ||
      a.occurrenceStartMillis - b.occurrenceStartMillis ||
      a.event.title.localeCompare(b.event.title));
  }
  return byDate;
}

export function exportIcs(tasks, now = Date.now(), calendarEvents = []) {
  const stamp=icsStampUtc(now);
  const lines=['BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//ZERO//ZERO Todo//EN','CALSCALE:GREGORIAN'];
  const emit=(uid,dateStr,startMinute,durationMinutes,task)=>{
    lines.push('BEGIN:VEVENT',`UID:${uid}`,`DTSTAMP:${stamp}`);
    if(startMinute==null){
      lines.push(`DTSTART;VALUE=DATE:${icsLocalDate(dateStr)}`,`DTEND;VALUE=DATE:${icsNextDate(dateStr)}`);
    } else {
      const startMin=Math.max(0,Math.min(23*60+59,startMinute));
      const dur=Math.max(15,durationMinutes??15);
      const endMin=startMin+dur;
      const [y,m,d]=dateStr.split('-').map(Number);
      const startDt=new Date(y,m-1,d,Math.floor(startMin/60),startMin%60,0);
      const endDt=new Date(startDt.getTime()+dur*60000);
      const endKey=`${endDt.getFullYear()}-${pad2(endDt.getMonth()+1)}-${pad2(endDt.getDate())}`;
      lines.push(
        `DTSTART:${icsLocalDateTime(dateStr,startMin)}`,
        `DTEND:${icsLocalDateTime(endKey,endDt.getHours()*60+endDt.getMinutes())}`
      );
      void endMin;
    }
    lines.push(`SUMMARY:${escapeIcsText(task.title)}`);
    if(task.description?.trim()) lines.push(`DESCRIPTION:${escapeIcsText(task.description)}`);
    lines.push('END:VEVENT');
  };
  for(const task of tasks) {
    if(task.isDeleted || task.isCompleted) continue;
    if(task.plannedDate && /^\d{4}-\d{2}-\d{2}$/.test(task.plannedDate)) {
      emit(`plan-${task.id}@zero.todo`,task.plannedDate,task.plannedStartMinute,task.estimatedMinutes??15,task);
      continue;
    }
    if(task.dueDate!=null) {
      const due=new Date(task.dueDate);
      const dk=dateKey(due);
      const min=task.isAllDay?null:due.getHours()*60+due.getMinutes();
      emit(`due-${task.id}@zero.todo`,dk,min,30,task);
    }
  }
  for(const ev of calendarEvents ?? []) {
    if(ev.isDeleted) continue;
    lines.push('BEGIN:VEVENT',`UID:event-${ev.id}@zero.todo`,`DTSTAMP:${stamp}`);
    const s = new Date(ev.startMillis), e = new Date(Math.max(ev.startMillis, ev.endMillis));
    if(ev.isAllDay) {
      const sk = dateKey(s);
      const ek = (e > s && e.getHours()===0 && e.getMinutes()===0) ? dateKey(e) : icsNextDate(dateKey(e));
      lines.push(`DTSTART;VALUE=DATE:${icsLocalDate(sk)}`,`DTEND;VALUE=DATE:${ek.replace(/-/g,'')}`);
    } else if(ev.recurrenceRule) {
      const zone=Intl.DateTimeFormat().resolvedOptions().timeZone;
      lines.push(
        `DTSTART;TZID=${zone}:${icsLocalDateTime(dateKey(s), s.getHours()*60+s.getMinutes())}`,
        `DTEND;TZID=${zone}:${icsLocalDateTime(dateKey(e), e.getHours()*60+e.getMinutes())}`
      );
    } else {
      lines.push(`DTSTART:${icsStampUtc(ev.startMillis)}`,`DTEND:${icsStampUtc(e.getTime())}`);
    }
    lines.push(`SUMMARY:${escapeIcsText(ev.title)}`);
    if(ev.location?.trim()) lines.push(`LOCATION:${escapeIcsText(ev.location)}`);
    if(Number.isFinite(ev.locationLatitude) && Number.isFinite(ev.locationLongitude)) {
      lines.push(`GEO:${ev.locationLatitude};${ev.locationLongitude}`);
    }
    if(ev.notes?.trim()) lines.push(`DESCRIPTION:${escapeIcsText(ev.notes)}`);
    if(ev.url?.trim()) lines.push(`URL:${ev.url.trim().replace(/[\r\n]/g,'')}`);
    const rule=ev.recurrenceRule?.trim().replace(/^RRULE:/i,'').split(';').filter(part=>!/^X-ZERO-/i.test(part)).join(';');
    if(rule) lines.push(`RRULE:${rule}`);
    if(ev.reminderMinutesBefore!=null) {
      lines.push('BEGIN:VALARM','ACTION:DISPLAY',`DESCRIPTION:${escapeIcsText(ev.title)}`,`TRIGGER:-PT${Math.max(0,ev.reminderMinutesBefore)}M`,'END:VALARM');
    }
    lines.push('END:VEVENT');
  }
  lines.push('END:VCALENDAR');
  return lines.join('\r\n')+'\r\n';
}

export function shiftPlannedTime(task, deltaMinutes) {
  if(!task || task.isDeleted || task.isCompleted || task.plannedStartMinute==null) return null;
  return Math.max(0,Math.min(23*60+45,task.plannedStartMinute+deltaMinutes));
}

export function rollingEstimationBias(db, now = Date.now(), windowDays = 30) {
  const cutoff = now - windowDays * 86400000;
  const secondsByTask = new Map();
  for(const s of db.focusSessions ?? []) {
    if(s.isDeleted || !(s.durationSeconds > 0)) continue;
    if(s.completedAt < cutoff || s.completedAt > now) continue;
    if(!s.taskId) continue;
    secondsByTask.set(s.taskId, (secondsByTask.get(s.taskId) ?? 0) + s.durationSeconds);
  }
  let calibratedTaskCount = 0, totalEstimatedMinutes = 0, totalActualMinutes = 0;
  for(const t of db.tasks ?? []) {
    if(t.isDeleted) continue;
    const est = t.estimatedMinutes;
    if(!(est > 0)) continue;
    const actual = Math.floor((secondsByTask.get(t.id) ?? 0) / 60);
    if(actual <= 0) continue;
    calibratedTaskCount++;
    totalEstimatedMinutes += est;
    totalActualMinutes += actual;
  }
  if(calibratedTaskCount < 2 || totalEstimatedMinutes <= 0 || totalActualMinutes < 15) return null;
  const rawRatio = totalActualMinutes / totalEstimatedMinutes;
  const biasPercent = Math.round((rawRatio - 1) * 100);
  if(Math.abs(biasPercent) < 15) return null;
  return {
    calibratedTaskCount,
    totalEstimatedMinutes,
    totalActualMinutes,
    biasPercent,
    multiplier: Math.max(0.75, Math.min(2.5, rawRatio))
  };
}

export function normalizeHapticIntensity(value) {
  const key = String(value ?? '').trim().toLowerCase();
  if (key === 'off' || key === 'light' || key === 'strong') return key;
  return 'medium';
}

export function hapticDurationMs(intensity) {
  switch (normalizeHapticIntensity(intensity)) {
    case 'off': return 0;
    case 'light': return 10;
    case 'strong': return 38;
    default: return 22;
  }
}
