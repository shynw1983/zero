import {unsubscribeWebPush} from './push.mjs';
import {cloudConfig} from './cloud-config.mjs';
export const configured=Boolean(cloudConfig.url && cloudConfig.key);
const storageKey='zero-pilot-session';
const offlineKey='zero-offline-mode';
export function isOfflineMode() {
  try {return localStorage.getItem(offlineKey)==='1';} catch {return false;}
}
export function setOfflineMode(on) {
  try {
    if(on)localStorage.setItem(offlineKey,'1');
    else localStorage.removeItem(offlineKey);
  } catch {}
}
function saveSession(next) {
  const raw=JSON.stringify(next);
  try {localStorage.setItem(storageKey,raw);} catch {}
  try {sessionStorage.removeItem(storageKey);} catch {}
  return next;
}
export function session() {
  try {
    const raw=localStorage.getItem(storageKey)??sessionStorage.getItem(storageKey);
    return JSON.parse(raw??'null');
  } catch {return null;}
}
export function clearSession(){
  try {localStorage.removeItem(storageKey);} catch {}
  try {sessionStorage.removeItem(storageKey);} catch {}
}
function remember(data,nickname) {
  if(!data.user?.id || !data.refresh_token || !data.access_token)throw Error('cloud_auth_error');
  setOfflineMode(false);
  const next={id:data.user.id,email:data.user.email,token:data.access_token,refresh:data.refresh_token,
    nickname:nickname??(session()?.id===data.user.id?session().nickname:null),expires:Date.now()+data.expires_in*1000};
  return saveSession(next);
}
async function post(path,body,token,keepalive=false) {
  if(!configured)throw Error('cloud_unconfigured');
  const response=await fetch(cloudConfig.url+path,{method:'POST',cache:'no-store',keepalive,
    headers:{apikey:cloudConfig.key,'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},
    body:JSON.stringify(body),signal:AbortSignal.timeout(60000)}).catch(()=>{throw Error('cloud_service_error');});
  if(response.ok)return response.status===204?null:response.text().then(t=>t?JSON.parse(t):null);
  const error=await response.json().catch(()=>({}));
  const codes={zero_conflict:'cloud_conflict',zero_scope:'cloud_scope_error',zero_access:'cloud_access',
    zero_profile_required:'cloud_auth_error',
    zero_nickname_invalid:'cloud_nickname_invalid',zero_nickname_taken:'cloud_nickname_taken',
    zero_invitation:'cloud_invite_invalid',zero_recipient:'cloud_recipient_error',
    zero_rate_limit:'cloud_rate_limit'};
  throw Error(codes[error.message]??(error.code==='PGRST202'?'cloud_upgrade_required':response.status===429?'cloud_rate_limit':path.startsWith('/auth/')?'cloud_auth_error':'cloud_service_error'));
}
export const sendCode=(email,register=false)=>post('/auth/v1/otp',{email,create_user:register});
export async function verifyCode(email,token) {
  const result=await post('/auth/v1/verify',{email,token,type:'email'});
  const profile=await post('/rest/v1/rpc/zero_profile',{},result.access_token);
  if (session()?.id !== result.user.id) await unsubscribeWebPush().catch(()=>{});
  return remember(result,profile.nickname);
}
let refresh;
async function validSession() {
  const s=session();
  if(!s)throw Error('cloud_auth_error');
  if(s.expires>Date.now()+60000)return s;
  refresh??=post('/auth/v1/token?grant_type=refresh_token',{refresh_token:s.refresh}).then(data=>{
    if(session()?.id!==s.id)throw Error('cloud_auth_error');
    return remember(data);
  }).finally(()=>{refresh=null;});
  return refresh;
}
export async function rpc(name,body) {
  const s=await validSession();
  return post('/rest/v1/rpc/zero_'+name,body,s.token);
}
export async function accessToken() {
  return (await validSession()).token;
}
export async function logout() {
  const s=session();
  await unsubscribeWebPush(s ? (name,args)=>post('/rest/v1/rpc/zero_'+name,args,s.token) : null).catch(()=>{});
  setOfflineMode(false);
  clearSession();
  if(s)post('/auth/v1/logout?scope=local',{},s.token,true).catch(()=>{});
}

export async function loadNickname(chosen) {
  const id=session()?.id;
  const nickname=chosen===undefined ? (await rpc('profile',{})).nickname : await rpc('register_profile',{nickname:chosen.trim()});
  const current=session();
  if(!current || current.id!==id)throw Error('cloud_auth_error');
  saveSession({...current,nickname});
  return nickname;
}
export async function updateNickname(chosen) {
  const id=session()?.id;
  const nickname=await rpc('update_nickname',{nickname:chosen.trim()});
  const current=session();
  if(!current || current.id!==id)throw Error('cloud_auth_error');
  saveSession({...current,nickname});
  return nickname;
}
export const leaveTaskAccess=(taskId)=>rpc('leave_task_access',{task_id:taskId});
export async function deleteAccount() {
  await rpc('delete_account',{});
  await unsubscribeWebPush().catch(()=>{});
  setOfflineMode(false);
  clearSession();
}
