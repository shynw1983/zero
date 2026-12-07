import {dateKey, newTask, treeRows} from './model.mjs';

function resetChecklist(description = '') {
  if (!description) return '';
  return String(description)
    .split('\n')
    .map(line => line.replace(/^(\s*[-*]\s+)\[[xX]\](\s+.*)$/, '$1[ ]$2'))
    .join('\n');
}

export function buildTemplateFromSubtree(db, rootId, templateName = '') {
  const root = db.tasks.find(t => t.id === rootId && !t.isDeleted);
  if (!root) return null;
  const subtree = treeRows(db.tasks.filter(t => !t.isDeleted), rootId);
  const refs = new Map(subtree.map((t, i) => [t.id, String(i)]));
  const dueDay = task => task.dueDate == null ? null : dateKey(task.dueDate);
  const anchorKey = root.plannedDate || dueDay(root) ||
    subtree.flatMap(task => [task.plannedDate, dueDay(task)]).filter(Boolean).sort()[0];
  const anchorTime = anchorKey ? Date.parse(anchorKey + 'T00:00:00Z') : null;
  const tagMap = new Map(db.tags.filter(t => !t.isDeleted).map(t => [t.id, t.name]));

  const items = subtree.map(t => {
    const ref = refs.get(t.id);
    const parentRef = t === root ? null : (refs.get(t.parentTaskId) ?? null);
    const dueKey = t.dueDate != null ? dateKey(t.dueDate) : null;
    const dueOffsetDays = anchorTime != null && dueKey
      ? Math.round((Date.parse(dueKey + 'T00:00:00Z') - anchorTime) / 86400000) : null;
    const planOffsetDays = anchorTime != null && t.plannedDate
      ? Math.round((Date.parse(t.plannedDate + 'T00:00:00Z') - anchorTime) / 86400000) : null;
    const tags = db.taskTagCrossRefs
      .filter(r => r.taskId === t.id)
      .map(r => tagMap.get(r.tagId))
      .filter(Boolean);
    return {
      ref,
      parentRef,
      title: t.title,
      description: resetChecklist(t.description),
      priority: t.priority ?? 4,
      firstStep: t.firstStep ?? null,
      estimatedMinutes: t.estimatedMinutes ?? null,
      dueOffsetDays,
      planOffsetDays,
      recurrenceRule: t.recurrenceRule ?? null,
      tags
    };
  });

  const now = Date.now();
  return {
    id: crypto.randomUUID(),
    name: String(templateName || root.title).trim() || root.title,
    description: String(root.description || '').split('\n').find(l => !l.trimStart().startsWith('- ['))?.slice(0, 120) ?? '',
    itemsJson: JSON.stringify(items),
    createdAt: now,
    updatedAt: now,
    isDeleted: false
  };
}

export function instantiateTemplate(db, template, {startDate = dateKey(), folderId = null} = {}) {
  let specs = [];
  try {
    specs = JSON.parse(template?.itemsJson || '[]');
  } catch {
    return null;
  }
  if (!Array.isArray(specs) || !specs.length) return null;
  const now = Date.now();
  const baseDate = new Date((startDate || dateKey()) + 'T00:00:00');
  const idsByRef = new Map();
  for (let i = 0; i < specs.length; i++) {
    const ref = String(specs[i]?.ref ?? i);
    idsByRef.set(ref, crypto.randomUUID());
  }
  let orderBase = db.tasks.reduce((max, t) => Math.max(max, t.sortOrder ?? 0), 0) + 1;
  let rootCreated = null;
  for (let i = 0; i < specs.length; i++) {
    const s = specs[i];
    const title = String(s?.title || '').trim();
    if (!title) continue;
    const ref = String(s.ref ?? i);
    const id = idsByRef.get(ref);
    const parentTaskId = s.parentRef != null ? (idsByRef.get(String(s.parentRef)) ?? null) : null;
    let dueDate = null;
    if (Number.isFinite(s.dueOffsetDays)) {
      const d = new Date(baseDate);
      d.setDate(d.getDate() + s.dueOffsetDays);
      dueDate = +d;
    }
    let plannedDate = null;
    if (Number.isFinite(s.planOffsetDays)) {
      const d = new Date(baseDate);
      d.setDate(d.getDate() + s.planOffsetDays);
      plannedDate = dateKey(d);
    }
    const created = newTask(title, {
      id,
      parentTaskId,
      folderId: folderId || null,
      description: resetChecklist(s.description || ''),
      priority: [1, 2, 3, 4].includes(s.priority) ? s.priority : 4,
      dueDate,
      isAllDay: true,
      plannedDate,
      firstStep: s.firstStep || null,
      estimatedMinutes: Number.isFinite(s.estimatedMinutes) && s.estimatedMinutes > 0 ? s.estimatedMinutes : null,
      recurrenceRule: s.recurrenceRule || null,
      sortOrder: orderBase++,
      createdAt: now,
      updatedAt: now
    });
    db.tasks.push(created);
    if (!rootCreated) rootCreated = created;
    for (const tagName of s.tags ?? []) {
      const clean = String(tagName || '').trim();
      if (!clean) continue;
      let tag = db.tags.find(t => !t.isDeleted && t.name === clean && !t.parentId);
      if (!tag) {
        tag = {id: crypto.randomUUID(), name: clean, parentId: null, sortOrder: db.tags.length, isExpanded: true, isDeleted: false, createdAt: now, updatedAt: now};
        db.tags.push(tag);
      }
      db.taskTagCrossRefs.push({taskId: created.id, tagId: tag.id});
    }
  }
  return rootCreated;
}
