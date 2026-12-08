export const MAX_UNDO_HISTORY = 10;

const UNDO_TABLES = ['folders', 'tags', 'tasks', 'taskTagCrossRefs', 'calendarEvents', 'taskComments'];

function rowKey(table, row) {
  if (!row) return '';
  if (table === 'taskTagCrossRefs') return `${row.taskId}\u0000${row.tagId}`;
  return String(row.id ?? '');
}

function sameValue(a, b) {
  return JSON.stringify(a) === JSON.stringify(b);
}

export function createUndoPatch(beforeBackup, afterBackup, meta = {}) {
  if (!beforeBackup || !afterBackup) return null;
  const changes = [];
  for (const table of UNDO_TABLES) {
    const beforeRows = beforeBackup[table] ?? [];
    const afterRows = afterBackup[table] ?? [];
    const beforeMap = new Map(beforeRows.map(row => [rowKey(table, row), row]));
    const afterMap = new Map(afterRows.map(row => [rowKey(table, row), row]));
    const keys = new Set([...beforeMap.keys(), ...afterMap.keys()]);
    for (const key of keys) {
      const before = beforeMap.get(key) ?? null;
      const after = afterMap.get(key) ?? null;
      if (!sameValue(before, after)) {
        changes.push({
          table,
          key,
          before: before ? structuredClone(before) : null,
          after: after ? structuredClone(after) : null
        });
      }
    }
  }
  if (!changes.length) return null;
  return { ...meta, changes };
}

export function pushUndoEntry(stack, entry, limit = MAX_UNDO_HISTORY) {
  if (!entry) return stack;
  const next = [...stack, entry];
  while (next.length > limit) next.shift();
  return next;
}

export function applyUndoPatch(currentBackup, patch, now = Date.now()) {
  if (!currentBackup || !patch?.changes?.length) {
    return { applied: false, appliedCount: 0, skippedCount: 0 };
  }
  let appliedCount = 0;
  let skippedCount = 0;
  for (const change of patch.changes) {
    const table = change.table;
    const rows = currentBackup[table] ?? (currentBackup[table] = []);
    const index = rows.findIndex(row => rowKey(table, row) === change.key);
    const current = index >= 0 ? rows[index] : null;
    if (!sameValue(current, change.after)) {
      skippedCount += 1;
      continue;
    }
    if (change.before == null) {
      if (index >= 0) rows.splice(index, 1);
    } else {
      const restored = structuredClone(change.before);
      if (Object.hasOwn(restored, 'updatedAt')) restored.updatedAt = now;
      if (index >= 0) rows[index] = restored;
      else rows.push(restored);
    }
    appliedCount += 1;
  }
  return { applied: appliedCount > 0, appliedCount, skippedCount };
}
