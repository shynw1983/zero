import {tr,esc,btn,icon,fmtDate} from './ui.mjs';
import {dateKey,localDay} from './model.mjs';
export {parseQuickCaptureTokens} from './quick-parse.mjs';

export function defaultQuickPlan(u) {
  if(u.page==='calendar')return u.day;
  if(u.page==='today')return dateKey();
  if(u.page==='tomorrow')return dateKey(localDay(1));
  return '';
}

// Flex measures the actual localized captions, including the user's font settings.
export function fitQuickPlans(row) {
  if (!row?.clientWidth) return;
  for (const fit of ['regular', 'tight', 'icons']) {
    row.dataset.fit = fit;
    const buttons = [...row.children].filter(el => el.offsetWidth);
    if (!buttons.length || buttons[0].offsetTop === buttons.at(-1).offsetTop) return;
  }
  row.dataset.fit = 'wrap';
}

export function editQuickToken(text, token) {
  const activeFolder = /(?:^|\s)\/[^\s!！#]*$/;
  const append = (prefix, suffix) => [prefix.trimEnd(), suffix].filter(Boolean).join(' ');
  if (token === '/') return activeFolder.test(text) ? text : append(text, '/');
  // Keep the folder query at the caret and replace any previous priority.
  const clean = text.replace(/(^|\s)![1-4](?=\s|$)/g, '').trimEnd();
  const folder = clean.match(activeFolder);
  return folder ? append(append(clean.slice(0, folder.index), '!1'), folder[0].trimStart()) : append(clean, '!1') + ' ';
}

// The same inline capture control is mounted in each workspace. Its draft lives
// in the shell so switching a theme or changing a date cannot lose typed text.
export function quickCapsule(u,{plans=false}={}) {
  const text=u.quickText??'',plan=u.quickPlan??defaultQuickPlan(u);
  const today=dateKey(),tomorrow=dateKey(localDay(1));
  const custom=plan && plan!==today && plan!==tomorrow;
  const choice=(date,key)=>btn('quickplan',tr(key),{id:date,cls:plan===date?'active':'',attr:`aria-pressed="${plan===date}"`});
  const continuous=Boolean(u.continuous);
  const dateLabel=custom?fmtDate(new Date(plan+'T12:00:00')):tr('detail_pick_calendar');
  const tokenButton=(key,art,name)=>`<button type="button" data-action="quicktoken" data-id="${esc(tr(key))}" aria-label="${esc(tr(name))}">${icon(art)}<span>${esc(tr(key))}</span></button>`;
  return `<form data-form="quick" class="quick-capsule ${plans?'show-plans':''}${u.quickTray?' show-tray':''}" data-id="" data-filled="${Boolean(text.trim())}" data-ai="${Boolean(u.aiConfigured)}">
    <div class="quick-line">${btn('capturetools',tr('more_options'),{art:'plus',only:true,cls:'quick-tools',attr:`aria-expanded="${Boolean(u.quickTray)}"`})}
    <input name="title" type="text" autocomplete="off" enterkeyhint="done" aria-label="${esc(tr('web_title'))}" value="${esc(text)}" placeholder="${esc(tr('quick_input_placeholder'))}">
    ${btn('voice',tr('cd_voice_capture'),{art:'volume',only:true,cls:'quick-voice'})}
    <button type="submit" class="quick-send iconbtn" aria-label="${esc(tr('cd_save_task'))}">${icon('up')}</button></div>
    <div class="quick-plans">
    ${btn('captureai',tr('quick_ai_breakdown'),{id:'analyze',art:'bolt',cls:'active quick-collapsible quick-analysis'})}
    ${choice(today,'quick_today')}${choice(tomorrow,'quick_tomorrow')}
    <label class="quick-date quick-collapsible${custom?' active':''}" title="${esc(dateLabel)}">${icon('cal')}<span>${esc(dateLabel)}</span><input name="quickDate" aria-label="${esc(tr('plan_date_label'))}" type="date" value="${esc(plan)}"></label>
    ${tokenButton('quick_priority_token','flag','priority_label_urgent')}${tokenButton('quick_folder_token','folder','widget_config_pick_folder')}
    ${btn('continuous',tr('quick_continuous_short'),{id:'toggle',art:'infinity',cls:'quick-collapsible'+(continuous?' active':''),attr:`aria-pressed="${continuous}" title="${esc(tr('quick_continuous_short'))}"`})}</div>
    <div class="quick-tray">${btn('captureai',tr('ai_capture_camera_btn'),{id:'camera',art:'bolt'})}${btn('captureai',tr('ai_capture_gallery_btn'),{id:'gallery',art:'bolt'})}${btn('captureai',tr('ai_capture_title'),{id:'text',art:'bolt'})}${btn('capture',tr('web_capture'),{art:'plus'})}</div></form>`;
}
