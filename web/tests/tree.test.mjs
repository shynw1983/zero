import test from 'node:test';
import assert from 'node:assert/strict';
import {moveGroup} from '../src/tree.mjs';
test('sidebar subtree moves preserve children, reject cycles and support root promotion',()=>{
  const rows=[{id:'a'},{id:'b',parentId:'a'},{id:'c'},{id:'d'}];
  assert.equal(moveGroup(rows,'a','b','inside'),false);
  assert.equal(moveGroup(rows,'a','c','inside'),true);
  assert.equal(rows[1].parentId,'a');
  assert.equal(rows[2].isExpanded,true);
  assert.equal(moveGroup(rows,'a','d','before'),true);
  assert.equal(rows[0].parentId,null);
  assert.ok(rows[0].sortOrder<rows[3].sortOrder);
  assert.equal(moveGroup(rows,'b',null,'root'),true);
  assert.equal(rows[1].sortOrder,0);
});
