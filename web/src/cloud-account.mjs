import {esc,tr,btn,formLabel,input} from './ui.mjs';
import {configured,session} from './cloud-api.mjs';
function inviteForm(task) {
  return '<div data-invite-compose hidden><p>'+esc(tr('cloud_share_hint'))+'</p><form class="pref-form" data-form="cloudInvite" data-id="'+esc(task.id)+'">'+
    formLabel(tr('cloud_recipient'),input('recipient','','text','required autocomplete="off"'))+
    formLabel(tr('cloud_role_label'),'<select name="role"><option value="editor" selected>'+esc(tr('cloud_editor'))+'</option><option value="viewer">'+esc(tr('cloud_viewer'))+'</option></select>')+
    '<button type="submit">'+esc(tr('cloud_find'))+'</button><p data-invite-result role="status" hidden></p></form></div>';
}

export function inboxButton(invitations) {
  return invitations.length ? btn('cloudInbox',tr('cloud_inbox_count',invitations.length)) : '';
}

export function inboxList(invitations) {
  return invitations.map(({title,sender,token})=>'<section class="pending-invite"><strong>'+esc(title)+'</strong><p>'+
    esc(tr('cloud_invited_by',sender))+'</p>'+btn('cloudAccept',tr('cloud_accept'),{id:token})+'</section>').join('');
}

function formatSyncClock(ts) {
  if(!ts) return '';
  const d=new Date(ts);
  return `${String(d.getHours()).padStart(2,'0')}:${String(d.getMinutes()).padStart(2,'0')}`;
}

export function accountView(status,invitations,syncedAt=null,realtimeLive=false,extras={}) {
  if(!configured)return '<p>'+esc(tr('cloud_unconfigured'))+'</p>';
  const s=session();
  if(!s) {
    return '<section class="pref-card"><h3>'+esc(tr('cloud_offline_mode_title'))+'</h3>'+
      '<p class="pref-hint">'+esc(tr('cloud_offline_mode_hint'))+'</p></section>'+
      '<section class="pref-card"><div class="pref-ops">'+btn('cloudSignIn',tr('cloud_login'),{cls:'tinted'})+'</div></section>';
  }
  const isError=status && status!=='cloud_synced' && status!=='cloud_nickname_updated';
  const statusText=status==='cloud_synced'&&syncedAt ? tr(realtimeLive?'cloud_synced_realtime':'cloud_synced_at',formatSyncClock(syncedAt)) : (status?tr(status):'');
  const pushCard = !extras.vapidPublicKey
    ? '<section class="pref-card"><h3>'+esc(tr('push_notif_title'))+'</h3><p class="pref-hint">'+esc(tr('push_notif_unconfigured'))+'</p></section>'
    : '<section class="pref-card"><h3>'+esc(tr('push_notif_title'))+'</h3><p class="pref-hint">'+esc(tr(extras.pushSupported?'push_notif_desc':'push_notif_unsupported'))+'</p>'+
      (extras.pushSupported?'<div class="pref-ops">'+(extras.pushEnabled?btn('disablepush',tr('push_notif_disable'),{cls:'danger'}):btn('enablepush',tr('push_notif_enable'),{cls:'tinted'}))+'</div>':'')+'</section>';
  const feedCard = '<section class="pref-card"><h3>'+esc(tr('ics_feed_title'))+'</h3><p class="pref-hint">'+esc(tr('ics_feed_desc'))+'</p>'+
    (extras.icsFeedUrl?'<p class="pref-hint"><code>'+esc(extras.icsFeedUrl)+'</code></p>':'')+
    '<div class="pref-ops">'+btn('copyicsfeed',tr('ics_feed_copy'),{cls:'tinted'})+btn('rotateicsfeed',tr('ics_feed_rotate'),{cls:'danger'})+'</div></section>';
  return '<section class="pref-card"><h3>'+esc(s.nickname)+'</h3><p class="pref-hint">'+esc(s.email)+'</p>'+
    '<div data-account-inbox>'+inboxButton(invitations)+'</div>'+
    '<p role="status" class="pref-hint" data-cloud-status'+(isError?' data-error="true"':'')+'>'+esc(statusText)+'</p></section>'+
    pushCard+feedCard+
    '<section class="pref-card"><div class="pref-ops">'+
    btn('cloudSync',tr('cloud_sync'),{cls:'tinted'})+
    '<span data-cloud-update '+(status==='cloud_web_format_error'?'':'hidden')+'>'+btn('forceUpdate',tr('web_force_update'))+'</span>'+
    '<span data-cloud-resolution '+(['cloud_conflict','cloud_scope_error'].includes(status)?'':'hidden')+'>'+btn('cloudResolve',tr('cloud_resolve'),{cls:'danger'})+'</span>'+
    btn('cloudEditNickname',tr('cloud_edit_nickname'))+
    btn('cloudCopyLocal',tr('cloud_copy_guest'))+
    (sessionStorage.getItem('zero-pending-invite')?'<form data-form="cloudJoin">'+input('invite',sessionStorage.getItem('zero-pending-invite'),'hidden')+'<button type="submit">'+esc(tr('cloud_join'))+'</button></form>':'')+
    btn('cloudLogout',tr('cloud_logout'),{cls:'danger'})+
    btn('cloudDeleteAccount',tr('cloud_delete_account'),{cls:'danger'})+'</div></section>';
}

export function sharingView(task,access) {
  const person=(name,role,button='')=>'<div class="access-person"><div><strong>'+esc(name)+'</strong>'+
    (role?'<small>'+esc(role)+'</small>':'')+'</div>'+button+'</div>';
  const rows=pending=>access.entries.filter(entry=>entry.pending===pending).map(entry=>{
    const direct=entry.source===task.id;
    const roleName=tr(entry.role==='viewer'?'cloud_viewer':'cloud_editor');
    const role=direct?(pending?roleName:roleName):tr('cloud_inherited',entry.sourceTitle);
    const nextRole=entry.role==='viewer'?'editor':'viewer';
    const action=direct?(pending?btn('changeAccess',tr('cloud_retract'),{id:entry.handle}):
      '<div class="wrap">'+btn('changerole',tr(nextRole==='viewer'?'cloud_viewer':'cloud_editor'),{id:entry.handle+':'+nextRole})+btn('changeAccess',tr('cloud_remove'),{id:entry.handle})+'</div>'):
      btn('sourceAccess',tr('cloud_at_source'),{id:entry.source});
    return person(entry.name,role,action);
  }).join('');
  const pending=rows(true);
  const memberAccess='<p>'+esc(tr('cloud_my_access'))+'</p>'+btn('leaveSharing',tr('cloud_leave_sharing'),{id:task.id,cls:'danger'});
  return '<section class="access-panel"><h3>'+esc(task.title)+'</h3><h4>'+esc(tr('cloud_members'))+'</h4>'+
    person(access.owner,tr('cloud_owner'))+(access.canManage?rows(false):memberAccess)+
    (pending?'<h4>'+esc(tr('cloud_pending'))+'</h4>'+pending:'')+
    '<div class="wrap">'+(access.canManage?btn('addSharePerson',tr('cloud_add_person'),{id:task.id}):'')+
    btn('refreshAccess',tr('cloud_refresh_access'),{id:task.id})+'</div>'+(access.canManage?inviteForm(task):'')+'</section>';
}
