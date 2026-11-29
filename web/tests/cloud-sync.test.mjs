import {test} from 'node:test';
import assert from 'node:assert/strict';
import {emptyBackup,newTask} from '../src/model.mjs';
import {changesSince,materialize,protectSharedRestore,inviteToken} from '../src/cloud-sync.mjs';

test('sync orders new children after parents and preserves wire values for device defaults',()=>{
  const raw={id:'p',title:'Project'};
  const rows=[{id:'p',kind:'tasks',project:'team',body:raw}];
  const local=materialize(rows);
  const edited=structuredClone(local);
  edited.tasks[0].title='Renamed';
  edited.tasks.unshift(newTask('Child',{id:'c',parentTaskId:'p'}));
  const delta=changesSince(edited,{local,rows});
  assert.deepEqual(delta.map(r=>r.id),['p','c']);
  assert.deepEqual(delta[0].after,{id:'p',title:'Renamed'});
  assert.equal(delta[0].project,'team');
  assert.deepEqual(changesSince(local,{local,rows}),[]);
});

test('personal backup replacement preserves project edits and unsent children',()=>{
  const local=emptyBackup();
  local.tasks=[newTask('My edit',{id:'p'}),newTask('Unsent',{id:'c',parentTaskId:'p'})];
  const old=emptyBackup();
  old.tasks=[newTask('Old copy',{id:'p'}),newTask('My old task',{id:'x'})];
  const result=protectSharedRestore(old,local,{rows:[{kind:'tasks',id:'p',project:'group'}]});
  assert.deepEqual(result.tasks.map(t=>t.title),['My old task','My edit','Unsent']);
  assert.equal(old.tasks[0].title,'Old copy');
});

test('invitation is read from a fragment or a pasted code',()=>{
  const token='00000000-0000-4000-8000-000000000001';
  assert.equal(inviteToken('https://zero2do.vercel.app/#invite='+token),token);
  assert.equal(inviteToken(token),token);
  assert.throws(()=>inviteToken('anything else'));
});
