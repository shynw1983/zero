import {tr,esc,btn,icon,fmtDate} from './ui.mjs';
import {dateKey,localDay} from './model.mjs';

// The same inline capture control is mounted in each workspace. Its draft lives
// in the shell so switching a theme or changing a date cannot lose typed text.
export function quickCapsule(u,{plans=false}={}) {
  const text=u.quickText??'',plan=u.quickPlan??'';
  const choice=(offset,key)=>{
    const date=localDay(offset),iso=dateKey(date);
    return btn('quickplan',tr(key)+' '+fmtDate(date),{id:iso,cls:plan===iso?'active':''});
  };
  return `<form data-form="quick" class="quick-capsule ${plans?'show-plans':''}" data-id="" data-filled="${Boolean(text.trim())}">
    <div class="quick-line">${btn('capturetools',tr('more_options'),{art:'plus',only:true,cls:'quick-tools'})}
    <input name="title" type="text" autocomplete="off" enterkeyhint="done" aria-label="${esc(tr('web_title'))}" value="${esc(text)}" placeholder="${esc(tr('quick_input_placeholder'))}">
    ${btn('voice',tr('cd_voice_capture'),{art:'volume',only:true,cls:'quick-voice'})}
    <button type="submit" class="quick-send iconbtn" aria-label="${esc(tr('cd_save_task'))}">${icon('up')}</button></div>
    <div class="quick-plans">${choice(0,'plan_do_today')}${choice(1,'plan_do_tomorrow')}
    <label class="quick-date">${icon('cal')}${esc(plan||tr('nav_calendar'))}<input name="quickDate" aria-label="${esc(tr('plan_date_label'))}" type="date" value="${esc(plan)}"></label></div></form>`;
}
