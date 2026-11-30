import test from 'node:test';
import assert from 'node:assert/strict';
import {newTask,repairLegacySubtaskFolders} from '../src/model.mjs';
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

test('All reorders across folders and promotes a branch without changing its folder',()=>{
  const project=newTask('project',{id:'project',folderId:'shop',sortOrder:0});
  const other=newTask('other',{id:'other',folderId:'elsewhere',sortOrder:1});
  const child=newTask('child',{id:'child',folderId:'shop',parentTaskId:'project'});
  const tasks=[project,other,child];
  assert.ok(moveTask(tasks,'other',null,'project'));
  assert.equal(other.folderId,'elsewhere');
  assert.ok(other.sortOrder<project.sortOrder);
  assert.ok(moveTask(tasks,'child',null,'other'));
  assert.equal(child.folderId,'shop');
  assert.equal(child.parentTaskId,null);
  assert.ok(child.sortOrder<other.sortOrder);
});

test('opening a legacy workspace fills missing folders once and respects explicit folders',()=>{
  const rows=[
    ['root',null,'shop'],['unfiled','root',null],['leaf','unfiled',null],
    ['explicit','root','archive'],['deep','explicit',null],['inbox',null,null],
  ].map(([id,parentTaskId,folderId])=>newTask(id,{id,parentTaskId,folderId}));
  const state={backup:{tasks:[],folders:[{id:'shop'},{id:'archive'}]}};
  assert.equal(repairLegacySubtaskFolders(state),false);
  state.backup.tasks=rows;
  assert.ok(repairLegacySubtaskFolders(state));
  assert.deepEqual(rows.map(t=>t.folderId),['shop','shop','shop','archive','archive',null]);
  rows[1].folderId=null;
  assert.equal(repairLegacySubtaskFolders(state),false);
  assert.equal(rows[1].folderId,null);
});
