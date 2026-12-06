import assert from 'node:assert/strict'
import test from 'node:test'
import {
  taskReminderTrigger, moveTaskReminder, completeTask, dateKey, duplicateTaskSubtree, emptyBackup, expandCalendarEventsForRange, exportIcs, newCalendarEvent, newTask, overdue, rollingEstimationBias, runway, shiftPlannedTime, skipOccurrence, taskCardLocations, validateBackup, weeklyCalibration,
} from '../src/model.mjs'

// Construct local calendar times so the same examples work in Tokyo, UTC and DST zones.
const at = (day, hour = 0, minute = 0) => new Date(2026, 10, day, hour, minute).getTime()
const now = at(29, 13, 15)
const task = (id, fields = {}) => newTask(id, { id, ...fields })
const ids = tasks => tasks.map(item => item.id)

test('a timed deadline becomes overdue during the local day', () => {
  assert.equal(dateKey(new Date(at(29, 0, 1))), '2026-11-29')
  assert.equal(overdue(task('today', { dueDate: at(29), isAllDay: true }), now), false)
  assert.equal(overdue(task('yesterday', { dueDate: at(28), isAllDay: true }), now), true)
  assert.equal(overdue(task('earlier', { dueDate: now - 1, isAllDay: false }), now), true)
  assert.equal(overdue(task('on time', { dueDate: now, isAllDay: false }), now), false)
  assert.equal(overdue(task('finished', { dueDate: at(28), isCompleted: true }), now), false)
})

test('week and fortnight reminders preserve local clocks on creation and reschedule', () => {
  const local = stamp => +new Date(stamp)
  const due = local('2027-03-16T00:00')
  const early = taskReminderTrigger(due, true, 14 * 1440, 510)
  assert.equal(early, local('2027-03-02T08:30'))
  assert.equal(moveTaskReminder(due, early, local('2027-03-30T00:00'), true, true), local('2027-03-16T08:30'))
  const timed = local('2027-11-09T16:45')
  const week = taskReminderTrigger(timed, false, 7 * 1440)
  assert.equal(week, local('2027-11-02T16:45'))
  assert.equal(moveTaskReminder(timed, week, local('2027-11-16T14:00'), false, false), local('2027-11-09T14:00'))
  assert.equal(taskReminderTrigger(timed, false, 5), timed - 300000)
})

test('NOW counts actionable leaves, distinguishing planned minutes from carryover', () => {
  const tasks = [
    task('project', { plannedDate: '2026-11-29', priority: 1, estimatedMinutes: 120 }),
    task('leaf', { parentTaskId: 'project', estimatedMinutes: 25 }),
    task('overdue', { dueDate: at(29, 12), isAllDay: false, estimatedMinutes: 5 }),
    task('inbox'), task('complete', { isCompleted: true }), task('trash', { isDeleted: true }),
  ]
  const result = runway(tasks, { now, skipped: [] })
  assert.deepEqual(ids(result.queue), ['leaf', 'overdue'])
  assert.equal(result.scheduled, 25)
  assert.equal(result.overdue, 5)
})

test('skipping rotates the queue and the undated inbox fills an otherwise empty runway', () => {
  const tasks = [
    task('first', { sortOrder: 1 }), task('second', { sortOrder: 2 }),
    task('filed', { folderId: 'folder' }), task('future', { plannedDate: '2026-12-01' }),
  ]
  const result = runway(tasks, { now, skipped: ['first'] })
  assert.deepEqual(ids(result.queue), ['second', 'first'])
  assert.equal(result.scheduled, 0)
})

test('temporary NOW access preserves the chosen task’s schedule and capacity', () => {
  const item = task('future', {
    plannedDate: '2026-12-05', plannedStartMinute: 615, dueDate: at(36), estimatedMinutes: 60,
  })
  const result = runway([item], { now, temporary: item.id, skipped: [] })
  assert.deepEqual(ids(result.queue), ['future'])
  assert.equal(result.scheduled, 0)
  assert.equal(result.overdue, 0)
  assert.equal(item.plannedDate, '2026-12-05')
  assert.equal(item.plannedStartMinute, 615)
  assert.equal(item.dueDate, at(36))
})

test('the month-end series anchor survives February, preserving descendant and tag links', () => {
  const db = emptyBackup()
  const jan = new Date(2027, 0, 31, 10).getTime()
  const feb = new Date(2027, 1, 28, 10).getTime()
  const march = new Date(2027, 2, 31, 10).getTime()
  db.tasks.push(task('monthly', {
    dueDate: jan, recurrenceRule: 'FREQ=MONTHLY', recurrenceAnchor: jan, firstStep: 'Open notes',
    isAllDay: false, reminderAt: jan - 3_600_000,
  }), task('child', { parentTaskId: 'monthly', dueDate: jan, isCompleted: true }))
  db.tags.push({ id: 'work', name: 'Work' })
  db.taskTagCrossRefs.push({ taskId: 'monthly', tagId: 'work' })
  completeTask(db, 'monthly', jan)
  assert.equal(db.tasks.find(item => item.id === 'monthly').isCompleted, true)
  const next = db.tasks.find(item => item.title === 'monthly' && !item.isCompleted)
  assert.ok(next)
  assert.equal(next.dueDate, feb)
  assert.equal(next.recurrenceAnchor, jan)
  assert.equal(next.reminderAt, feb - 3_600_000)
  assert.equal(next.firstStep, 'Open notes')
  const nextChild = db.tasks.find(item => item.parentTaskId === next.id)
  assert.ok(nextChild)
  assert.equal(nextChild.dueDate, feb)
  assert.equal(nextChild.isCompleted, false)
  assert.ok(db.taskTagCrossRefs.some(ref => ref.taskId === next.id && ref.tagId === 'work'))
  completeTask(db, next.id, feb)
  assert.equal(db.tasks.find(item => item.title === 'monthly' && !item.isCompleted).dueDate, march)
})

test('the earliest supported backup restores without optional arrays', () => {
  const old = {
    schemaVersion: 1, folders: [], tags: [], taskTagCrossRefs: [], focusSessions: [],
    tasks: [{ id: 'old', title: 'Legacy task', dueDate: at(29), isAllDay: false }],
  }
  const backup = validateBackup(old)
  assert.equal(backup.tasks[0].title, 'Legacy task')
  assert.deepEqual(backup.tagPlaces, [])
  assert.deepEqual(backup.taskAttachments, [])
  assert.equal(backup.tasks[0].reminderDisabled, true)
})

test('backups preserve attachments, WGS84 places, focus history and hidden project fields', () => {
  const db = emptyBackup()
  db.tasks.push(task('project'), task('child', {
    parentTaskId: 'project', projectStartMonth: '2025-09', plannedStartMinute: 925,
    plannedDate: '2026-11-29', description: '- [x] Read brief\n- [ ] Revise draft',
  }))
  db.tags.push({ id: 'tag', name: 'Office', isPlaceTag: true, placeTriggerMode: 'BOTH' })
  db.tagPlaces.push({
    id: 'place', tagId: 'tag', label: 'Office', latitude: 35.68, longitude: 139.76, radiusMeters: 300,
  })
  db.taskAttachments.push({ taskId: 'child', jpeg: '/9j/2Q==' })
  db.taskTagCrossRefs.push({ taskId: 'child', tagId: 'tag' })
  db.focusSessions.push({
    id: 'session', taskId: 'child', durationSeconds: 120, mode: 'TWO_MIN_STARTER', completedAt: now,
  })
  const restored = validateBackup(JSON.parse(JSON.stringify(db)))
  const child = restored.tasks.find(item => item.id === 'child')
  assert.equal(child.projectStartMonth, '2025-09')
  assert.equal(child.plannedStartMinute, 925)
  assert.equal(child.description, db.tasks[1].description)
  assert.equal(restored.taskAttachments[0].jpeg, '/9j/2Q==')
  assert.equal(restored.tagPlaces[0].longitude, 139.76)
  assert.equal(restored.tags[0].placeTriggerMode, 'BOTH')
  assert.equal(restored.focusSessions[0].durationSeconds, 120)
  assert.deepEqual(restored.taskTagCrossRefs, db.taskTagCrossRefs)
})

test('incomplete, foreign and future backups are rejected', () => {
  const backup = emptyBackup()
  assert.equal(backup.schemaVersion, 10)
  for (const broken of [
    { ...backup, schemaVersion: 11 }, { ...backup, app: 'Different app' },
    { ...backup, tasks: {} }, { ...backup, tasks: [null] }, { ...backup, tasks: [{ title: 'Missing ID' }] },
    { ...backup, tagPlaces: null },
  ]) assert.throws(() => validateBackup(broken))
})

test('card locations resolve the top-level project and qualify only visible names in different folders', () => {
  const project=task('p',{title:'Shop',folderId:'a'}), nested=task('child',{parentTaskId:'p'});
  const leaf=task('leaf',{parentTaskId:'child',folderId:'b'}), orphan=task('orphan',{parentTaskId:'missing',folderId:'b'});
  const other=task('q',{title:'Shop',folderId:'b'}), sub=task('sub',{parentTaskId:'q'}), unfiled=task('unfiled');
  const all=[project,nested,leaf,orphan,other,sub,unfiled], folders=new Map([['a','J+'],['b','Daily']]);
  const mixed=taskCardLocations(all,[leaf,orphan,unfiled],folders);
  assert.deepEqual(mixed.get('leaf'),{project:'Shop',folder:null});
  assert.deepEqual(mixed.get('orphan'),{project:null,folder:'Daily'});
  assert.equal(mixed.has('unfiled'),false);
  const both=taskCardLocations(all,[leaf,other,sub],folders);
  assert.deepEqual(both.get('leaf'),{project:'Shop',folder:'J+'});
  assert.deepEqual(both.get('sub'),{project:'Shop',folder:'Daily'});
  assert.deepEqual(both.get('q'),{project:null,folder:'Daily'});
  assert.equal(taskCardLocations(all,[project,leaf],folders,'a').has('p'),false);
});

test('duplicateTaskSubtree clones subtree, tags and attachments cleanly', () => {
  const db = emptyBackup();
  const root = task('root', { title: 'Trip', folderId: 'f1', estimatedMinutes: 40, isCompleted: true, completedAt: now, plannedDate: '2026-12-01', deferCount: 3 });
  const child = task('child', { title: 'Pack', parentTaskId: 'root', folderId: 'f1', firstStep: 'Find passport', isCompleted: true });
  db.tasks.push(root, child);
  db.taskTagCrossRefs.push({ taskId: 'root', tagId: 'tag1' }, { taskId: 'child', tagId: 'tag2' });
  db.taskAttachments.push({ taskId: 'root', jpeg: 'AAAA' });

  const copy = duplicateTaskSubtree(db, 'root', ' (Copy)', now + 1000);
  assert.ok(copy);
  assert.notEqual(copy.id, 'root');
  assert.equal(copy.title, 'Trip (Copy)');
  assert.equal(copy.isCompleted, false);
  assert.equal(copy.plannedDate, null);
  assert.equal(copy.deferCount, 0);
  const copyChild = db.tasks.find(t => t.parentTaskId === copy.id);
  assert.ok(copyChild);
  assert.equal(copyChild.title, 'Pack');
  assert.equal(copyChild.firstStep, 'Find passport');
  assert.equal(copyChild.isCompleted, false);
  assert.equal(db.taskTagCrossRefs.some(r => r.taskId === copy.id && r.tagId === 'tag1'), true);
  assert.equal(db.taskTagCrossRefs.some(r => r.taskId === copyChild.id && r.tagId === 'tag2'), true);
  assert.equal(db.taskAttachments.some(a => a.taskId === copy.id && a.jpeg === 'AAAA'), true);
});

test('weeklyCalibration computes project focus breakdown and estimate bias', () => {
  const db = emptyBackup();
  const root = task('p1', { title: 'Launch' });
  const child = task('c1', { title: 'Write', parentTaskId: 'p1', estimatedMinutes: 20 });
  db.tasks.push(root, child);
  db.focusSessions.push(
    { id: 's1', taskId: 'c1', mode: 'POMODORO', durationSeconds: 30 * 60, completedAt: now + 100, createdAt: now, updatedAt: now, isDeleted: false },
  );
  const cal = weeklyCalibration(db, now, now + 86400000);
  assert.equal(cal.totalFocusMinutes, 30);
  assert.equal(cal.projectBreakdown[0].root.id, 'p1');
  assert.equal(cal.projectBreakdown[0].minutes, 30);
  assert.equal(cal.entries[0].estimatedMinutes, 20);
  assert.equal(cal.entries[0].actualMinutes, 30);
  assert.equal(cal.biasPercent, 50);
});

test('exportIcs formats RFC 5545 events and skips completed, deleted, or undated tasks', () => {
  const due = new Date(2026, 10, 30, 14, 15).getTime();
  const tasks = [
    task('timed', {
      title: 'Design; review, sync',
      description: 'First line\nSecond line',
      plannedDate: '2026-11-29',
      plannedStartMinute: 555,
      estimatedMinutes: 45,
    }),
    task('allday', {
      title: 'Focus day',
      plannedDate: '2026-12-01',
      plannedStartMinute: null,
    }),
    task('deadline', {
      title: 'Send report',
      dueDate: due,
      isAllDay: false,
    }),
    task('done', { title: 'Finished', plannedDate: '2026-11-29', isCompleted: true }),
    task('trash', { title: 'Removed', plannedDate: '2026-11-29', isDeleted: true }),
    task('inbox', { title: 'Undated inbox' }),
  ];

  const ics = exportIcs(tasks, now);
  assert.ok(ics.startsWith('BEGIN:VCALENDAR\r\nVERSION:2.0\r\n'));
  assert.ok(ics.endsWith('END:VCALENDAR\r\n'));
  assert.ok(ics.includes('UID:plan-timed@zero.todo\r\n'));
  assert.ok(ics.includes('DTSTART:20261129T091500\r\n'));
  assert.ok(ics.includes('DTEND:20261129T100000\r\n'));
  assert.ok(ics.includes('SUMMARY:Design\\; review\\, sync\r\n'));
  assert.ok(ics.includes('DESCRIPTION:First line\\nSecond line\r\n'));
  assert.ok(ics.includes('UID:plan-allday@zero.todo\r\n'));
  assert.ok(ics.includes('DTSTART;VALUE=DATE:20261201\r\n'));
  assert.ok(ics.includes('DTEND;VALUE=DATE:20261202\r\n'));
  assert.ok(ics.includes('UID:due-deadline@zero.todo\r\n'));
  assert.ok(ics.includes('DTSTART:20261130T141500\r\n'));
  assert.equal(ics.includes('Finished'), false);
  assert.equal(ics.includes('Removed'), false);
  assert.equal(ics.includes('Undated inbox'), false);
});

test('shiftPlannedTime adjusts timeblocks and clamps to day bounds', () => {
  assert.equal(shiftPlannedTime(task('p1', { plannedStartMinute: 600 }), 30), 630);
  assert.equal(shiftPlannedTime(task('p2', { plannedStartMinute: 15 }), -30), 0);
  assert.equal(shiftPlannedTime(task('p3', { plannedStartMinute: 1410 }), 30), 1425);
  assert.equal(shiftPlannedTime(task('p4', { plannedStartMinute: null }), 30), null);
  assert.equal(shiftPlannedTime(task('p5', { plannedStartMinute: 600, isCompleted: true }), 30), null);
});

test('rollingEstimationBias aggregates 30-day calibration samples with clamping and thresholds', () => {
  const db = emptyBackup();
  db.tasks.push(
    task('t1', { estimatedMinutes: 20 }),
    task('t2', { estimatedMinutes: 20 }),
  );
  db.focusSessions.push(
    { id: 'f1', taskId: 't1', mode: 'POMODORO', durationSeconds: 30 * 60, completedAt: now - 2000, createdAt: now, updatedAt: now, isDeleted: false },
  );
  assert.equal(rollingEstimationBias(db, now), null);

  db.focusSessions.push(
    { id: 'f2', taskId: 't2', mode: 'POMODORO', durationSeconds: 30 * 60, completedAt: now - 1000, createdAt: now, updatedAt: now, isDeleted: false },
  );
  const bias = rollingEstimationBias(db, now);
  assert.deepEqual(bias, {
    calibratedTaskCount: 2,
    totalEstimatedMinutes: 40,
    totalActualMinutes: 60,
    biasPercent: 50,
    multiplier: 1.5,
  });

  // Ignore sessions older than 30 days
  assert.equal(rollingEstimationBias(db, now + 35 * 86400000), null);
});

test('month end BYMONTHDAY=-1 and completion-based recurrence match Android behavior', () => {
  const db = emptyBackup();
  const nov30 = new Date(2026, 10, 30, 9, 0).getTime();
  const dec03 = new Date(2026, 11, 3, 16, 0).getTime();
  db.tasks.push(
    task('monthEnd', { dueDate: nov30, isAllDay: false, recurrenceRule: 'FREQ=MONTHLY;BYMONTHDAY=-1', recurrenceAnchor: nov30 }),
    task('afterDone', { dueDate: nov30, isAllDay: false, recurrenceRule: 'FREQ=MONTHLY;X-ZERO-FROM=COMPLETION', recurrenceAnchor: nov30 }),
    task('skipLater', { dueDate: new Date(2026, 11, 10, 0, 0).getTime(), recurrenceRule: 'FREQ=DAILY;INTERVAL=3;X-ZERO-FROM=COMPLETION' }),
  );

  completeTask(db, 'monthEnd', nov30);
  const nextMonthEnd = db.tasks.find(item => item.title === 'monthEnd' && !item.isCompleted);
  assert.equal(dateKey(nextMonthEnd.dueDate), '2026-12-31');

  completeTask(db, 'afterDone', dec03);
  const nextAfter = db.tasks.find(item => item.title === 'afterDone' && !item.isCompleted);
  assert.equal(dateKey(nextAfter.dueDate), '2027-01-03');
  assert.equal(nextAfter.dueDate, nextAfter.recurrenceAnchor);
  assert.equal(new Date(nextAfter.dueDate).getHours(), 9);

  // Skip an overdue completion-mode task -> advances from today; skip a future task -> advances from its due date.
  skipOccurrence(db, nextAfter.id, dec03);
  assert.equal(dateKey(nextAfter.dueDate), '2027-02-03');
  skipOccurrence(db, 'skipLater', dec03);
  assert.equal(dateKey(db.tasks.find(item => item.id === 'skipLater').dueDate), '2026-12-13');
});

test('calendar events validate, expand multi-day and recurring occurrences, and export ICS with LOCATION', () => {
  const db = emptyBackup();
  const start = new Date(2026, 11, 2, 10, 0).getTime();
  const ev = newCalendarEvent('Team Offsite', {
    id: 'ev-offsite',
    startMillis: start,
    endMillis: start + 3600000,
    location: 'Tokyo Station',
    notes: 'Meet at Marunouchi exit',
    url: 'https://zero2do.vercel.app',
    colorKey: 'SAGE',
    recurrenceRule: 'FREQ=WEEKLY',
    reminderMinutesBefore: 15,
  });
  const tripStart = new Date(2026, 11, 1, 0, 0).getTime();
  const tripEnd = new Date(2026, 11, 3, 0, 0).getTime();
  const trip = newCalendarEvent('Osaka Trip', {
    id: 'ev-trip',
    startMillis: tripStart,
    endMillis: tripEnd,
    isAllDay: true,
    location: 'Osaka',
  });
  db.calendarEvents.push(ev, trip);
  const validated = validateBackup(db);
  assert.equal(validated.calendarEvents.length, 2);

  const expanded = expandCalendarEventsForRange(validated.calendarEvents, '2026-12-01', '2026-12-10');
  assert.deepEqual(expanded.get('2026-12-01').map(o => o.event.id), ['ev-trip']);
  assert.deepEqual(expanded.get('2026-12-02').map(o => o.event.id), ['ev-trip', 'ev-offsite']);
  assert.deepEqual(expanded.get('2026-12-09').map(o => o.event.id), ['ev-offsite']);

  const ics = exportIcs(db.tasks, start, db.calendarEvents);
  assert.match(ics, /SUMMARY:Team Offsite/);
  assert.match(ics, /LOCATION:Tokyo Station/);
  assert.match(ics, /RRULE:FREQ=WEEKLY/);
  assert.match(ics, /TRIGGER:-PT15M/);
});
