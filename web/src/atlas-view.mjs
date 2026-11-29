import {btn, esc, fmtDate, icon, lang, tr} from './ui.mjs';
import {runway, triageItems} from './model.mjs';
import {navigationUrl} from './integrations.mjs';
import {signInButton} from './cloud-account.mjs';

function meters(a,b) {
  const radians = degrees => degrees * Math.PI / 180;
  const h = Math.sin(radians(b.latitude-a.latitude)/2)**2 +
    Math.cos(radians(a.latitude))*Math.cos(radians(b.latitude))*Math.sin(radians(b.longitude-a.longitude)/2)**2;
  return Math.round(12_742_000*Math.asin(Math.min(1,Math.sqrt(h))));
}
function distanceText(value) {
  if (value == null) return '';
  return new Intl.NumberFormat(lang,{style:'unit',unit:value<1000?'meter':'kilometer',
    maximumFractionDigits:value<1000?0:1}).format(value<1000?value:value/1000);
}

function snapshot(db,u) {
  const {queue,todayActionIds}=runway(db.tasks,u);
  const eligible=t=>!t.isCompleted && !t.isDeleted &&
    (!u.atlasToday || t.id===u.temporary || todayActionIds?.has(t.id));
  const open=new Map(db.tasks.filter(eligible).map(task=>[task.id,task]));
  const tags=new Map(db.tags.filter(tag=>!tag.isDeleted).map(tag=>[tag.id,tag]));
  const covered=new Set(), byTag=new Map();
  // A task filed under a child tag also uses locations on its ancestors.
  for(const {taskId,tagId} of db.taskTagCrossRefs) {
    if(!open.has(taskId)) continue;
    const visited=new Set();
    for(let tag=tags.get(tagId); tag && !visited.has(tag.id); tag=tags.get(tag.parentId)) {
      visited.add(tag.id);
      if(!tag.isPlaceTag) continue;
      if(!byTag.has(tag.id)) byTag.set(tag.id,new Set());
      byTag.get(tag.id).add(taskId);
    }
  }
  const groups=[];
  for(const p of db.tagPlaces) {
    const ids=byTag.get(p.tagId);
    if(p.isEnabled===false || !ids?.size) continue;
    const tasks=[...ids].map(id=>open.get(id)).sort((a,b)=>a.priority-b.priority ||
      a.sortOrder-b.sortOrder || a.createdAt-b.createdAt);
    ids.forEach(id=>covered.add(id));
    const tag=tags.get(p.tagId), parts=[], seen=new Set();
    for(let current=tag; current&&!seen.has(current.id);current=tags.get(current.parentId)) {
      seen.add(current.id); parts.unshift(current.name);
    }
    const distance=u.location ? meters(u.location,p):null;
    groups.push({p:{...p,taskCount:tasks.length},tagPath:parts.join(' / '),tasks,distance,inside:distance!==null && distance<=(p.radiusMeters??150)});
  }
  groups.sort((a,b)=>Number(b.inside)-Number(a.inside) || (a.distance??Infinity)-(b.distance??Infinity) ||
    a.tasks[0].priority-b.tasks[0].priority);
  return {groups,anywhere:queue.filter(t=>eligible(t) && !covered.has(t.id))};
}

export function atlasGroups(db,u) { return snapshot(db,u).groups; }

// Match AtlasQuestBuilder's nearest-branch, nearest-neighbour route (up to six stops).
export function atlasRoute(groups,u) {
  if(!u.location || u.atlasRoute===false) return [];
  const nearest=new Map();
  for(const {p} of groups) {
    const previous=nearest.get(p.tagId);
    if(!previous || meters(u.location,p)<meters(u.location,previous)) nearest.set(p.tagId,p);
  }
  const result=[u.location];
  while(nearest.size && result.length<=6) {
    const last=result.at(-1);
    const next=[...nearest.values()].reduce((a,b)=>meters(a,last)<=meters(b,last)?a:b);
    result.push(next); nearest.delete(next.tagId);
  }
  return result.length>1?result.map(({latitude,longitude})=>({latitude,longitude})):[];
}
const hudIcon=(action,key,art,attr='')=>btn(action,tr(key),{art,only:true,attr,cls:'atlas-tool'});
const svg=(path)=>`<svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${path}</svg>`;
const palette=svg('<path d="M12 3a9 9 0 1 0 0 18c2 0 2.6-1.6 1.6-2.9-.8-1.2-.2-2.7 1.3-2.7H17a4 4 0 0 0 4-4c0-4.5-4.2-8.4-9-8.4Z"/><circle cx="7.3" cy="11.8" r=".85"/><circle cx="9.8" cy="7.7" r=".85"/><circle cx="15" cy="7.6" r=".85"/>');
const target=svg('<circle cx="12" cy="12" r="7"/><circle cx="12" cy="12" r="2"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3"/>');
const routeArt=svg('<circle cx="6" cy="18" r="2"/><circle cx="18" cy="6" r="2"/><path d="M6 16v-3a3 3 0 0 1 3-3h6a3 3 0 0 0 3-3"/>');
const bearing=svg('<path d="m20 4-5.7 16-3.2-7.1L4 9.7 20 4Z"/>');
function tool(action,label,art,attr='') {
  return `<button type="button" class="atlas-tool" data-action="${action}" aria-label="${esc(label)}" title="${esc(label)}" ${attr}>${art}</button>`;
}
function anywhereMenu(tasks) {
  if(!tasks.length) return '';
  return `<details class="atlas-menu"><summary>${icon('all')}${esc(tr('atlas_anywhere_chip',tasks.length))}</summary>
    <div class="atlas-menu-list"><h3>${esc(tr('atlas_anywhere_sheet_title',tasks.length))}</h3>
    ${tasks.map(t=>`<div class="atlas-anywhere-row">${btn('task',t.title,{id:t.id})}${btn('complete',tr('atlas_hold_complete'),{id:t.id,art:'check',only:true})}</div>`).join('')}</div></details>`;
}
function placeMenu(groups,selected) {
  const count=esc(tr('atlas_places_count',groups.length));
  if(groups.length<2) return `<small>${count}</small>`;
  return `<details class="atlas-menu atlas-place-menu"><summary aria-label="${esc(tr('web_places'))}">${count}${icon('arrow')}</summary>
    <div class="atlas-menu-list">${groups.map(g=>btn('atlasplace',g.p.label,{id:g.p.id,art:'pin',
      attr:g===selected?'aria-current="true"':''})).join('')}</div></details>`;
}
function questCard(group,u) {
  if(!group) return `<section class="atlas-card atlas-empty"><h2>${esc(tr('atlas_empty_title'))}</h2><p>${esc(tr('atlas_empty_desc'))}</p>
    ${btn('newgroup',tr('atlas_open_vault_tags'),{id:'tag',cls:'atlas-cta',art:'tag'})}</section>`;
  const {p,tasks,tagPath,distance,inside}=group;
  const idx=Math.max(0,tasks.findIndex(t=>t.id===u.atlasTaskId)), task=tasks[idx];
  const range=inside?tr('atlas_inside_geofence'):distanceText(distance);
  const navigation=['google','amap'].map(provider=>{
    const label=tr('map_route_with',tr(provider==='amap'?'atlas_amap_title':'atlas_map_google'));
    return `<a class="atlas-navigate" data-route-provider="${provider}" href="${esc(navigationUrl(p,provider))}" target="_blank" rel="noopener noreferrer">${bearing}<span>${esc(label)}</span></a>`;
  }).join('');
  const dueOptions={month:'short',day:'numeric',...(task.isAllDay?{}:{hour:'numeric',minute:'2-digit'})};
  return `<section class="atlas-card${inside?' atlas-inside':''}"><div class="atlas-destination"><div><h2>${esc(p.label)}</h2><small>#${esc(tagPath)}${range?' · '+esc(range):''}</small></div>${navigation}</div>
    ${task.dueDate!=null?`<p class="atlas-deadline">${esc(tr('atlas_task_deadline',fmtDate(task.dueDate,dueOptions)))}</p>`:''}
    <div class="atlas-actions"><div class="atlas-selector">${btn('task',task.title,{id:task.id,cls:'atlas-task-title'})}
    ${tasks.length>1 ? btn('atlastask',tr('atlas_previous_task'),{id:tasks[(idx+tasks.length-1)%tasks.length].id,art:'prev',only:true})+
      `<small>${esc(tr('atlas_open_tasks_at_place',idx+1,tasks.length))}</small>`+
      btn('atlastask',tr('atlas_next_task'),{id:tasks[(idx+1)%tasks.length].id,art:'arrow',only:true}):''}</div>
    <button type="button" class="atlas-complete" data-action="complete" data-id="${esc(task.id)}" aria-label="${esc(tr('atlas_hold_complete'))}">${icon('check')}<span>${esc(tr('atlas_hold_short'))}</span></button></div></section>`;
}
function displayMenu(u) {
  const dark=u.atlasDark ?? (globalThis.document?.documentElement?.dataset?.theme==='dark');
  const threeD=u.atlas3D!==false;
  return `<details class="atlas-display"><summary class="atlas-tool" aria-label="${esc(tr('map_display'))}" title="${esc(tr('map_display'))}">${icon('triage')}</summary>
    <div class="atlas-display-options">
    ${btn('atlasdark',tr(dark?'settings_theme_light':'settings_theme_dark'),{cls:'atlas-sdk-option',art:'today'})}
    ${btn('atlas3d',tr(threeD?'atlas_mode_2d':'atlas_mode_3d'),{cls:'atlas-sdk-option',art:'vault'})}
    ${btn('mapsettings',tr('atlas_map_settings'),{art:'gear'})}</div></details>`;
}
export function atlasView(state,u) {
  const db=state.backup;
  const {groups,anywhere}=snapshot(db,u), selected=groups.find(g=>g.p.id===u.place)??groups[0];
  const triage=triageItems(db.tasks).length;
  return `<section class="atlas-execution" aria-label="${esc(tr('atlas_brand'))}"><div class="atlas-stage">
    <div id="atlas-map"></div><div class="atlas-chrome"><div class="atlas-topline">
      <div class="atlas-status"><i aria-hidden="true"></i><b>${esc(tr('atlas_brand'))}</b><span aria-hidden="true">·</span>${placeMenu(groups,selected)}</div>
      <div class="atlas-tools">${hudIcon('capture','shortcut_quick_input','plus')}${tool('themes',tr('cd_switch_execute_theme'),palette)}${hudIcon('settings','cd_open_settings','gear')}</div></div>
      <div class="atlas-chips">${btn('atlasscope',tr(u.atlasToday?'atlas_scope_today':'atlas_scope_all'),{attr:`aria-pressed="${!!u.atlasToday}"`})}
      ${signInButton()}${anywhereMenu(anywhere)}
      ${triage?`<button type="button" data-action="triage" aria-label="${esc(tr('now_triage_pill',triage))}">${icon('triage')}${triage}</button>`:''}
      ${u.location?'':btn('atlaslocate',tr('atlas_gps_need_perm')+' · '+tr('atlas_grant_gps'),{art:'pin'})}</div>
      <div class="atlas-dock">${displayMenu(u)}
      ${u.location && selected?tool('atlasroute',tr('atlas_toggle_route'),routeArt,`aria-pressed="${u.atlasRoute!==false}"`):''}
      ${tool('atlaslocate',tr('atlas_recenter'),target)}</div></div></div>
    <div class="atlas-lower"><p data-map-status role="status"></p>${questCard(selected,u)}</div></section>`;
}
