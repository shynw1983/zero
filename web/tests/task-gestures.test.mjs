import test from 'node:test';
import assert from 'node:assert/strict';
import {newTask} from '../src/model.mjs';
import {moveTask} from '../src/task-gestures.mjs';

test('moving a task into a native drop slot keeps its descendants and project month',()=>{
  const root=newTask('Project',{id:'root',folderId:'one',projectStartMonth:'2026-11'});
  const child=newTask('Step',{id:'child',folderId:'one',parentTaskId:'root'});
  const target=newTask('Active',{id:'target',folderId:'two'});
  const next=newTask('Last',{id:'next',folderId:'two',parentTaskId:'target'});
  const tasks=[root,child,target,next];
  assert.equal(moveTask(tasks,'root','target','next'),true);
  assert.equal(root.parentTaskId,'target');
  assert.equal(child.parentTaskId,'root');
  assert.equal(child.folderId,'two');
  assert.ok(root.sortOrder<next.sortOrder);
  const before=structuredClone(tasks);
  assert.equal(moveTask(tasks,'target','child',null),false);
  assert.deepEqual(tasks,before);
  assert.equal(moveTask(tasks,'root',null,null),true);
  assert.equal(root.projectStartMonth,'2026-11');
  assert.equal(root.folderId,'two');
});
