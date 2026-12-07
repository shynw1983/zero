import assert from 'node:assert/strict';
import test from 'node:test';
import {readFile} from 'node:fs/promises';
import vm from 'node:vm';
import crypto from 'node:crypto';
import {changesSince, protectSharedRestore} from '../src/cloud-sync.mjs';
import {emptyBackup, newTask} from '../src/model.mjs';
import {isPushEndpoint, sendWebPush} from '../../api/_lib/web-push.mjs';
import {restoreWebPush, subscribeWebPush, unsubscribeWebPush} from '../src/push.mjs';

test('personal restore preserves current shared comments and activity, including descendants', () => {
  const db = emptyBackup(), root = newTask('Project'), child = newTask('Child',{parentTaskId:root.id});
  db.tasks.push(root,child);
  db.taskComments = [root,child].map((task,i)=>({id:String(i),taskId:task.id,body:'Current',kind:i?'COMMENT':'ACTIVITY'}));
  const baseline = {local:structuredClone(db),rows:[
    {kind:'tasks',id:root.id,project:'team',body:root},
    ...db.taskComments.map(body=>({kind:'taskComments',id:body.id,project:'team',body}))
  ]};
  const old = structuredClone(db);
  old.taskComments = [{...db.taskComments[0],body:'Stale'}];
  for (const candidate of [old,{...old,taskComments:undefined}]) {
    const restored = protectSharedRestore(candidate,db,baseline);
    assert.deepEqual(restored.taskComments,db.taskComments);
    assert.deepEqual(changesSince(restored,baseline),[]);
  }
});

test('only supported push destinations can reach transport and redirects are disabled',async()=>{
  for(const endpoint of ['https://fcm.googleapis.com/fcm/send/fixture',
    'https://updates.push.services.mozilla.com/wpush/v2/fixture',
    'https://web.push.apple.com/fixture','https://wns.example.notify.windows.com/fixture']) {
    assert.equal(isPushEndpoint(endpoint),true);
  }
  for(const endpoint of ['https://unsupported.example.test/fixture','http://fcm.googleapis.com/fixture',
    'https://web.push.apple.com:8443/fixture','https://user@web.push.apple.com/fixture','https://127.0.0.1/fixture']) {
    const result=await sendWebPush({subscription:{endpoint},fetchImpl:()=>assert.fail('unexpected network request')});
    assert.equal(result.gone,true);
  }
  const curve=crypto.createECDH('prime256v1');
  const pub=curve.generateKeys().toString('base64url');
  const result=await sendWebPush({subscription:{endpoint:'https://web.push.apple.com/fixture',p256dh:pub,
    auth:crypto.randomBytes(16).toString('base64url')},payload:'test',vapid:{publicKey:pub,
    privateKey:curve.getPrivateKey().toString('base64url')},fetchImpl:async(_url,opts)=>{
    assert.equal(opts.redirect,'error');
    assert.ok(opts.signal instanceof AbortSignal);
    return new Response(null,{status:201});
  }});
  assert.equal(result.ok,true);
});

test('device subscription belongs to one account, including offline logout and queued push',async t=>{
  let owner='alice', sub=null, closed=0;
  const entries=new Map(), shown=[];
  const cache={match:async key=>entries.get(key)?.clone(),put:async(k,v)=>entries.set(k,v),delete:async k=>entries.delete(k)};
  const caches={open:async()=>cache};
  const reg={getNotifications:async()=>[{close:()=>{closed++}}],
    showNotification:async title=>shown.push(title),
    pushManager:{getSubscription:async()=>sub,subscribe:async()=>sub={
      endpoint:'https://web.push.apple.com/fixture-'+owner,
      toJSON:()=>({keys:{p256dh:'test',auth:'test'}}),unsubscribe:async()=>{sub=null;return true}
    }}};
  const navigator={serviceWorker:{getRegistration:async()=>reg,ready:Promise.resolve(reg)}};
  for(const [name,value] of Object.entries({caches,window:{Notification:{},PushManager:{}},
    navigator,Notification:{permission:'granted'}})){
    const old=Object.getOwnPropertyDescriptor(globalThis,name);
    Object.defineProperty(globalThis,name,{configurable:true,value});
    t.after(()=>{if(old)Object.defineProperty(globalThis,name,old);else delete globalThis[name]});
  }
  const events={};
  const sw=(await readFile(new URL('../src/sw.js',import.meta.url),'utf8')).replace('@@FILES@@','[]');
  vm.runInNewContext(sw,{caches,self:{registration:reg,navigator,addEventListener:(k,v)=>events[k]=v}});
  const push=person=>new Promise((resolve,reject)=>events.push({data:{json:()=>({tag:'task:'+person+':task:time',title:person})},
    waitUntil:p=>p.then(resolve,reject)}));
  const zone=Intl.DateTimeFormat().resolvedOptions().timeZone;
  const enable=()=>subscribeWebPush('QQ',async(name,args)=>{
    assert.equal(name,'register_bound_push');
    assert.equal(args.sub_time_zone,zone);
  },owner,()=>owner);
  await enable();
  const oldBinding={owner,endpoint:sub.endpoint};
  await cache.put('/_push-owner',Response.json(oldBinding));
  assert.equal(await restoreWebPush(owner,async()=>{throw Error('offline')},()=>owner),true);
  assert.deepEqual(await (await cache.match('/_push-owner')).json(),oldBinding);
  let renewals=0;
  const renew=async(name,args)=>{assert.equal(name,'register_bound_push');assert.equal(args.sub_time_zone,zone);renewals++;};
  assert.equal(await restoreWebPush(owner,renew,()=>owner),true);
  assert.equal(await restoreWebPush(owner,renew,()=>owner),true);
  assert.equal(renewals,1);
  await push(owner);
  await unsubscribeWebPush(async()=>{throw Error('offline')});
  await push('alice');
  assert.equal(sub,null);
  assert.ok(closed>0);
  owner='bob';
  assert.equal(await restoreWebPush(owner),false);
  await enable();
  await push('alice');
  await push('bob');
  assert.deepEqual(shown,['alice','bob']);
  owner='charlie';
  assert.equal(await restoreWebPush(owner),false);
  assert.equal(sub,null);
  await enable();
  navigator.serviceWorker.getRegistration = async()=>{throw Error('registration unavailable')};
  await assert.rejects(unsubscribeWebPush(), /registration unavailable/);
  await push(owner);
  assert.deepEqual(shown,['alice','bob']);
});
