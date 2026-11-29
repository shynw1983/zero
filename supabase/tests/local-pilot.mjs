// Requires a local Supabase stack, Mailpit, and the two confirmed pilot fixtures.
import assert from 'node:assert/strict';
import {setTimeout as delay} from 'node:timers/promises';
import {newTask} from '../../web/src/model.mjs';
import {changesSince,materialize} from '../../web/src/cloud-sync.mjs';
const api='http://127.0.0.1:54321',mail='http://127.0.0.1:54324/api/v1/';
const key=process.env.ZERO_LOCAL_TEST_PUBLISHABLE_KEY;
assert.ok(key,'Set ZERO_LOCAL_TEST_PUBLISHABLE_KEY to the local publishable key.');
async function post(path,body,token) {
  const response=await fetch(api+path,{method:'POST',headers:{apikey:key,'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:JSON.stringify(body)});
  assert.ok(response.ok,path+' HTTP '+response.status);
  return response.json();
}
async function login(email) {
  const inbox=async()=> (await (await fetch(mail+'messages')).json()).messages;
  const old=new Set((await inbox()).map(m=>m.ID));
  await post('/auth/v1/otp',{email,create_user:false});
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
const alice=await login('alice@zero.example.test');
const first=await sync(alice), baseline={...first,local:materialize(first.rows)};
const local=structuredClone(baseline.local);
const personal=newTask('Personal'),project=newTask('Project',{plannedDate:'2026-12-04'}),child=newTask('Book',{parentTaskId:project.id});
local.tasks.push(personal,project,child);
await sync(alice,changesSince(local,baseline));
await delay(1200);
const anotherDevice=await login('alice@zero.example.test');
const other=materialize((await sync(anotherDevice)).rows);
assert.ok(other.tasks.some(t=>t.id===personal.id));assert.ok(other.tasks.some(t=>t.id===child.id));
const invitation=await post('/rest/v1/rpc/zero_invite',{task_id:child.id,recipient:'bob@zero.example.test'},alice);
const bob=await login('bob@zero.example.test');
assert.ok(!(await sync(bob)).rows.some(r=>r.id===project.id));
await post('/rest/v1/rpc/zero_join',{invitation},bob);
const incoming=await sync(bob), bbase={...incoming,local:materialize(incoming.rows)};
assert.ok(!bbase.local.tasks.some(t=>t.id===personal.id || t.id===project.id));
assert.equal(bbase.local.tasks.find(t=>t.id===child.id).parentTaskId,null);
const edit=structuredClone(bbase.local);
const grandchild=newTask('New descendant',{parentTaskId:child.id});
edit.tasks.push(grandchild);
edit.tasks.find(t=>t.id===child.id).title='Booked';
edit.tasks.find(t=>t.id===child.id).plannedDate='2026-12-05';
const changes=changesSince(edit,bbase);
await sync(bob,changes);await sync(bob,changes);
const owner=materialize((await sync(alice)).rows);
assert.equal(owner.tasks.find(t=>t.id===child.id).title,'Booked');
assert.equal(owner.tasks.find(t=>t.id===child.id).parentTaskId,project.id);
assert.equal(owner.tasks.find(t=>t.id===child.id).plannedDate,null);
assert.equal(owner.tasks.find(t=>t.id===grandchild.id).parentTaskId,child.id);
assert.equal(owner.tasks.find(t=>t.id===project.id).plannedDate,'2026-12-04');
console.log('Passed three email OTP logins, personal sync, recipient-only join, shared edit, retry and schedule privacy.');
