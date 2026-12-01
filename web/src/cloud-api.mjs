import {cloudConfig} from './cloud-config.mjs';
export const configured=Boolean(cloudConfig.url && cloudConfig.key);
const storageKey='zero-pilot-session';
export function session() {
  try {return JSON.parse(sessionStorage.getItem(storageKey)??'null');} catch {return null;}
}
export function clearSession(){sessionStorage.removeItem(storageKey);}
function remember(data,nickname) {
  if(!data.user?.id || !data.refresh_token || !data.access_token)throw Error('cloud_auth_error');
  const next={id:data.user.id,email:data.user.email,token:data.access_token,refresh:data.refresh_token,
    nickname:nickname??(session()?.id===data.user.id?session().nickname:null),expires:Date.now()+data.expires_in*1000};
  sessionStorage.setItem(storageKey,JSON.stringify(next));
  return next;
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
    zero_invitation:'cloud_invite_invalid',zero_recipient:'cloud_recipient_error'};
  throw Error(codes[error.message]??(response.status===429?'cloud_rate_limit':path.startsWith('/auth/')?'cloud_auth_error':'cloud_service_error'));
}
export const sendCode=(email,register=false)=>post('/auth/v1/otp',{email,create_user:register});
export async function verifyCode(email,token) {
  const result=await post('/auth/v1/verify',{email,token,type:'email'});
  const profile=await post('/rest/v1/rpc/zero_profile',{},result.access_token);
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
export function logout() {
  const s=session();
  clearSession();
  if(s)post('/auth/v1/logout?scope=local',{},s.token,true).catch(()=>{});
}

export async function loadNickname(chosen) {
  const id=session()?.id;
  const nickname=chosen===undefined ? (await rpc('profile',{})).nickname : await rpc('register_profile',{nickname:chosen.trim()});
  const current=session();
  if(!current || current.id!==id)throw Error('cloud_auth_error');
  sessionStorage.setItem(storageKey,JSON.stringify({...current,nickname}));
  return nickname;
}
