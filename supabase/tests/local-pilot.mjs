// Requires a local Supabase stack, Mailpit and OTP templates for signup and sign-in.
import assert from 'node:assert/strict';
import {setTimeout as delay} from 'node:timers/promises';
import {newTask} from '../../web/src/model.mjs';
import {changesSince,materialize} from '../../web/src/cloud-sync.mjs';
import {createRealtimeWatcher} from '../../web/src/cloud-realtime.mjs';
const api='http://127.0.0.1:54321',mail='http://127.0.0.1:54324/api/v1/';
const key=process.env.ZERO_LOCAL_TEST_PUBLISHABLE_KEY;
assert.ok(key,'Set ZERO_LOCAL_TEST_PUBLISHABLE_KEY to the local publishable key.');
async function post(path,body,token) {
  const response=await fetch(api+path,{method:'POST',headers:{apikey:key,'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:JSON.stringify(body)});
  assert.ok(response.ok,path+' HTTP '+response.status);
  return response.json();
}
async function login(email,register=false) {
  const inbox=async()=> (await (await fetch(mail+'messages')).json()).messages;
  const old=new Set((await inbox()).map(m=>m.ID));
  await post('/auth/v1/otp',{email,create_user:register});
  for(let i=0;i<150;i++) {
    const messages=await inbox();
    const msg=messages.find(m=>!old.has(m.ID)&&m.To.some(t=>t.Address===email));
    if(msg) {
      const text=(await(await fetch(mail+'message/'+msg.ID)).json()).Text;
      const token=text.match(/\b\d{6}\b/)?.[0];assert.ok(token,'Expected a six-digit OTP');
      return (await post('/auth/v1/verify',{email,token,type:'email'})).access_token;
    }
    await delay(200);
  }
  assert.fail('Local OTP timed out');
}
const sync=(token,changes=[],known={})=>post('/rest/v1/rpc/zero_sync',{changes,known},token);
async function receiveAfterWrite(token,write,hasChange) {
  const joined=Promise.withResolvers(), refreshed=Promise.withResolvers();
  let acceptSignals=false;
  // The channel join can succeed before PostgreSQL has installed its subscription.
  class PilotSocket extends WebSocket {
    constructor(url) {
      super(url);
      this.addEventListener('message',({data})=>{
        const {event,payload}=JSON.parse(data);
        if(event==='system' && payload.extension==='postgres_changes' && payload.status==='ok')joined.resolve();
      });
    }
  }
  const watcher=createRealtimeWatcher({url:api,key,getToken:()=>token,
    WebSocketImpl:PilotSocket,
    onSignal:()=>{
      if(acceptSignals)sync(token).then(snapshot=>{
        if(hasChange(materialize(snapshot.rows)))refreshed.resolve(snapshot);
      }).catch(refreshed.reject);
    }
  });
  let timer;
  const timeout=new Promise((_,reject)=>{timer=setTimeout(()=>reject(Error('Realtime subscription or refresh timed out')),60000);});
  try {
    watcher.start();
    const submitted=joined.promise.then(()=>{acceptSignals=true;return write();});
    const [,snapshot]=await Promise.race([Promise.all([submitted,refreshed.promise]),timeout]);
    return snapshot;
  } finally {
    acceptSignals=false;watcher.stop();clearTimeout(timer);
  }
}
const suffix=crypto.randomUUID().slice(0,8);
const aliceEmail='alice-'+suffix+'@zero.example.test', bobEmail='bob-'+suffix+'@zero.example.test';
const alice=await login(aliceEmail,true), bob=await login(bobEmail,true);
assert.deepEqual(await post('/rest/v1/rpc/zero_profile',{},alice),{nickname:null});
const aName='Alice-'+suffix, bName='Bob-'+suffix;
assert.equal(await post('/rest/v1/rpc/zero_register_profile',{nickname:aName},alice),aName);
assert.equal(await post('/rest/v1/rpc/zero_register_profile',{nickname:bName},bob),bName);
const first=await sync(alice), baseline={...first,local:materialize(first.rows)};
const local=structuredClone(baseline.local);
const personal=newTask('Personal'),project=newTask('Project',{plannedDate:'2026-12-04'}),child=newTask('Book',{parentTaskId:project.id});
local.tasks.push(personal,project,child);
await sync(alice,changesSince(local,baseline));
await delay(1200);
const anotherDevice=await login(aliceEmail);
const other=materialize((await sync(anotherDevice)).rows);
assert.ok(other.tasks.some(t=>t.id===personal.id));assert.ok(other.tasks.some(t=>t.id===child.id));
const person=await post('/rest/v1/rpc/zero_find_recipient',{lookup:bName},alice);
assert.equal(person.nickname,bName);
const sent=await post('/rest/v1/rpc/zero_invite_person',{task_id:child.id,recipient_id:person.id},alice);
assert.equal(sent,true);
const beforeJoin=await sync(bob);
assert.ok(!beforeJoin.rows.some(r=>r.id===project.id || r.id===child.id));
const pending=(await sync(bob,[],beforeJoin.versions)).invitations;
const invitation=pending.find(i=>i.title===child.title && i.sender===aName).token;
await post('/rest/v1/rpc/zero_join',{invitation},bob);
const incoming=await sync(bob), bbase={...incoming,local:materialize(incoming.rows)};
assert.ok(!bbase.local.tasks.some(t=>t.id===personal.id || t.id===project.id));
assert.equal(bbase.local.tasks.find(t=>t.id===child.id).parentTaskId,null);
assert.ok(!incoming.invitations.some(i=>i.token===invitation));
const edit=structuredClone(bbase.local);
const grandchild=newTask('New descendant',{parentTaskId:child.id});
edit.tasks.push(grandchild);
edit.tasks.find(t=>t.id===child.id).title='Booked';
edit.tasks.find(t=>t.id===child.id).plannedDate='2026-12-05';
const changes=changesSince(edit,bbase);
const observed=await receiveAfterWrite(anotherDevice,()=>sync(bob,changes),
  db=>db.tasks.some(t=>t.id===grandchild.id && t.parentTaskId===child.id));
await sync(bob,changes);
const owner=materialize(observed.rows);
assert.equal(owner.tasks.find(t=>t.id===child.id).title,'Booked');
assert.equal(owner.tasks.find(t=>t.id===child.id).parentTaskId,project.id);
assert.equal(owner.tasks.find(t=>t.id===child.id).plannedDate,null);
assert.equal(owner.tasks.find(t=>t.id===grandchild.id).parentTaskId,child.id);
assert.equal(owner.tasks.find(t=>t.id===project.id).plannedDate,'2026-12-04');
const ownerEdit=structuredClone(owner);
const nextChild=newTask('Owner follow-up',{parentTaskId:child.id});
ownerEdit.tasks.push(nextChild);
await receiveAfterWrite(bob,()=>sync(alice,changesSince(ownerEdit,{...observed,local:owner})),
  db=>db.tasks.some(t=>t.id===nextChild.id && t.parentTaskId===child.id));
console.log('Passed two signups, repeat OTP login, personal sync, recipient-only join, shared edits, retry, schedule privacy and bidirectional Realtime refresh.');
