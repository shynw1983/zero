export function parseQuickCaptureTokens(raw = '') {
  let title = String(raw || '');
  let isEvent = false;
  const eventPrefix = /^\s*(?:@event\b|日程\s*[:：]|予定\s*[:：]|일정\s*[:：])\s*/i;
  if (eventPrefix.test(title)) {
    isEvent = true;
    title = title.replace(eventPrefix, '');
  }
  let recurrenceRule = null;
  const everyN = /\bevery\s+(\d+)\s+days?\b|每\s*(\d+)\s*天|(\d+)\s*日ごと|(\d+)\s*일마다/i;
  const nMatch = title.match(everyN);
  if (nMatch) {
    const n = Math.max(1, Number(nMatch[1] || nMatch[2] || nMatch[3] || nMatch[4] || 1));
    recurrenceRule = n === 1 ? 'FREQ=DAILY' : `FREQ=DAILY;INTERVAL=${n}`;
    title = title.replace(nMatch[0], ' ');
  } else {
    const phrase = /\b(?:every\s+day|daily|every\s+weekday|weekdays|every\s+week|weekly|every\s+month|monthly|every\s+year|yearly)\b|(?:每天|每日|毎日|매일|每个?工作日|工作日|平日|평일|每周|毎週|매주|每月|毎月|매월|매달|每年|毎年|매년)/i;
    const pMatch = title.match(phrase);
    if (pMatch) {
      const w = pMatch[0].toLowerCase();
      if (w.includes('weekday') || ['工作日','每个工作日','每工作日','平日','평일'].includes(w)) {
        recurrenceRule = 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR';
      } else if (['every day','daily','每天','每日','毎日','매일'].includes(w)) {
        recurrenceRule = 'FREQ=DAILY';
      } else if (['every week','weekly','每周','毎週','매주'].includes(w)) {
        recurrenceRule = 'FREQ=WEEKLY';
      } else if (['every month','monthly','每月','毎月','매월','매달'].includes(w)) {
        recurrenceRule = 'FREQ=MONTHLY';
      } else if (['every year','yearly','每年','毎年','매년'].includes(w)) {
        recurrenceRule = 'FREQ=YEARLY';
      }
      if (recurrenceRule) title = title.replace(pMatch[0], ' ');
    }
  }
  return {
    title: title.replace(/\s+/g, ' ').trim(),
    recurrenceRule,
    isEvent
  };
}
