import {tr,esc,btn,formLabel as field,input,select,textArea,pathsFor,lang,priority,clockTime,fmtDate} from './ui.mjs';
import {dateKey,treeRows,overdue} from './model.mjs';
export const submit=k=>`<button type="submit" class="primary">${esc(tr(k))}</button>`;
export const form=(key,body,id='')=>`<form data-form="${key}" data-id="${esc(id)}">${body}</form>`;
const panel=(title,body)=>`<details><summary>${esc(tr(title))}</summary>${body}</details>`;
export function captureDialog(db,u,parentId='',initial='') {
  return form('capture',field(tr('web_title'),input('title',initial,'text',`required autofocus placeholder="${esc(tr('web_capture_hint'))}"`))+
    field(tr('web_folder'),select('folderId',[['',tr('nav_inbox')],...pathsFor(db.folders)],parentId ? db.tasks.find(t=>t.id===parentId)?.folderId : u.page==='folder'?u.scope:''))+
    `<div class="pair">${field(tr('plan_date_label'),input('plannedDate',u.page==='calendar'?u.day:u.page==='today'?dateKey():'','date'))}${field(tr('deadline'),input('due','','date'))}</div>`+
    `<div class="wrap">${submit('web_add')}${btn('voice',tr('cd_voice_capture'),{art:'volume',only:true})}${btn('ai',tr('ai_capture_title'),{art:'bolt'})}</div>`,parentId);
}
export function settingsDialog({prefs:p},cfg) {
  const choices=keys=>keys.map(([v,k])=>[v,tr(k)]);
  const appearance=form('appearance',field(tr('settings_section_language'),select('language',choices(['system','en','zh','ja','ko'].map(k=>[k,'lang_'+k])),p.language))+
    field(tr('settings_section_theme'),select('theme',choices([['system','web_theme_system'],['dark','settings_theme_dark'],['light','settings_theme_light']]),p.theme))+
    field(tr('settings_section_accent'),select('accent',choices([['slate','settings_accent_slate'],['mono','settings_accent_monochrome'],['sage','settings_accent_sage'],['clay','settings_accent_clay']]),p.accent))+
    field(tr('execute_theme_picker_title'),select('execution',choices([['monolith','execute_theme_monolith_title'],['runway','execute_theme_runway_title'],['atlas','atlas_brand']]),p.execution))+
    field(tr('web_budget'),input('capacity',p.capacity,'number','required min="60" max="720"'))+submit('action_save'));
  const backup=`<p class="hint">${tr('web_sync_scope')}</p><div class="wrap">${btn('export',tr('settings_export_json_title'))}${btn('exportmd',tr('settings_export_md_title'))}</div>
  ${field(tr('settings_import_json_title'),'<input type="file" name="import" accept=".json,application/json">')}${btn('recover',tr('restore_previous_title'))}`;
  const dav=form('dav',field(tr('web_endpoint'),input('url',cfg.dav?.url,'url','required placeholder="https://…"'))+
    field(tr('settings_webdav_user_hint'),input('username',cfg.dav?.username))+
    field(tr('settings_webdav_pass_hint'),input('password',cfg.dav?.password,'password','autocomplete="off"'))+
    `<p class="hint">${tr('web_session_only')}</p><div class="wrap">${['test','push','pull'].map(key=>`<button type="submit" name="op" value="${key}">${tr('settings_webdav_'+key)}</button>`).join('')}</div>`);
  const ai=form('aiconfig',field(tr('web_endpoint'),input('baseUrl',cfg.ai?.baseUrl??'https://api.openai.com/v1','url','required'))+
    field(tr('web_model'),input('model',cfg.ai?.model??'','text','required'))+field(tr('settings_ai_openai_key_placeholder'),input('apiKey',cfg.ai?.apiKey??'','password','required autocomplete="off"'))+
    `<p class="hint">${tr('web_session_only')}</p><div class="wrap">${submit('action_save')}<button type="submit" name="op" value="test">${tr('settings_ai_test_btn')}</button></div>`);
  return appearance+panel('settings_section_backup',backup)+panel('settings_section_webdav',dav)+panel('ai_capture_title',ai)+
    panel('web_places',`${btn('mapsettings',tr('atlas_map_settings'),{art:'pin'})}<p class="hint">${tr('web_foreground')}</p>${btn('alerts',tr(p.alerts?'web_alert_granted':'web_enable_alerts'))}`)+panel('web_install',`<p>${tr('web_install_hint')}</p>`);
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
    `<div class="pair">${field(tr('web_latitude'),input('latitude',p.latitude,'number','required min="-90" max="90" step="any"'))}${field(tr('web_longitude'),input('longitude',p.longitude,'number','required min="-180" max="180" step="any"'))}</div>`+
    field(tr('place_radius_label'),input('radius',p.radiusMeters??150,'number','required min="50" max="3000"'))+
    btn('locate',tr('place_use_current_btn'),{art:'pin'})+`<div class="wrap">${submit('action_save')}${p.id?btn('delplace',tr('action_delete'),{id:p.id}):''}</div>`,p.id);
}
export function filterDialog(u,stored) {
  const f=u.filters??{};
  return form('filters',field(tr('cd_task_sort'),select('sort',[['manual','sort_manual'],['due','sort_due_date'],['priority','sort_priority'],['created','sort_created'],['month','sort_project_month']].map(([v,k])=>[v,tr(k)]),u.sort))+
    field(tr('web_filters'),select('status',[['',tr('vault_filter_any_status')],['open',tr('vault_filter_open')],['done',tr('action_completed')]],f.status))+
    field(tr('deadline'),select('date',[['',tr('vault_filter_any_date')],['late',tr('vault_filter_overdue')],['none',tr('vault_filter_no_date')]],f.date))+
    field(tr('detail_priority'),select('priority',[['',tr('web_all')],...[1,2,3,4].map(i=>[i,priority(i)])],f.priority))+
    `<div class="wrap">${submit('action_apply')}<button type="submit" value="save" name="op">${tr('vault_filter_save')}</button>${stored?btn('loadfilter',tr('vault_filter_load')):''}</div>`);
}
export function triageDialog(db,ids) {
  const t=db.tasks.find(t=>t.id===ids[0]);
  if(!t) return `<h3>${tr('triage_session_done_title')}</h3><p>${tr('triage_session_done_desc')}</p>${btn('close',tr('action_done'))}`;
  return `<small>${esc(overdue(t)?tr('triage_reason_overdue',fmtDate(t.dueDate)):tr('triage_reason_unfiled'))} · ${esc(tr('web_task_count',ids.length))}</small><h2>${esc(t.title)}</h2>
    <div class="wrap">${[['today','triage_action_today'],['tomorrow','triage_action_tomorrow'],['skip','triage_action_skip'],['trash','triage_action_let_go']].map(([id,k])=>btn('triageaction',tr(k),{id,cls:id==='today'?'primary':''})).join('')}</div>${db.folders.some(f=>!f.isDeleted)?form('triagefolder',field(tr('triage_file_to_folder'),select('folder',pathsFor(db.folders)))+submit('action_apply')):''}`;
}
export function focusDialog(state,id) {
  const timer=state.timer,task=state.backup.tasks.find(t=>t.id===(timer?.taskId??id));
  return `<h3>${esc(task?.title??tr('focus_free_session'))}</h3><div class="timerread" data-timer>00:00</div>
  ${timer?`<div class="wrap">${btn('pausefocus',tr(timer.start?'focus_btn_pause':'focus_btn_resume'))}${btn('finishfocus',tr('web_finish'),{cls:'primary'})}</div>`:form('startfocus',field(tr('web_focus'),select('mode',[['TWO_MIN_STARTER',tr('focus_tab_two_min')],['POMODORO',tr('focus_tab_pomodoro')],['STOPWATCH',tr('focus_tab_stopwatch')]],'TWO_MIN_STARTER'))+submit('cd_enter_focus'),id)}`;
}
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
