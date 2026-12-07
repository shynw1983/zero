import {tr,esc,btn,formLabel as field,input,select,textArea,pathsFor,priority} from './ui.mjs';
import {dateKey,treeRows,EVENT_COLORS} from './model.mjs';
export const submit=k=>`<button type="submit" class="primary">${esc(tr(k))}</button>`;
export const form=(key,body,id='')=>`<form data-form="${key}" data-id="${esc(id)}">${body}</form>`;
export function captureDialog(db,u,parentId='',initial='') {
  return form('capture',field(tr('web_title'),input('title',initial,'text',`required autofocus placeholder="${esc(tr('web_capture_hint'))}"`))+
    field(tr('web_folder'),select('folderId',[['',tr('nav_inbox')],...pathsFor(db.folders)],parentId ? db.tasks.find(t=>t.id===parentId)?.folderId : u.page==='folder'?u.scope:''))+
    `<div class="pair">${field(tr('plan_date_label'),input('plannedDate',u.page==='calendar'?u.day:u.page==='today'?dateKey():'','date'))}${field(tr('deadline'),input('due','','date'))}</div>`+
    `<div class="wrap">${submit('web_add')}${btn('voice',tr('cd_voice_capture'),{art:'volume',only:true})}${btn('ai',tr('ai_capture_title'),{art:'bolt'})}</div>`,parentId);
}
export function groupDialog(db,key,id) {
  const tag=key==='tag',rows=tag?db.tags:db.folders,r=rows.find(a=>a.id===id);
  const disallowed=new Set(treeRows(rows,id,'parentId').map(r=>r.id));
  return form('group',input('type',key,'hidden')+field(tr(tag?'web_tag':'web_folder'),input('name',r?.name,'text','required autofocus'))+
    (r?`<label class="checkline"><input type="checkbox" name="expanded" ${r.isExpanded!==false?'checked':''}>${tr('cd_expand')}</label>`:'')+field(tr('web_parent'),select('parentId',[['',tr('web_root')],...pathsFor(rows).filter(([rid])=>!disallowed.has(rid))],r?.parentId))+
    (tag?`<label class="checkline"><input type="checkbox" name="isPlace" ${r?.isPlaceTag?'checked':''}>${tr('place_tag_enable_label')}</label>${field(tr('place_trigger_mode_label'),select('trigger',[['ENTER',tr('place_trigger_enter')],['EXIT',tr('place_trigger_exit')],['BOTH',tr('place_trigger_both')]],r?.placeTriggerMode??'ENTER'))}`:'')+
    `<div class="wrap">${submit('action_save')}${r?btn('ordergroup',tr('web_move_up'),{id:key+':'+id+':-1'})+btn('ordergroup',tr('web_move_down'),{id:key+':'+id+':1'})+btn('delgroup',tr('action_delete'),{id:key+':'+id}):''}</div>`,id)+
    (tag&&id?`<section class="stack"><h3>${tr('web_places')}</h3>${db.tagPlaces.filter(p=>p.tagId===id).map(p=>btn('editplace',p.label,{id:p.id,art:'pin'})).join('')}${btn('newplace',tr('place_confirm_add_title'),{id,art:'plus'})}</section>`:'');
}
export function placeDialog(tagId,p={}) {
  return form('place',input('tag',tagId,'hidden')+field(tr('place_label_placeholder'),input('label',p.label,'text','required'))+
    `<div class="event-loc-row">${field(tr('place_search_btn'),input('placeSearch','','search',`placeholder="${esc(tr('place_search_placeholder'))}"`))}${btn('placesearch',tr('place_search_btn'),{art:'search',only:true})}</div>`+
    `<div class="place-suggest" data-place-suggest="place" hidden></div>`+
    `<div class="pair">${field(tr('web_latitude'),input('latitude',p.latitude,'number','required min="-90" max="90" step="any"'))}${field(tr('web_longitude'),input('longitude',p.longitude,'number','required min="-180" max="180" step="any"'))}</div>`+
    field(tr('place_radius_label'),input('radius',p.radiusMeters??150,'number','required min="50" max="3000"'))+
    btn('locate',tr('place_use_current_btn'),{art:'pin'})+`<div class="wrap">${submit('action_save')}${p.id?btn('delplace',tr('action_delete'),{id:p.id}):''}</div>`,p.id);
}
export function filterDialog(u,savedFilters=[]) {
  const f=u.filters??{};
  const savedRows=savedFilters.length?`<section class="stack"><h3>${esc(tr('vault_saved_views_section'))}</h3>${savedFilters.map(v=>`<div class="saved-filter-row">${btn('loadfilterview',v.name||tr('vault_saved_filter_short'),{id:v.id,cls:'flat saved-filter-pick'})}${btn('deletefilterview',tr('vault_filter_delete_view'),{id:v.id,art:'close',only:true})}</div>`).join('')}</section>`:'';
  return form('filters',field(tr('cd_task_sort'),select('sort',[['manual','sort_manual'],['due','sort_due_date'],['priority','sort_priority'],['created','sort_created'],['month','sort_project_month']].map(([v,k])=>[v,tr(k)]),u.sort))+
    field(tr('web_filters'),select('status',[['',tr('vault_filter_any_status')],['open',tr('vault_filter_open')],['done',tr('action_completed')]],f.status))+
    field(tr('deadline'),select('date',[['',tr('vault_filter_any_date')],['today',tr('nav_today')],['week',tr('nav_next_7_days')],['late',tr('vault_filter_overdue')],['none',tr('vault_filter_no_date')]],f.date))+
    field(tr('detail_priority'),select('priority',[['',tr('web_all')],...[1,2,3,4].map(i=>[i,priority(i)])],f.priority))+
    `<label class="checkline"><input type="checkbox" name="assigned" ${f.assigned?'checked':''}>${esc(tr('filter_assigned_to_me'))}</label>`+
    field(tr('vault_filter_name_hint'),input('viewName','','text',`maxlength="48" placeholder="${esc(tr('vault_filter_name_hint'))}"`))+
    `<div class="wrap">${submit('action_apply')}<button type="submit" value="save" name="op">${tr('vault_filter_save')}</button></div>`)+savedRows;
}
export {triageOverlay as triageDialog,focusOverlay as focusDialog} from './overlays.mjs';
export function backupPreview(before,after) {
  const counts=db=>['tasks','folders','tags','focusSessions'].map(key=>db[key].filter(t=>!t.isDeleted).length);
  const a=new Map(before.tasks.map(t=>[t.id,t])),b=new Map(after.tasks.map(t=>[t.id,t]));
  const added=[...b.keys()].filter(id=>!a.has(id)).length,removed=[...a.keys()].filter(id=>!b.has(id)).length;
  const changed=[...b].filter(([id,t])=>a.has(id) && JSON.stringify(a.get(id))!==JSON.stringify(t)).length;
  return `<p>${tr('restore_local_contents',...counts(before))}</p><p>${tr('restore_backup_contents',...counts(after))}</p><p>${tr('restore_task_diff',added,removed,changed)}</p><p>${tr('restore_replace_warning')}</p>${btn('importconfirm',tr('restore_replace_action'),{cls:'primary'})}`;
}
export function batchDialog(db) {
  return [['batchmove','folder','vault_batch_move',[['',tr('nav_inbox')],...pathsFor(db.folders)]],
    ['batchtag','tag','vault_batch_tag',pathsFor(db.tags)]].filter(([, , ,choices])=>choices.length).map(([k,n,s,c])=>form(k,field(tr(s),select(n,c))+submit('action_apply'))).join('')+
    form('batchdate',field(tr('deadline'),input('due','','date'))+submit('action_apply'));
}
export function aiDialog() {
  return form('extract',field(tr('ai_capture_input_placeholder'),textArea('text','', 'autofocus'))+
    field(tr('ai_capture_gallery_btn'),'<input type="file" name="image" accept="image/jpeg,image/png,image/webp,image/gif">')+submit('ai_capture_analyze_btn'));
}
export function draftsDialog(drafts,id) {
  return form('drafts',drafts.map((d,i)=>`<fieldset><legend>${esc(tr('ai_capture_edit_draft_title'))} ${i+1}</legend>
    <label class="checkline"><input type="checkbox" name="use" value="${i}" checked>${tr('list_select')}</label>
    ${field(tr('web_title'),input('title'+i,d.title,'text','required'))}${field(tr('detail_markdown_notes'),textArea('desc'+i,d.description))}
    ${field(tr('now_first_step_label'),input('step'+i,d.firstStep))}
    ${field(tr('detail_subtasks'),textArea('subs'+i,(d.subtasks??[]).map(t=>t.title).join('\n')))}
    ${field(tr('detail_checklist_title'),textArea('checks'+i,(d.checklistItems??[]).join('\n')))}
    ${field(tr('detail_tags'),input('tags'+i,(d.tags??[]).join(', ')))}</fieldset>`).join('')+submit('ai_breakdown_apply_btn'),id);
}
export function onboardingDialog(step=0) {
  const steps=[
    ['onboarding_step1_title','onboarding_step1_body'],
    ['onboarding_step2_title','onboarding_step2_body'],
    ['onboarding_step3_title','onboarding_step3_body']
  ];
  const idx=Math.max(0,Math.min(steps.length-1,Number(step)||0));
  const [titleKey,bodyKey]=steps[idx];
  const dots=steps.map((_,i)=>`<i class="guide-dot${i===idx?' active':''}" aria-hidden="true"></i>`).join('');
  return `<div class="guide-dialog"><p class="eyebrow">${esc(tr(titleKey))}</p>`+
    `<article class="pref-card"><p>${esc(tr(bodyKey))}</p></article>`+
    `<div class="guide-dots">${dots}</div>`+
    (idx===steps.length-1?`<div class="wrap">${btn('loadStarter',tr('onboarding_load_example'),{cls:'tinted'})}</div>`:'')+
    `<div class="wrap">${idx>0?btn('guideStep',tr('onboarding_step_prev'),{id:String(idx-1)}):btn('finishGuide',tr('action_close'))}`+
    `${idx<steps.length-1?btn('guideStep',tr('onboarding_step_next'),{id:String(idx+1),cls:'primary'}):btn('finishGuide',tr('onboarding_start_btn'),{cls:'primary'})}</div></div>`;
}
export function eventDialog(ev, defaultDate, defaultHour = null) {
  const pad = n => String(n).padStart(2, '0');
  const toLocalDate = ms => dateKey(ms);
  const toLocalTime = ms => { const d = new Date(ms); return `${pad(d.getHours())}:${pad(d.getMinutes())}`; };
  let sDate = defaultDate, sTime = defaultHour != null ? `${pad(Number(defaultHour))}:00` : '09:00';
  let eDate = defaultDate, eTime = defaultHour != null ? `${pad((Number(defaultHour) + 1) % 24)}:00` : '10:00';
  if (defaultHour === 23) eTime = '23:59';
  if (ev) {
    sDate = toLocalDate(ev.startMillis);
    sTime = toLocalTime(ev.startMillis);
    if (ev.isAllDay) {
      const endD = new Date(Math.max(ev.startMillis, ev.endMillis));
      const adj = (ev.endMillis > ev.startMillis && endD.getHours() === 0 && endD.getMinutes() === 0)
        ? new Date(ev.endMillis - 1) : endD;
      eDate = dateKey(adj) < sDate ? sDate : dateKey(adj);
    } else {
      eDate = toLocalDate(Math.max(ev.startMillis, ev.endMillis));
      eTime = toLocalTime(Math.max(ev.startMillis, ev.endMillis));
    }
  }
  const repeatChoices = [
    ['', tr('recur_none')],
    ['FREQ=DAILY', tr('recur_daily')],
    ['FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR', tr('recur_weekdays')],
    ['FREQ=WEEKLY', tr('recur_weekly')],
    ['FREQ=MONTHLY', tr('recur_monthly')],
    ['FREQ=MONTHLY;BYMONTHDAY=-1', tr('recur_month_end')],
    ['FREQ=YEARLY', tr('cal_recur_yearly')]
  ];
  const alertChoices = [
    ['none', tr('cal_event_alert_none')],
    ['0', tr('cal_event_alert_at_time')],
    ['5', tr('cal_event_alert_minutes', 5)],
    ['15', tr('cal_event_alert_minutes', 15)],
    ['30', tr('cal_event_alert_minutes', 30)],
    ['60', tr('cal_event_alert_hour')],
    ['1440', tr('cal_event_alert_day')]
  ];
  const alertVal = ev ? (ev.reminderMinutesBefore == null ? 'none' : String(ev.reminderMinutesBefore)) : '15';
  if (ev?.recurrenceRule && !repeatChoices.some(([v]) => v === ev.recurrenceRule)) {
    repeatChoices.push([ev.recurrenceRule, ev.recurrenceRule]);
  }
  if (!alertChoices.some(([v]) => v === alertVal)) {
    alertChoices.push([alertVal, tr('cal_event_alert_minutes', ev.reminderMinutesBefore)]);
  }
  const curColor = ev?.colorKey ?? 'ACCENT';
  const colorSwatches = Object.entries(EVENT_COLORS).map(([k, css]) =>
    `<label class="event-color-opt"><input type="radio" name="colorKey" value="${k}" ${curColor === k ? 'checked' : ''}><span style="--ev-color:${css}"></span></label>`
  ).join('');
  const hasLoc = Boolean(ev?.location?.trim());
  const dirHref = hasLoc ? `https://maps.google.com/?q=${encodeURIComponent(ev.location.trim())}` : '#';
  const locDir = `<a class="action-pill tinted" data-event-directions href="${dirHref}" target="_blank" rel="noopener"${hasLoc ? '' : ' hidden'}>${esc(tr('cal_event_directions'))}</a>`;
  return form('event',
    input('locationLatitude', ev?.locationLatitude ?? '', 'hidden') +
    input('locationLongitude', ev?.locationLongitude ?? '', 'hidden') +
    field(tr('web_title'), input('title', ev?.title ?? '', 'text', `required autofocus placeholder="${esc(tr('cal_event_title_placeholder'))}"`)) +
    `<div class="event-loc-row">${field(tr('cal_event_location_label'), input('location', ev?.location ?? '', 'search', `placeholder="${esc(tr('cal_event_location_placeholder'))}" autocomplete="off"`))}${btn('placesearch', tr('place_search_btn'), {art: 'search', only: true})}${locDir}</div>` +
    `<div class="place-suggest" data-place-suggest="event" hidden></div>` +
    `<label class="checkline"><input type="checkbox" name="allDay" ${ev?.isAllDay ? 'checked' : ''}>${esc(tr('cal_event_all_day'))}</label>` +
    `<div class="pair">${field(tr('cal_event_starts'), input('startDate', sDate, 'date', 'required'))}${field(tr('cal_event_starts'), input('startTime', sTime, 'time'))}</div>` +
    `<div class="pair">${field(tr('cal_event_ends'), input('endDate', eDate, 'date', 'required'))}${field(tr('cal_event_ends'), input('endTime', eTime, 'time'))}</div>` +
    `<div class="pair">${field(tr('cal_event_repeat'), select('recurrenceRule', repeatChoices, ev?.recurrenceRule ?? ''))}${field(tr('cal_event_alert'), select('reminder', alertChoices, alertVal))}</div>` +
    `<div class="field"><span>${esc(tr('cal_event_color'))}</span><div class="event-colors">${colorSwatches}</div></div>` +
    field(tr('cal_event_url_label'), input('url', ev?.url ?? '', 'url', `placeholder="${esc(tr('cal_event_url_placeholder'))}"`)) +
    field(tr('cal_event_notes_label'), textArea('notes', ev?.notes ?? '', `placeholder="${esc(tr('cal_event_notes_placeholder'))}"`)) +
    `<div class="wrap">${submit('action_save')}</div>` +
    (ev ? `<details class="event-transfer"><summary>${esc(tr('cal_event_export_to_calendar'))}</summary>
        <button type="submit" value="eventics">${esc(tr('cal_event_export_ics'))}</button>
        <p class="muted">${esc(tr('cal_event_export_hint'))}</p></details>
        <div class="wrap">${btn('delevent', tr('cal_event_delete'), {id: ev.id, cls: 'danger'})}</div>` : ''),
    ev?.id ?? ''
  );
}

export function saveTemplateDialog(task) {
  return form('saveTemplate',
    field(tr('template_name_label'), input('name', task?.title ?? '', 'text', 'required autofocus maxlength="120"')) +
    `<div class="wrap">${submit('action_save')}${btn('close', tr('action_cancel'))}</div>`,
    task?.id ?? ''
  );
}

export function templatesDialog(db, defaultDate = dateKey(), defaultFolderId = '') {
  const active = (db.taskTemplates ?? []).filter(t => !t.isDeleted);
  if (!active.length) {
    return `<p class="muted">${esc(tr('template_empty'))}</p>`;
  }
  const folders = [['', tr('nav_inbox')], ...pathsFor(db.folders)];
  return `<div class="stack">${active.map(tpl => {
    let count = 1;
    try { count = JSON.parse(tpl.itemsJson || '[]').length || 1; } catch {}
    return `<article class="pref-card template-card">
      <div class="template-head"><strong>${esc(tpl.name)}</strong><small>${count}</small>${btn('deltemplate', tr('action_delete'), {id: tpl.id, art: 'close', only: true})}</div>
      ${tpl.description ? `<p class="muted">${esc(tpl.description)}</p>` : ''}
      ${form('applyTemplate',
        `<div class="pair">${field(tr('template_start_date'), input('startDate', defaultDate, 'date', 'required'))}${field(tr('web_folder'), select('folderId', folders, defaultFolderId ?? ''))}</div>` +
        `<div class="wrap">${submit('template_apply_btn')}</div>`,
        tpl.id)}
    </article>`;
  }).join('')}</div>`;
}
