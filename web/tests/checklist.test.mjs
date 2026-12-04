import test from 'node:test';
import assert from 'node:assert/strict';
import {appendChecklistRows, checklist, checklistLabel, editChecklistRow, freshChecklist, uncheckedText} from '../src/checklist.mjs';

test('quantity suffixes round trip in four languages and preserve product dimensions', () => {
  for (const [text, name, quantity] of [
    ['牛すじ *2.5kg','牛すじ','2.5 kg'], ['牛バラ ＊３パック','牛バラ','3 パック'],
    ['Model 12 *2','Model 12','2'], ['Milk*2L','Milk','2 L'], ['양말 × ３켤레','양말','3 켤레'], ['保鲜袋 30×40cm *2盒','保鲜袋 30×40cm','2 盒']
  ]) {
    assert.deepEqual(checklistLabel(text),{name,quantity});
    const copied=uncheckedText([{label:text,done:false}]);
    assert.deepEqual(checklistLabel(copied),{name,quantity});
  }
  for (const name of ['袋 30×40cm','袋 30 × 40cm','USB 3.0','https://example.org/p*2','Milk *many']) {
    assert.deepEqual(checklistLabel(name),{name,quantity:null});
  }
});

test('batch entry, reordering, quantity edits and reuse preserve existing Markdown', () => {
  const note='Intro\r\n  + [X] Milk *2L\r\nmemo\r\n~~~md\r\n- [ ] example';
  const added=appendChecklistRows(note,'- [x] 牛すじ *2kg\n\n豚バラ ×500g');
  const items=checklist(added);
  assert.deepEqual(items.map(r=>r.done),[true,false,false]);
  assert.equal(uncheckedText(items),'牛すじ × 2 kg\n豚バラ × 500 g');
  assert.equal(freshChecklist(items),'- [ ] Milk *2L\n- [ ] 牛すじ *2kg\n- [ ] 豚バラ ×500g');
  assert.equal(editChecklistRow(added,items[0],'down'), 'Intro\r\n- [ ] 牛すじ *2kg\r\nmemo\r\n  + [X] Milk *2L\r\n- [ ] 豚バラ ×500g\r\n~~~md\r\n- [ ] example');
  assert.equal(editChecklistRow(added,items[0],'rename','Milk *3L'), added.replace('Milk *2L','Milk *3L'));
  assert.equal(editChecklistRow(added,items[0],'toggle'), added.replace('  + [X]','  + [ ]'));
  assert.equal(editChecklistRow(added,items[1],'remove'), added.replace('- [ ] 牛すじ *2kg\r\n',''));
  assert.throws(()=>editChecklistRow(note.replace('Milk','Soy milk'),items[0],'remove'),/web_conflict/);
});
