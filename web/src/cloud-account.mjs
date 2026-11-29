import {esc,tr,btn,formLabel,input} from './ui.mjs';
import {configured,session} from './cloud-api.mjs';
export function taskShareView(task) {
  const title='<p><strong>'+esc(task.title)+'</strong></p>';
  if (!configured) return title+'<p>'+esc(tr('cloud_unconfigured'))+'</p>';
  return title+'<p>'+esc(tr('cloud_share_hint'))+'</p><form class="pref-form" data-form="cloudInvite" data-id="'+esc(task.id)+'">'+
    formLabel(tr('cloud_recipient'),input('recipient','','text','required autocomplete="off"'))+
    '<button type="submit">'+esc(tr('cloud_find'))+'</button><p data-invite-result role="status" hidden></p></form>';
}

export function inboxButton(invitations) {
  return invitations.length ? btn('cloudInbox',tr('cloud_inbox_count',invitations.length)) : '';
}

export function inboxList(invitations) {
  return invitations.map(({title,sender,token})=>'<section class="pending-invite"><strong>'+esc(title)+'</strong><p>'+
    esc(tr('cloud_invited_by',sender))+'</p>'+btn('cloudAccept',tr('cloud_accept'),{id:token})+'</section>').join('');
}

export function accountView(status,invitations) {
  if(!configured)return '<p>'+esc(tr('cloud_unconfigured'))+'</p>';
  const s=session();
  return '<h3>'+esc(s.nickname)+'</h3><p>'+esc(s.email)+'</p><div data-account-inbox>'+inboxButton(invitations)+'</div>'+btn('cloudSync',tr('cloud_sync'))+
    '<p role="status" data-cloud-status>'+esc(status?tr(status):'')+'</p>'+
    '<span data-cloud-resolution '+(['cloud_conflict','cloud_scope_error'].includes(status)?'':'hidden')+'>'+btn('cloudResolve',tr('cloud_resolve'))+'</span>'+
    btn('cloudCopyLocal',tr('cloud_copy_guest'))+
    (sessionStorage.getItem('zero-pending-invite')?'<form data-form="cloudJoin">'+input('invite',sessionStorage.getItem('zero-pending-invite'),'hidden')+'<button type="submit">'+esc(tr('cloud_join'))+'</button></form>':'')+
    btn('cloudLogout',tr('cloud_logout'));
}
