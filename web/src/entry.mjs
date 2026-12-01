import {configured,session,isOfflineMode,setOfflineMode,sendCode,verifyCode,loadNickname,logout} from './cloud-api.mjs';
import {esc,formLabel,input,language,tr} from './ui.mjs';

language('system');
const root=document.getElementById('root');
let register=false, sent=false, email='', nickname='', busy=false, notice='', noticeKind='info';
const field=(key,name,value,type,attrs)=>formLabel(tr(key),input(name,value,type,attrs));
const button=(action,key)=>'<button type="button" data-entry="'+action+'">'+esc(tr(key))+'</button>';

function render() {
  const user=session(), profile=Boolean(user);
  const edit=!profile && !sent;
  const title=profile?'cloud_choose_name':sent?'cloud_verify_title':register?'cloud_new':'cloud_welcome';
  const hint=profile||register&&!sent?tr('cloud_name_hint'):sent?tr('cloud_code_destination',email):tr('cloud_entry_hint');
  const tabs=edit?'<div class="entry-tabs">'+[false,true].map(create=>
    '<button type="button" data-entry="'+(create?'register':'login')+'" aria-pressed="'+(create===register)+'">'+esc(tr(create?'cloud_register':'cloud_login'))+'</button>').join('')+'</div>':'';
  root.innerHTML='<main class="entry"><section class="entry-card" aria-labelledby="entry-title">'+
    '<header class="entry-brand"><img src="/art/favicon.svg" width="44" height="44" alt=""><b>'+esc(tr('app_name'))+'</b></header>'+
    '<h1 id="entry-title">'+esc(tr(title))+'</h1><p class="entry-hint">'+esc(hint)+'</p>'+
    (profile?'<p class="entry-user">'+esc(user.email)+'</p>':'')+tabs+'<form data-entry-form>'+
    (edit?field('cloud_email','email',email,'email','required autocomplete="email" autocapitalize="none"'):'')+
    (profile||edit&&register?field('cloud_nickname','nickname',nickname,'text','required autocomplete="nickname"'):'')+
    (sent&&!profile?field('cloud_code','code','','text','required inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6"'):'')+
    '<p class="entry-notice" role="status" data-kind="'+esc(noticeKind)+'">'+esc(notice?tr(notice):'')+'</p><button class="entry-submit" type="submit">'+
    esc(tr(edit?'cloud_send':'cloud_continue'))+'</button></form>'+
    (sent&&!profile?'<div class="entry-actions">'+button('edit','cloud_change_email')+button('resend','cloud_resend')+'</div>':'')+
    (edit?'<div class="entry-actions">'+button('offline','cloud_continue_offline')+'</div>':'')+
    (profile?'<div class="entry-actions">'+button('logout','cloud_logout')+'</div>':'')+'</section></main>';
  if(!configured)feedback('cloud_unconfigured','error');
}
function feedback(key,kind='info') {
  notice=key;
  noticeKind=kind;
  const node=root.querySelector('[role=status]');
  if(node){
    node.dataset.kind=kind;
    node.textContent=key?tr(key):'';
  }
}
function saveFields() {
  const form=root.querySelector('form');
  if(form?.elements.email)email=form.elements.email.value.trim();
  if(form?.elements.nickname)nickname=form.elements.nickname.value.trim();
}
async function act(operation) {
  if(busy)return;
  busy=true;
  const inputs=[...root.querySelectorAll('input,button')];
  inputs.forEach(e=>e.disabled=true);
  try {await operation();}
  catch(err) {feedback(err.message?.startsWith('cloud_')&&err.message!=='cloud_service_error'?err.message:'cloud_entry_error','error');}
  finally {busy=false;inputs.forEach(e=>e.disabled=false);}
}
function click(e) {
  const action=e.target.closest('[data-entry]')?.dataset.entry;
  if(!action||busy)return;
  saveFields();
  notice='';noticeKind='info';
  if(action==='login'||action==='register'){register=action==='register';render();}
  if(action==='edit'){sent=false;render();}
  if(action==='resend')act(async()=>{await sendCode(email,register);feedback('cloud_sent','info');});
  if(action==='offline')act(async()=>{setOfflineMode(true);await openWorkspace();});
  if(action==='logout')act(async()=>{try{await logout();}finally{register=false;sent=false;nickname='';render();}});
}
async function openWorkspace() {
  root.removeEventListener('click',click);
  root.removeEventListener('submit',submit);
  await import('./app.mjs');
}
function submit(e) {
  if(!e.target.matches('[data-entry-form]'))return;
  e.preventDefault();saveFields();
  const code=e.target.elements.code?.value;
  feedback('');
  if((session()||register&&!sent)&&(!nickname||[...nickname].length>32||/[@\x00-\x1f\x7f]/.test(nickname))){feedback('cloud_nickname_invalid','error');return;}
  act(async()=>{
    if(session()){await loadNickname(nickname);await openWorkspace();return;}
    if(!sent){await sendCode(email,register);sent=true;render();root.querySelector('[name=code]')?.focus();return;}
    const user=await verifyCode(email,code);
    if(!user.nickname){
      render();
      if(!register)return;
      await loadNickname(nickname);
    }
    await openWorkspace();
  });
}
if(session()?.nickname || isOfflineMode())await openWorkspace();
else {
  root.addEventListener('click',click);
  root.addEventListener('submit',submit);
  if('serviceWorker' in navigator)navigator.serviceWorker.register('/sw.js').catch(()=>{});
  if(session()) {
    try {await loadNickname();} catch {notice='cloud_entry_error';noticeKind='error';}
  }
  if(session()?.nickname)await openWorkspace();else render();
}
