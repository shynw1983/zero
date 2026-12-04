import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {InstallmentTitle,createNextInstallment} from '../src/installments.mjs';
import {newTask,emptyBackup} from '../src/model.mjs';

test('the Android and browser clients use the same four-language examples',()=>{
  const data=readFileSync(new URL('../../app/src/test/resources/installment-titles.tsv',import.meta.url),'utf8');
  for(const line of data.trim().split('\n')){
    const [source,total,next]=line.split('\t'), title=new InstallmentTitle(source);
    assert.equal(title.preview({...title.suggest(),total:Number(total)})?.next,next,source);
  }
});
test('custom roles persist within their project without copying old dates or opening another project',()=>{
  const state={backup:emptyBackup(),prefs:{}}, source=newTask('Shop 77 · 26 · 04',{parentTaskId:'A',dueDate:123,recurrenceRule:'FREQ=YEARLY'});
  const other=newTask('Shop 77 · 27 · 01',{parentTaskId:'B'});
  state.backup.tasks.push(source,other);
  const rule={year:1,period:2,total:4};
  const next=createNextInstallment(state,source,rule);
  assert.equal(next.title,other.title);
  assert.equal(next.parentTaskId,'A');
  assert.equal(next.dueDate,null);
  assert.equal(next.recurrenceRule,null);
  next.isCompleted=true;
  assert.equal(createNextInstallment(state,source,rule).id,next.id);
  assert.equal(state.backup.tasks.length,3);
  const remembered=Object.values(state.prefs.installmentRules)[0];
  assert.equal(new InstallmentTitle(next.title).suggest(remembered).total,4);
  assert.equal(new InstallmentTitle('Shop 78 · 27 · 01').suggest(remembered).total,0);
  assert.throws(()=>createNextInstallment(state,{...source,title:'changed'},rule));
});
test('an ambiguous fraction stays a preview until confirmed and respects its denominator',()=>{
  const title=new InstallmentTitle('Tax 4/4');
  assert.equal(title.labeledPeriod(0),false);
  assert.equal(title.preview({...title.suggest(),total:6}),null);
  assert.equal(title.preview({...title.suggest(),year:1}),null);
});
