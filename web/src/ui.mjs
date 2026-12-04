import {catalog} from './strings.mjs';
export const esc = (s='')=>String(s ?? '').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
export let lang='en';
export function language(pref) {
  const locale=(pref && pref!=='system' ? pref : navigator.language).split('-')[0];
  lang=catalog[locale] ? locale : 'en';
  document.documentElement.lang=lang==='zh' ? 'zh-Hans' : lang;
}
export function tr(key,...args) {
  const value=catalog[lang][key];
  if(value==null) throw Error('Missing translation '+key);
  return value.replace(/%(\d+)\$[\d.]*[sdf]/g,(_,n)=>String(args[n-1] ?? ''));
}
const paths={
  up:'<path d="M12 20V4m-7 7 7-7 7 7"/>',
  down:'<path d="m6 9 6 6 6-6"/>',
  grip:'<path d="M5 10h14M5 14h14"/>',
  palette:'<path d="M12 3a9 9 0 1 0 0 18h1a2 2 0 0 0 1.2-3.6 1.6 1.6 0 0 1 1-2.8h1.4A4 4 0 0 0 21 10.5C21 6.6 17 3 12 3Z"/><path d="M7 10h.01M10 7h.01M14 7h.01M17 10h.01" stroke-width="2.5"/>',
  moon:'<path d="M20.5 14A8.5 8.5 0 0 1 10 3.5 8.5 8.5 0 1 0 20.5 14Z"/>',
  vaultmode:'<path fill="currentColor" stroke="none" d="M3 6h6l2 2h10v11H3z"/><path d="M1 10v11h16"/>',
  now:'<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3"/>',
  all:'<rect x="3" y="4" width="18" height="16" rx="3"/><path d="M3 9h18m-13 5h6"/>',
  inbox:'<path d="M6 4h12l4 10v5H2v-5Zm-4 10h6l2 3h4l2-3h6"/>',
  today:'<circle cx="12" cy="12" r="4"/><path d="M12 1v3m0 16v3M1 12h3m16 0h3M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2"/>',
  cal:'<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M7 3v4m10-4v4M3 11h18"/>',
  matrix:'<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
  trash:'<path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/>',
  project:'<path d="M4,12H9Q11,12 11,10V8Q11,6 13,6H20 M9,12Q11,12 11,14V16Q11,18 13,18H20" stroke-width="1.6"/><g fill="currentColor" stroke="none"><circle cx="4" cy="12" r="1.7"/><circle cx="20" cy="6" r="1.7"/><circle cx="20" cy="18" r="1.7"/></g>',
  folder:'<path d="M3 7V5a1 1 0 0 1 1-1h6l3 3h7a1 1 0 0 1 1 1v11H3Z"/>',
  tag:'<path d="M3 3h8l10 10-8 8L3 11Z"/><circle cx="7.5" cy="7.5" r="1"/>',
  plus:'<path d="M12 5v14M5 12h14"/>',check:'<path d="m4 12 5 5L20 6"/>',
  search:'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
  gear:'<path d="m9 3 1-1h4l1 3 3-.3 2 3-1.5 2.5.5 2.8 2 2-2 3.6-3-.2-2 2H10l-1.7-2.4-3 .1-2-3L5 13l-.4-3.2-1.5-2L5 4.5l3 .5Z"/><circle cx="12" cy="11.8" r="3.1"/>',
  people:'<circle cx="9" cy="8" r="3"/><path d="M3 19v-1c0-3 3-4.5 6-4.5s6 1.5 6 4.5v1H3Zm13-14a3 3 0 0 1 0 6m1 2.5c2.5.3 4 1.8 4 4.5v1h-3"/>',
  clock:'<circle cx="12" cy="12" r="8.5"/><path d="M12 7v5l3 2"/>',
  triage:'<path d="m3 8 9-5 9 5-9 5Zm0 4 9 5 9-5M3 16l9 5 9-5"/>',
  menu:'<path d="M3 6h18M3 12h18M3 18h18"/>',close:'<path d="m5 5 14 14M5 19 19 5"/>',
  more:'<circle cx="4" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="20" cy="12" r="1"/>',
  vault:'<path d="m12 3 9 5v9l-9 4-9-4V8Zm-9 5 9 5 9-5m-9 5v8"/>',
  play:'<path d="m8 4 12 8-12 8Z"/>',flag:'<path d="M5 21V3m0 1c5-4 9 4 14 0v9c-5 4-9-4-14 0"/>',
  arrow:'<path d="m9 5 7 7-7 7"/>',prev:'<path d="m15 5-7 7 7 7"/>',
  review:'<path d="M3 20h18M6 16v-4m6 4V6m6 10V9"/>',pin:'<path d="M19 10c0 5-7 11-7 11S5 15 5 10a7 7 0 1 1 14 0Z"/><circle cx="12" cy="10" r="2"/>',
  bolt:'<path d="m13 2-9 11h7l-1 9 10-13h-7Z"/>',sort:'<path d="M3 6h18M3 12h12M3 18h6"/>',
  infinity:'<path d="M12 12c-2.2-3.1-3.6-4.5-6-4.5a4.5 4.5 0 0 0 0 9c2.4 0 3.8-1.4 6-4.5s3.6-4.5 6-4.5a4.5 4.5 0 0 1 0 9c-2.4 0-3.8-1.4-6-4.5Z"/>',
  repeat:'<path d="m17 2 4 4-4 4"/><path d="M3 11v-1a4 4 0 0 1 4-4h14"/><path d="m7 22-4-4 4-4"/><path d="M21 13v1a4 4 0 0 1-4 4H3"/>',
  volume:'<rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 10a7 7 0 0 0 14 0m-7 7v4"/>'
};
export const icon = key=>`<svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths[key]??''}</svg>`;
export function btn(action,label,options={}) {
  const {id='',art='',cls='',only=false,type='button',attr=''}=options;
  return `<button type="${type}" class="${esc(cls)}${only?' iconbtn':''}" data-action="${esc(action)}" data-id="${esc(id)}" aria-label="${esc(label)}" ${attr}>${art?icon(art):''}${only?'':`<span>${esc(label)}</span>`}</button>`;
}
export const formLabel=(label,control)=>`<label class="field"><span>${esc(label)}</span>${control}</label>`;
export const input=(name,value='',type='text',attrs='')=>`<input type="${type}" name="${esc(name)}" value="${esc(value)}" ${attrs}>`;
export const select=(name,choices,selected,attrs='')=>`<select name="${esc(name)}" ${attrs}>${choices.map(([v,s])=>`<option value="${esc(v)}" ${String(v)===String(selected??'')?'selected':''}>${esc(s)}</option>`).join('')}</select>`;
export const textArea=(name,value='',attrs='')=>`<textarea name="${esc(name)}" ${attrs}>${esc(value)}</textarea>`;
export const fmtDate=(d,options)=>new Intl.DateTimeFormat(lang,options??{month:'short',day:'numeric'}).format(new Date(d));
export const clockTime=m=>m==null?'':String(Math.floor(m/60)).padStart(2,'0')+':'+String(m%60).padStart(2,'0');
export const minute=s=>s ? +s.slice(0,2)*60 + +s.slice(3,5) : null;
export const priority=i=>tr(['','priority_label_urgent','priority_label_high','priority_label_medium','priority_label_none'][i]??'priority_label_none');
export const named=(items)=>items.filter(v=>!v.isDeleted).sort((a,b)=>(a.sortOrder??0)-(b.sortOrder??0));
export function pathsFor(rows) {
  const map=new Map(rows.map(r=>[r.id,r]));
  return named(rows).map(r=>{
    const parts=[r.name];
    for(let p=map.get(r.parentId);p;p=map.get(p.parentId)) parts.unshift(p.name);
    return [r.id,parts.join(' / ')];
  });
}
export function checklist(text) {
  let fence=null;
  return (text??'').split('\n').flatMap((line,index)=>{
    const delim=line.trimStart().match(/^(\x60{3,}|~{3,})/);
    if(delim) {if(!fence) fence=delim[1]; else if(delim[1].startsWith(fence)) fence=null; return [];}
    const hit=!fence && line.match(/^(\s*[-*+]\s+\[)([ xX])(\]\s+)(.*)$/);
    return hit ? [{index,done:hit[2]!==' ',label:hit[4]}] : [];
  });
}
