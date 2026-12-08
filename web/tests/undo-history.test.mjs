import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MAX_UNDO_HISTORY, createUndoPatch, applyUndoPatch, pushUndoEntry } from '../src/undo.mjs';
import { moveGroup } from '../src/tree.mjs';
import { emptyBackup, newTask } from '../src/model.mjs';

test('undo patch restores folder and tag tree moves without touching unrelated records', () => {
  const before = emptyBackup();
  before.folders.push(
    { id: 'f1', name: 'Work', parentId: null, sortOrder: 0, isExpanded: true, isDeleted: false, createdAt: 1, updatedAt: 1 },
    { id: 'f2', name: 'Personal', parentId: null, sortOrder: 1, isExpanded: true, isDeleted: false, createdAt: 1, updatedAt: 1 }
  );
  before.tags.push(
    { id: 'g1', name: 'Urgent', parentId: null, sortOrder: 0, isExpanded: true, isDeleted: false, createdAt: 1, updatedAt: 1 },
    { id: 'g2', name: 'Home', parentId: null, sortOrder: 1, isExpanded: true, isDeleted: false, createdAt: 1, updatedAt: 1 }
  );
  before.tasks.push(newTask('Concurrent cloud task', { id: 't-cloud', updatedAt: 50 }));

  const afterFolder = structuredClone(before);
  assert.equal(moveGroup(afterFolder.folders, 'f2', 'f1', 'inside'), true);
  const folderPatch = createUndoPatch(before, afterFolder, { key: 'undo_folder_moved', args: ['Personal'] });
  assert.ok(folderPatch);

  // Simulate another collaborator adding/updating an unrelated task after our move
  const current = structuredClone(afterFolder);
  current.tasks[0].title = 'Updated by collaborator';
  current.tasks[0].updatedAt = 999;

  const res = applyUndoPatch(current, folderPatch, 12345);
  assert.equal(res.applied, true);
  assert.equal(current.folders.find(f => f.id === 'f2').parentId, null);
  assert.equal(current.folders.find(f => f.id === 'f2').sortOrder, 1);
  assert.equal(current.folders.find(f => f.id === 'f2').updatedAt, 12345);
  assert.equal(current.tasks[0].title, 'Updated by collaborator');
  assert.equal(current.tasks[0].updatedAt, 999);
});

test('undo patch skips records modified concurrently by sync/collaborators instead of clobbering', () => {
  const before = emptyBackup();
  before.folders.push(
    { id: 'f1', name: 'Work', parentId: null, sortOrder: 0, isExpanded: true, isDeleted: false, createdAt: 1, updatedAt: 1 },
    { id: 'f2', name: 'Personal', parentId: null, sortOrder: 1, isExpanded: true, isDeleted: false, createdAt: 1, updatedAt: 1 }
  );
  const after = structuredClone(before);
  moveGroup(after.folders, 'f2', 'f1', 'inside');
  const patch = createUndoPatch(before, after, { key: 'undo_folder_moved', args: ['Personal'] });

  // Simulate sync modifying f2 externally
  const current = structuredClone(after);
  current.folders.find(f => f.id === 'f2').name = 'Renamed remotely';
  const res = applyUndoPatch(current, patch, 20000);
  assert.equal(current.folders.find(f => f.id === 'f2').name, 'Renamed remotely');
  assert.equal(res.skippedCount > 0, true);
});

test('batch tag and batch move undo stack preserves pre-existing tags and caps at 10 entries', () => {
  const before = emptyBackup();
  before.tasks.push(
    newTask('T1', { id: 't1', folderId: 'f1', updatedAt: 10 }),
    newTask('T2', { id: 't2', folderId: 'f1', updatedAt: 10 })
  );
  before.taskTagCrossRefs.push({ taskId: 't1', tagId: 'tag1' });

  const afterBatchTag = structuredClone(before);
  afterBatchTag.taskTagCrossRefs.push({ taskId: 't2', tagId: 'tag1' });
  const tagPatch = createUndoPatch(before, afterBatchTag, { key: 'undo_batch_tagged', args: [1] });

  const live = structuredClone(afterBatchTag);
  const undoResult = applyUndoPatch(live, tagPatch, 5000);
  assert.equal(undoResult.applied, true);
  assert.deepEqual(live.taskTagCrossRefs, [{ taskId: 't1', tagId: 'tag1' }]);

  let stack = [];
  for (let i = 1; i <= 15; i += 1) {
    stack = pushUndoEntry(stack, { id: String(i), changes: [] });
  }
  assert.equal(stack.length, MAX_UNDO_HISTORY);
  assert.equal(stack[0].id, '6');
  assert.equal(stack[9].id, '15');
});
