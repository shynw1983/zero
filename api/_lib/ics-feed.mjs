function escapeIcsText(value = '') {
  return String(value ?? '')
    .replace(/\\/g, '\\\\')
    .replace(/\r\n|\r|\n/g, '\\n')
    .replace(/,/g, '\\,')
    .replace(/;/g, '\\;');
}

function pad(n) {
  return String(n).padStart(2, '0');
}

function formatStamp(ms, suffix = 'Z') {
  const d = new Date(Number(ms));
  return (
    d.getUTCFullYear() +
    pad(d.getUTCMonth() + 1) +
    pad(d.getUTCDate()) +
    'T' +
    pad(d.getUTCHours()) +
    pad(d.getUTCMinutes()) +
    pad(d.getUTCSeconds()) + suffix
  );
}

function formatUtcDateFromMs(ms) {
  const d = new Date(Number(ms));
  return d.getUTCFullYear() + pad(d.getUTCMonth() + 1) + pad(d.getUTCDate());
}

function formatYmdCompact(ymd) {
  return String(ymd || '').replaceAll('-', '');
}

function nextYmdCompact(ymd) {
  const [y, m, d] = String(ymd).split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + 1));
  return dt.getUTCFullYear() + pad(dt.getUTCMonth() + 1) + pad(dt.getUTCDate());
}

function taskIcsPriority(priority) {
  switch (Number(priority)) {
    case 1: return 1;
    case 2: return 5;
    case 3: return 9;
    default: return 0;
  }
}

export function buildCalendarFeedIcs(payload = {}, nowMs = Date.now()) {
  const dtStamp = formatStamp(nowMs);
  const lines = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//ZERO//ZERO Task & Calendar Feed//EN',
    'CALSCALE:GREGORIAN',
    'METHOD:PUBLISH',
    'X-WR-CALNAME:ZERO',
    'X-PUBLISHED-TTL:PT15M',
    'REFRESH-INTERVAL;VALUE=DURATION:PT15M'
  ];

  const events = Array.isArray(payload.calendarEvents) ? payload.calendarEvents : [];
  for (const ev of events) {
    if (!ev || ev.isDeleted || ev.startMillis == null) continue;
    const startMs = Number(ev.startMillis);
    const endMs = Number(ev.endMillis ?? startMs + (ev.isAllDay ? 86400000 : 3600000));
    lines.push('BEGIN:VEVENT');
    lines.push(`UID:zero-event-${ev.id}@zero2do.app`);
    lines.push(`DTSTAMP:${dtStamp}`);
    if (ev.isAllDay) {
      // Shift +12h before reading UTC date so local-midnight timestamps in UTC+1..+12 or UTC-1..-11 stay on the right calendar date.
      const startYmd = new Date(startMs + 12 * 3600000).toISOString().slice(0, 10);
      const rawEndYmd = new Date(Math.max(endMs, startMs + 86400000) + 12 * 3600000).toISOString().slice(0, 10);
      const startCompact = formatYmdCompact(startYmd);
      let endCompact = formatYmdCompact(rawEndYmd);
      if (endCompact <= startCompact) endCompact = nextYmdCompact(startYmd);
      lines.push(`DTSTART;VALUE=DATE:${startCompact}`);
      lines.push(`DTEND;VALUE=DATE:${endCompact}`);
    } else {
      lines.push(`DTSTART:${formatStamp(startMs)}`);
      lines.push(`DTEND:${formatStamp(Math.max(endMs, startMs + 60000))}`);
    }
    lines.push(`SUMMARY:${escapeIcsText(ev.title || 'ZERO Event')}`);
    if (ev.notes) lines.push(`DESCRIPTION:${escapeIcsText(ev.notes)}`);
    if (ev.location) lines.push(`LOCATION:${escapeIcsText(ev.location)}`);
    if (ev.url) lines.push(`URL:${String(ev.url).trim()}`);
    if (ev.recurrenceRule) lines.push(`RRULE:${String(ev.recurrenceRule).trim()}`);
    if (ev.reminderMinutesBefore != null && String(ev.reminderMinutesBefore).trim() !== '' && Number.isFinite(Number(ev.reminderMinutesBefore))) {
      const mins = Math.max(0, Number(ev.reminderMinutesBefore));
      lines.push('BEGIN:VALARM');
      lines.push('ACTION:DISPLAY');
      lines.push(`DESCRIPTION:${escapeIcsText(ev.title || 'ZERO Event')}`);
      lines.push(`TRIGGER:-PT${mins}M`);
      lines.push('END:VALARM');
    }
    lines.push('END:VEVENT');
  }

  const tasks = Array.isArray(payload.tasks) ? payload.tasks : [];
  for (const task of tasks) {
    if (!task || task.isDeleted || task.isCompleted) continue;
    if (task.dueDate == null && !task.plannedDate) continue;

    lines.push('BEGIN:VEVENT');
    lines.push(`UID:zero-task-${task.id}@zero2do.app`);
    lines.push(`DTSTAMP:${dtStamp}`);

    if (task.plannedDate && Number.isInteger(task.plannedStartMinute)) {
      const [y, m, d] = String(task.plannedDate).split('-').map(Number);
      const mins = Number(task.plannedStartMinute);
      const startMs = Date.UTC(y, m - 1, d, Math.floor(mins / 60), mins % 60, 0);
      const durationMs = Math.max(15, Number(task.estimatedMinutes) || 30) * 60000;
      lines.push(`DTSTART:${formatStamp(startMs, '')}`);
      lines.push(`DTEND:${formatStamp(startMs + durationMs, '')}`);
    } else if (task.dueDate != null && !task.isAllDay) {
      const dueMs = Number(task.dueDate);
      const durationMs = Math.max(15, Number(task.estimatedMinutes) || 30) * 60000;
      lines.push(`DTSTART:${formatStamp(dueMs)}`);
      lines.push(`DTEND:${formatStamp(dueMs + durationMs)}`);
    } else {
      const dayYmd = task.plannedDate || new Date(Number(task.dueDate) + 12 * 3600000).toISOString().slice(0, 10);
      lines.push(`DTSTART;VALUE=DATE:${formatYmdCompact(dayYmd)}`);
      lines.push(`DTEND;VALUE=DATE:${nextYmdCompact(dayYmd)}`);
    }

    lines.push(`SUMMARY:${escapeIcsText(task.title || 'Task')}`);
    const descParts = [];
    if (task.firstStep) descParts.push(`First step: ${task.firstStep}`);
    if (task.assigneeName) descParts.push(`Assignee: @${task.assigneeName}`);
    if (task.description) descParts.push(task.description);
    if (descParts.length) lines.push(`DESCRIPTION:${escapeIcsText(descParts.join('\n\n'))}`);
    const icsPriority = taskIcsPriority(task.priority);
    if (icsPriority > 0) lines.push(`PRIORITY:${icsPriority}`);
    if (task.recurrenceRule) lines.push(`RRULE:${String(task.recurrenceRule).replace(/;X-ZERO-[^;]+/g, '')}`);
    lines.push('END:VEVENT');
  }

  lines.push('END:VCALENDAR');
  return lines.join('\r\n') + '\r\n';
}

export { formatUtcDateFromMs };
