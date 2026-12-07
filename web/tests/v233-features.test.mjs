import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { buildCalendarFeedIcs } from '../../api/_lib/ics-feed.mjs';
import { createVapidAuthorization, encryptWebPushPayload, fromBase64Url, toBase64Url } from '../../api/_lib/web-push.mjs';
import { parseQuickCaptureTokens } from '../src/quick-parse.mjs';
import { buildTemplateFromSubtree, instantiateTemplate } from '../src/templates.mjs';
import { SCHEMA, emptyBackup, newTask, shiftExtraReminders, validateBackup } from '../src/model.mjs';
import { changesSince } from '../src/cloud-sync.mjs';

test('Android v10 backups preserve a full-size attachment through Web import and sync', () => {
  const backup = emptyBackup(), task = newTask('Archive');
  const data = crypto.randomBytes(3 * 1024 * 1024);
  backup.tasks.push(task);
  backup.taskFiles.push({
    id:'pdf', taskId:task.id, fileName:'archive.pdf', mimeType:'application/pdf',
    sizeBytes:data.length, data:data.toString('base64'), createdAt:123
  });
  const restored = validateBackup(JSON.parse(JSON.stringify(backup)));
  const file = changesSince(restored, null).find(row=>row.kind==='taskFiles').after;
  assert.equal(file.sizeBytes, data.length);
  assert.deepEqual(Buffer.from(file.data, 'base64'), data);
});

test('ICS calendar feed includes events and timed/all-day active tasks while skipping done or deleted', () => {
  const ics = buildCalendarFeedIcs({
    calendarEvents: [
      {
        id: 'ev1',
        title: 'Team Sync',
        startMillis: Date.UTC(2026, 11, 10, 9, 0, 0),
        endMillis: Date.UTC(2026, 11, 10, 10, 0, 0),
        isAllDay: false,
        location: 'Room A, Floor 2',
        reminderMinutesBefore: 15,
        isDeleted: false
      },
      {
        id: 'ev2',
        title: 'Offsite Day',
        startMillis: Date.UTC(2026, 11, 11, 15, 0, 0), // 00:00 JST on Dec 12
        endMillis: Date.UTC(2026, 11, 12, 15, 0, 0),
        isAllDay: true,
        isDeleted: false
      }
    ],
    tasks: [
      {
        id: 't1',
        title: 'Submit Report',
        plannedDate: '2026-12-13',
        plannedStartMinute: 540,
        estimatedMinutes: 45,
        priority: 1,
        assigneeName: 'Alice',
        firstStep: 'Open spreadsheet',
        recurrenceRule: 'FREQ=WEEKLY;X-ZERO-MODE=FIXED',
        isCompleted: false,
        isDeleted: false
      },
      {
        id: 't2',
        title: 'Finished Task',
        plannedDate: '2026-12-13',
        isCompleted: true,
        isDeleted: false
      }
    ]
  }, Date.UTC(2026, 11, 6, 0, 0, 0));

  assert.match(ics, /BEGIN:VCALENDAR/);
  assert.match(ics, /UID:zero-event-ev1@zero2do\.app/);
  assert.match(ics, /LOCATION:Room A\\, Floor 2/);
  assert.match(ics, /TRIGGER:-PT15M/);
  assert.match(ics, /DTSTART;VALUE=DATE:20261212/);
  assert.match(ics, /UID:zero-task-t1@zero2do\.app/);
  assert.match(ics, /PRIORITY:1/);
  assert.match(ics, /RRULE:FREQ=WEEKLY\r\n/);
  assert.doesNotMatch(ics, /zero-task-t2/);
});

test('Web Push VAPID ES256 JWT verifies and aes128gcm payload round-trips via ECDH + HKDF', () => {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
  const pubJwk = publicKey.export({ format: 'jwk' });
  const privJwk = privateKey.export({ format: 'jwk' });
  const pubRaw = Buffer.concat([Buffer.from([0x04]), fromBase64Url(pubJwk.x), fromBase64Url(pubJwk.y)]);
  const publicKeyB64Url = toBase64Url(pubRaw);

  const authHeader = createVapidAuthorization({
    endpoint: 'https://web.push.apple.com/QSomeSubscriptionPath',
    subject: 'mailto:support@zero2do.app',
    publicKeyB64Url,
    privateKeyB64Url: privJwk.d,
    nowSeconds: 1700000000
  });
  const m = authHeader.match(/^vapid t=([^,]+), k=([^\s]+)$/);
  assert.ok(m);
  const [h, p, s] = m[1].split('.');
  const verified = crypto.verify(
    'sha256',
    Buffer.from(`${h}.${p}`),
    { key: publicKey, dsaEncoding: 'ieee-p1363' },
    fromBase64Url(s)
  );
  assert.equal(verified, true);

  // Simulate user agent subscription keypair + auth secret and decrypt the produced aes128gcm packet
  const uaEcdh = crypto.createECDH('prime256v1');
  const uaPublic = uaEcdh.generateKeys();
  const authSecret = crypto.randomBytes(16);
  const packet = encryptWebPushPayload({
    payload: JSON.stringify({ title: 'Reminder', body: 'Pay rent' }),
    p256dhB64Url: toBase64Url(uaPublic),
    authB64Url: toBase64Url(authSecret)
  });

  const salt = packet.subarray(0, 16);
  const idlen = packet[20];
  assert.equal(idlen, 65);
  const asPublic = packet.subarray(21, 21 + idlen);
  const ciphertextWithTag = packet.subarray(21 + idlen);
  const ciphertext = ciphertextWithTag.subarray(0, ciphertextWithTag.length - 16);
  const tag = ciphertextWithTag.subarray(ciphertextWithTag.length - 16);

  const shared = uaEcdh.computeSecret(asPublic);
  const keyInfo = Buffer.concat([Buffer.from('WebPush: info\0'), uaPublic, asPublic]);
  const ikm = Buffer.from(crypto.hkdfSync('sha256', shared, authSecret, keyInfo, 32));
  const cek = Buffer.from(crypto.hkdfSync('sha256', ikm, salt, Buffer.from('Content-Encoding: aes128gcm\0'), 16));
  const nonce = Buffer.from(crypto.hkdfSync('sha256', ikm, salt, Buffer.from('Content-Encoding: nonce\0'), 12));

  const decipher = crypto.createDecipheriv('aes-128-gcm', cek, nonce);
  decipher.setAuthTag(tag);
  const plain = Buffer.concat([decipher.update(ciphertext), decipher.final()]);
  assert.equal(plain[plain.length - 1], 0x02);
  assert.deepEqual(JSON.parse(plain.subarray(0, plain.length - 1).toString('utf8')), {
    title: 'Reminder',
    body: 'Pay rent'
  });
});

test('Quick capture NLP extracts 4-language recurrence phrases and event prefixes', () => {
  const dailyEn = parseQuickCaptureTokens('Standup every weekday @work');
  assert.equal(dailyEn.recurrenceRule, 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR');
  assert.equal(dailyEn.isEvent, false);
  assert.equal(dailyEn.title, 'Standup @work');

  const zhEv = parseQuickCaptureTokens('日程: 团队周会 每周');
  assert.equal(zhEv.isEvent, true);
  assert.equal(zhEv.recurrenceRule, 'FREQ=WEEKLY');
  assert.equal(zhEv.title, '团队周会');

  const jaDaily = parseQuickCaptureTokens('読書 毎日');
  assert.equal(jaDaily.recurrenceRule, 'FREQ=DAILY');
  assert.equal(jaDaily.title, '読書');

  const koEv = parseQuickCaptureTokens('일정: 치과 검진 매달');
  assert.equal(koEv.isEvent, true);
  assert.equal(koEv.recurrenceRule, 'FREQ=MONTHLY');
  assert.equal(koEv.title, '치과 검진');
});

test('Task templates snapshot subtree and instantiate with shifted dates', () => {
  const db = {
    tasks: [
      {
        id: 'root',
        parentTaskId: null,
        folderId: 'f1',
        title: 'Release v1',
        description: 'Notes',
        firstStep: 'Tag release',
        priority: 1,
        estimatedMinutes: 60,
        plannedDate: '2026-12-01',
        dueDate: new Date('2026-12-03T12:00:00').getTime(),
        isAllDay: true,
        isDeleted: false
      },
      {
        id: 'child',
        parentTaskId: 'root',
        folderId: 'f1',
        title: 'Smoke test',
        description: '- [x] Check login',
        firstStep: null,
        priority: 2,
        estimatedMinutes: 20,
        plannedDate: '2026-12-02',
        dueDate: new Date('2026-12-04T12:00:00').getTime(),
        isAllDay: true,
        isDeleted: false
      }
    ],
    tags: [{ id: 't1', name: 'Release', isDeleted: false }],
    taskTagCrossRefs: [{ taskId: 'root', tagId: 't1' }]
  };
  const tpl = buildTemplateFromSubtree(db, 'root', 'Release Checklist');
  assert.ok(tpl);
  assert.equal(tpl.name, 'Release Checklist');
  const targetDb = {
    tasks: [],
    tags: [{ id: 't1', name: 'Release', isDeleted: false }],
    taskTagCrossRefs: []
  };
  const createdRoot = instantiateTemplate(targetDb, tpl, { startDate: '2026-12-10', folderId: 'f2' });
  assert.ok(createdRoot);
  assert.equal(targetDb.tasks.length, 2);
  const [newRoot, newChild] = targetDb.tasks;
  assert.equal(newRoot.parentTaskId, null);
  assert.equal(newRoot.folderId, 'f2');
  assert.equal(newRoot.plannedDate, '2026-12-10');
  assert.equal(newChild.parentTaskId, newRoot.id);
  assert.equal(newChild.plannedDate, '2026-12-11');
  assert.equal(newChild.description, '- [ ] Check login');
  assert.deepEqual(targetDb.taskTagCrossRefs, [{ taskId: newRoot.id, tagId: 't1' }]);
});

test('v10 backup preserves extraReminders, assignee, files, templates, syncedPreferences, comments', () => {
  assert.equal(SCHEMA, 10);
  const now = Date.now();
  const due0 = Date.UTC(2026, 11, 10, 9, 0, 0);
  const due1 = Date.UTC(2026, 11, 11, 9, 0, 0);
  const shifted = shiftExtraReminders([due0 - 3600000, due0 - 900000], due0, due1, false, false);
  assert.deepEqual(shifted, [due1 - 3600000, due1 - 900000]);

  const parsed = validateBackup({
    schemaVersion: 10,
    exportedAt: now,
    folders: [],
    tags: [],
    tagPlaces: [],
    focusSessions: [],
    taskTagCrossRefs: [],
    taskAttachments: [],
    tasks: [{
      id: 't1', title: 'Assigned', folderId: null, parentTaskId: null,
      createdAt: now, updatedAt: now, sortOrder: 0, priority: 2,
      extraReminders: [due1 - 900000], assigneeId: 'u1', assigneeName: 'Bob'
    }],
    taskFiles: [{ id: 'tf1', taskId: 't1', fileName: 'spec.pdf', mimeType: 'application/pdf', data: 'JVBERi0=', sizeBytes: 5, createdAt: now }],
    taskTemplates: [{ id: 'tpl1', name: 'T', itemsJson: '[]', createdAt: now, updatedAt: now, isDeleted: false }],
    syncedPreferences: [{ id: 'prefs', payload: '{"weekStart":"sunday"}', updatedAt: now }],
    taskComments: [{ id: 'c1', taskId: 't1', authorName: 'Bob', body: 'On it', kind: 'COMMENT', createdAt: now, updatedAt: now, isDeleted: false }]
  });
  assert.deepEqual(parsed.tasks[0].extraReminders, [due1 - 900000]);
  assert.equal(parsed.tasks[0].assigneeName, 'Bob');
  assert.equal(parsed.taskFiles.length, 1);
  assert.equal(parsed.taskTemplates.length, 1);
  assert.equal(parsed.syncedPreferences.length, 1);
  assert.equal(parsed.taskComments.length, 1);
});

test('ICS keeps local planned times across midnight and only emits explicit event alarms', () => {
  const start = Date.UTC(2026, 11, 31, 9);
  const events = [undefined, null, '', ' ', 0, 15].map((lead, i) =>
    ({id:String(i), startMillis:start, reminderMinutesBefore:lead}));
  const ics = buildCalendarFeedIcs({calendarEvents:events, tasks:[
    {id:'plan',plannedDate:'2026-12-31',plannedStartMinute:1425,estimatedMinutes:45},
    {id:'due',dueDate:start,isAllDay:false}
  ]},start);
  const blocks = ics.split('BEGIN:VEVENT').slice(1);
  assert.deepEqual(blocks.slice(0,6).map(block=>/BEGIN:VALARM/.test(block)), [false,false,false,false,true,true]);
  assert.match(blocks[4], /TRIGGER:-PT0M/);
  assert.match(blocks[6], /DTSTART:20261231T234500\r\nDTEND:20270101T003000\r\n/);
  assert.match(blocks[7], /DTSTART:20261231T090000Z\r\n/);
  assert.match(ics, /DTSTAMP:20261231T090000Z/);
});

test('undated project templates anchor the earliest reachable child date', () => {
  const db = emptyBackup();
  db.tasks.push(newTask('Project',{id:'root'}),newTask('Plan',{id:'child',parentTaskId:'root',plannedDate:'2026-12-05'}),
    newTask('Due',{id:'leaf',parentTaskId:'child',dueDate:+new Date('2026-12-02T09:00:00')}),
    newTask('Unrelated',{id:'other',plannedDate:'2024-01-01'}));
  const target = emptyBackup();
  instantiateTemplate(target,buildTemplateFromSubtree(db,'root'),{startDate:'2027-01-01'});
  assert.equal(target.tasks.length,3);
  assert.equal(target.tasks[0].plannedDate,null);
  assert.equal(target.tasks[0].dueDate,null);
  assert.equal(target.tasks[1].plannedDate,'2027-01-04');
  assert.equal(target.tasks[2].dueDate,+new Date('2027-01-01T00:00:00'));
});

test('saved filters preserve native and web settings across old and current formats', async () => {
  const {encodeSavedFilter, decodeSavedFilter} = await import('../src/cloud-sync.mjs');
  const filter = JSON.stringify({status:'COMPLETE',date:'OVERDUE',tags:['work'],current:false,assignedToMe:true});
  const migrated = decodeSavedFilter({id:'v',filter});
  assert.deepEqual(migrated.filters,{status:'done',date:'late',assigned:true});
  const oldWeb = decodeSavedFilter({filter,webFilters:{status:'complete',date:'overdue'}});
  assert.deepEqual(oldWeb.filters,migrated.filters);
  const changed = encodeSavedFilter({...migrated,sort:'due',filters:{status:'open',date:'today',priority:'2',assigned:false}});
  assert.deepEqual(JSON.parse(changed.filter),{status:'OPEN',date:'TODAY',tags:['work'],current:false,assignedToMe:false});
  assert.deepEqual(decodeSavedFilter(changed).filters,changed.webFilters);
  assert.equal(decodeSavedFilter(changed).sort,'due');
});

test('dispatch acknowledges each device separately and reports database acknowledgement failures', async t => {
  const {default:dispatch} = await import('../../api/push-dispatch.mjs');
  const signer = crypto.createECDH('prime256v1'), subscriber = crypto.createECDH('prime256v1');
  const config = {CRON_SECRET:'fixture',SUPABASE_URL:'https://fixture.invalid',SUPABASE_SERVICE_ROLE_KEY:'fixture',
    VAPID_PUBLIC_KEY:signer.generateKeys().toString('base64url'),VAPID_PRIVATE_KEY:signer.getPrivateKey().toString('base64url')};
  const old = Object.fromEntries(Object.keys(config).map(key=>[key,process.env[key]]));
  Object.assign(process.env,config);
  t.after(()=>{for(const [key,value] of Object.entries(old)) {if(value===undefined) delete process.env[key];else process.env[key]=value;}});
  const keys = {p256dh:subscriber.generateKeys().toString('base64url'),auth:crypto.randomBytes(16).toString('base64url')};
  const acks = [];
  let rejectAck = false;
  t.mock.method(globalThis,'fetch',async (url, options) => {
    if(url.endsWith('claim_pushes')) return Response.json(['one','retry','gone'].map(id=>({
      dedupeKey:id,itemId:'task',kind:'task',subscriptions:[{...keys,endpoint:'https://web.push.apple.com/'+id}]})));
    if(url.endsWith('finish_pushes')) {acks.push(JSON.parse(options.body)); return new Response(null,{status:rejectAck?500:204});}
    return new Response(null,{status:{one:201,retry:503,gone:410}[new URL(url).pathname.slice(1)]});
  });
  const response={status(n){this.code=n;return this;},json(o){this.body=o;}};
  const request = {method:'POST',headers:{authorization:'Bearer fixture'}};
  await dispatch(request,response);
  assert.equal(response.code,200);
  assert.deepEqual(acks[0].delivered,['one']);
  assert.deepEqual(acks[0].gone,['gone']);
  assert.equal(response.body.processed,3);
  rejectAck=true;
  await dispatch(request,response);
  assert.equal(response.code,502);
});

test('haptic intensity normalizes legacy toggles and scales pulse duration', async () => {
  const {normalizeHapticIntensity, hapticDurationMs} = await import('../src/model.mjs');
  assert.equal(normalizeHapticIntensity('on'), 'medium');
  assert.equal(normalizeHapticIntensity(undefined), 'medium');
  assert.equal(normalizeHapticIntensity('off'), 'off');
  assert.equal(normalizeHapticIntensity('light'), 'light');
  assert.equal(normalizeHapticIntensity('strong'), 'strong');
  assert.equal(hapticDurationMs('off'), 0);
  assert.ok(hapticDurationMs('light') > 0);
  assert.ok(hapticDurationMs('light') < hapticDurationMs('medium'));
  assert.ok(hapticDurationMs('medium') < hapticDurationMs('strong'));
});
