import {esc,tr,btn,formLabel,input} from './ui.mjs';
import {configured,session} from './cloud-api.mjs';
export function signInButton() {
  if (!configured || session()) return '';
  return btn('settingsPage',tr('cloud_login'),{id:'account',cls:'sign-in'});
}

export function taskShareView(task) {
  const title='<p><strong>'+esc(task.title)+'</strong></p>';
  if (task.parentTaskId) return title+'<p>'+esc(tr('cloud_share_subtask'))+'</p>';
  if (!configured) return title+'<p>'+esc(tr('cloud_unconfigured'))+'</p>';
  if (!session()) return title+'<p>'+esc(tr('cloud_share_guest'))+'</p>'+signInButton();
  return title+'<p>'+esc(tr('cloud_share_hint'))+'</p><form class="pref-form" data-form="cloudInvite" data-id="'+esc(task.id)+'">'+
    formLabel(tr('cloud_recipient'),input('recipient','','email','required autocomplete="off"'))+
    '<button type="submit">'+esc(tr('cloud_invite'))+'</button><div data-invite-result hidden>'+
    formLabel(tr('cloud_invite_link'),input('link','','text','readonly'))+
    btn('copyInvite',tr('cloud_copy_link'))+'</div></form>';
}

export function accountView(email,status) {
  const field=(key,name,type='text',attrs='')=>formLabel(tr(key),input(name,'',type,'required '+attrs));
  const submit=key=>'<button type="submit">'+esc(tr(key))+'</button>';
  const form=(name,body)=>'<form class="pref-form" data-form="'+name+'">'+body+'</form>';
  if(!configured)return '<p>'+esc(tr('cloud_unconfigured'))+'</p>';
  const s=session();
  if(!s) return '<p>'+esc(tr('cloud_intro'))+'</p>'+form('cloudEmail',
    formLabel(tr('cloud_email'),input('email',email,'email','required autocomplete="email"'))+submit('cloud_send'))+
    (email?form('cloudCode',field('cloud_code','code','text','inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}"')+submit('cloud_login')):'');
  return '<p>'+esc(s.email)+'</p>'+btn('cloudSync',tr('cloud_sync'))+
    '<p role="status" data-cloud-status>'+esc(status?tr(status):'')+'</p>'+
    '<span data-cloud-resolution '+(['cloud_conflict','cloud_scope_error'].includes(status)?'':'hidden')+'>'+btn('cloudResolve',tr('cloud_resolve'))+'</span>'+
    btn('cloudCopyLocal',tr('cloud_copy_guest'))+
    form('cloudJoin',formLabel(tr('cloud_invite_link'),input('invite',sessionStorage.getItem('zero-pending-invite')??'','text','required'))+submit('cloud_join'))+
    btn('cloudLogout',tr('cloud_logout'));
}
