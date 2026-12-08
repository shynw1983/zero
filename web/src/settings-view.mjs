import {clockTime,btn, esc, formLabel, icon, input, lang, tr} from './ui.mjs';
import {normalizeHapticIntensity} from './model.mjs';

const pages = {
  account:'cloud_title',
  appearance:'settings_appearance', interaction:'settings_interaction', places:'settings_places',
  ai:'settings_section_ai', data:'settings_data'
};
const accentKey={slate:'settings_accent_slate',mono:'settings_accent_monochrome',sage:'settings_accent_sage',clay:'settings_accent_clay'};
const providerKey={google:'atlas_map_google',mapbox:'atlas_map_mapbox',amap:'atlas_amap_title'};
function paletteValue(key) {
  if (!globalThis.getComputedStyle || !globalThis.document) return ''
  return getComputedStyle(document.documentElement).getPropertyValue('--'+key).trim()
}
export const settingsTitle=page=>tr(pages[page]??'settings_title');

function slot(title,body) {
  return `<section class="pref-card"><h3>${esc(tr(title))}</h3>${body}</section>`;
}
function row(action,id,title,hint,art='arrow') {
  return `<button type="button" class="pref-row" data-action="${action}" data-id="${esc(id)}">
    ${icon(art)}<span><strong>${esc(title)}</strong>${hint?`<small>${esc(hint)}</small>`:''}</span></button>`;
}
function options(values,key,p,kind='') {
  return `<div class="pref-options ${kind}">${values.map(([value,label,subtitle=''])=>{
    let extra='';
    if(key==='accent') {
      extra=`<span class="pref-swatch" style="--swatch:var(--${value})"></span>`;
    }
    return `<button type="button" class="pref-pick" data-action="preference" data-id="${esc(key+':'+value)}" aria-pressed="${String(p[key]===value)}">
      ${extra}<span><strong>${esc(label)}</strong>${subtitle?`<small>${esc(subtitle)}</small>`:''}</span></button>`;
  }).join('')}</div>`;
}

function home(p,cfg) {
  const cap=Number(p.capacity)||240, capText=cap%60===0?`${cap/60}h`:`${Math.floor(cap/60)}h${cap%60}m`;
  const summaries={
    account:tr('cloud_summary'),
    appearance:tr('lang_'+(p.language||'system'))+' · '+tr(accentKey[p.accent]??accentKey.slate),
    interaction:tr('settings_section_antimisclick')+' · '+capText,
    places:tr(providerKey[p.mapProvider]??providerKey.google),
    ai:cfg.ai?.model||tr('ai_provider_openai'),
    data:tr(cfg.dav?.url?'settings_section_webdav':'settings_section_backup')
  };
  const group = items => `<div class="pref-group">${items.join('')}</div>`;
  return group([row('settingsPage','account',settingsTitle('account'),summaries.account)])+
    group(['appearance','interaction','places'].map(page=>row('settingsPage',page,settingsTitle(page),summaries[page])))+
    group(['ai','data'].map(page=>row('settingsPage',page,settingsTitle(page),summaries[page])).concat(
      row('openGuide','',tr('onboarding_guide_title'),tr('onboarding_guide_summary'),'bolt'),
      row('forceUpdate','',tr('web_force_update'),'','repeat')
    ));
}

function appearance(p) {
  const accentChoices=Object.entries(accentKey).map(([value,key])=>{
    return [value,tr(key),paletteValue(value)];
  });
  const weekStarts=[['sunday',tr('cal_week_start_sunday')],['monday',tr('cal_week_start_monday')],['saturday',tr('cal_week_start_saturday')]];
  const weekPref={weekStart:'monday',...p};
  return slot('settings_section_language',options(['system','ja','zh','ko','en'].map(k=>[k,tr('lang_'+k)]),'language',p,'pref-scroll'))+
    slot('settings_section_theme',options([['dark',tr('settings_theme_dark'),'#09090B'],['light',tr('settings_theme_light'),'#F7F7F9'],
      ['system',tr('web_theme_system')]],'theme',p,'pref-grid'))+
    slot('settings_section_accent',options(accentChoices,'accent',p,'pref-grid'))+
    slot('execute_theme_picker_title', options([['monolith',tr('execute_theme_monolith_title')],['runway',tr('execute_theme_runway_title')],
      ['atlas',tr('atlas_brand')]],'execution',p,'pref-scroll'))+
    slot('settings_week_start_title',options(weekStarts,'weekStart',weekPref,'pref-grid-3')+`<p class="pref-hint">${esc(tr('settings_week_start_desc'))}</p>`);
}

function interaction(p) {
  p={antiMisclick:'both',swipeLeft:'complete',swipeRight:'complete',...p,haptics:normalizeHapticIntensity(p?.haptics)};
  const directions=[['complete',tr('task_swipe_complete')],['delete',tr('action_delete')],['none',tr('task_swipe_none')]];
  const text=(key)=>`<p class="pref-hint">${esc(tr(key))}</p>`;
  const shortcuts=[
    ['Ctrl / ⌘ + N',tr('shortcut_quick_input')],['Ctrl / ⌘ + F',tr('shortcut_search')],['Ctrl / ⌘ + Z',tr('shortcut_undo')],['Ctrl / ⌘ + ,',tr('shortcut_settings')],
    ['Ctrl / ⌘ + 1…5',['nav_inbox','nav_today','nav_calendar','nav_matrix','nav_all_tasks'].map(k=>tr(k)).join(' / ')],
    ['Esc',tr('shortcut_escape')]
  ];
  return slot('settings_section_antimisclick',options(['hold','swipe','both'].map(mode=>[mode,tr('antimisclick_'+mode+'_title'),tr('antimisclick_'+mode+'_desc')]),'antiMisclick',p,'pref-scroll')+text('settings_swipe_indent_hint'))+
    slot('settings_section_capacity',text('settings_capacity_desc')+
      options([120,180,240,360,480].map(n=>[n,new Intl.NumberFormat(lang,{style:'unit',unit:'hour',unitDisplay:'narrow'}).format(n/60)]),'capacity',p,'pref-scroll')+
      `<form data-form="capacity" class="pref-custom">${formLabel(tr('web_budget'),input('capacity',p.capacity,'number','required min="60" max="720"'))}
      <button type="submit">${esc(tr('action_save'))}</button></form>`)+
    (p.antiMisclick==='hold'?'':slot('settings_swipe_left',options(directions,'swipeLeft',p))+slot('settings_swipe_right',options(directions,'swipeRight',p)))+
    slot('settings_section_haptics',text('settings_haptics_desc')+options([
      ['off',tr('settings_haptics_off')],
      ['light',tr('settings_haptics_light')],
      ['medium',tr('settings_haptics_medium')],
      ['strong',tr('settings_haptics_strong')]
    ],'haptics',p,'pref-grid'))+
    slot('settings_section_shortcuts',`<dl class="pref-shortcuts">${shortcuts.map(([key,label])=>`<div><dt><kbd>${esc(key)}</kbd></dt><dd>${esc(label)}</dd></div>`).join('')}</dl>`);
}

function placesPage(p) {
  const clock=formLabel(tr('settings_notif_all_day_title'),input('clock',clockTime(p.allDayReminderMinutes??540),'time','required'));
  return slot('atlas_map_settings',row('mapsettings','',tr(providerKey[p.mapProvider]??providerKey.google),tr('map_settings_scope'),'pin'))+
    slot('settings_section_notifications',`<p class="pref-hint">${esc(tr('web_foreground'))}</p>${btn('alerts',tr(p.alerts?'web_alert_granted':'web_enable_alerts'),{art:'today'})}<form class="pref-form" data-form="allDayReminder">${clock}<button type="submit">${esc(tr('action_save'))}</button></form>`);
}

function aiPage(cfg) {
  return slot('settings_section_ai',`<form data-form="aiconfig" class="pref-form">
    ${formLabel(tr('web_endpoint'),input('baseUrl',cfg.ai?.baseUrl??'https://api.openai.com/v1','url','required autocomplete="url"'))}
    ${formLabel(tr('web_model'),input('model',cfg.ai?.model??'gpt-4o-mini','text','required'))}
    ${formLabel(tr('settings_ai_openai_key_placeholder'),input('apiKey',cfg.ai?.apiKey??'','password','required autocomplete="off"'))}
    <p class="pref-hint">${esc(tr('web_session_only'))}</p><div class="pref-ops">
    <button type="submit" name="op" value="test">${esc(tr('settings_ai_test_btn'))}</button>
    <button type="submit" name="op" value="save" class="primary">${esc(tr('action_save'))}</button></div></form>`);
}

function dataPage(p,cfg) {
  const backup = row('export','',tr('settings_export_json_title'),tr('settings_export_json_desc'),'all')+
    `<label class="pref-row pref-import">${icon('inbox')}<span><strong>${esc(tr('settings_import_json_title'))}</strong>
    <small>${esc(tr('restore_replace_warning'))}</small></span><input type="file" name="import" accept=".json,application/json"></label>`+
    row('exportmd','',tr('settings_export_md_title'),tr('settings_export_md_desc'),'all')+
    row('exportics','',tr('settings_export_ics_title'),tr('settings_export_ics_desc'),'cal')+
    row('recover','',tr('restore_previous_title'),tr('restore_previous_desc'),'clock')+
    `<p class="pref-hint">${esc(tr('web_sync_scope'))}</p>`;
  const lastPush = p.lastWebDavPushAt
    ? `<p class="pref-hint">${esc(tr('webdav_last_backup', new Date(p.lastWebDavPushAt).toLocaleString()))}</p>`
    : '';
  const dav=`<form data-form="dav" class="pref-form">
    ${formLabel(tr('web_endpoint'),input('url',cfg.dav?.url,'url','required autocomplete="url" placeholder="https://…"'))}
    ${formLabel(tr('settings_webdav_user_hint'),input('username',cfg.dav?.username,'text','required autocomplete="username"'))}
    ${formLabel(tr('settings_webdav_pass_hint'),input('password',cfg.dav?.password,'password','autocomplete="off"'))}
    ${lastPush}
    <p class="pref-hint">${esc(tr('web_session_only'))}</p><div class="pref-ops">${['test','push','pull'].map(key=>
      `<button type="submit" name="op" value="${key}">${esc(tr('settings_webdav_'+key))}</button>`).join('')}</div></form>`;
  return slot('settings_section_backup',backup)+slot('settings_section_webdav',dav)+
    slot('web_install',`<p class="pref-hint">${esc(tr('web_install_hint'))}</p>`);
}

export function settingsView(state,cfg={},page='') {
  const p=state.prefs??{}, views={appearance:()=>appearance(p),interaction:()=>interaction(p),
    places:()=>placesPage(p),ai:()=>aiPage(cfg),data:()=>dataPage(p,cfg)};
  return `<div class="pref-body" data-settings-page="${esc(Object.hasOwn(views,page)?page:'home')}">${(views[page]??(()=>home(p,cfg)))()}</div>`;
}
