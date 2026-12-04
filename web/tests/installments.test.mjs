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

test('an undated installment keeps its tags and pending reminder through backup and another installment', async () => {
  const {validateBackup,resolveInstallmentReminder} = await import('../src/model.mjs');
  const state={backup:emptyBackup(),prefs:{allDayReminderMinutes:510}};
  const source=newTask('FY26 Q4',{priority:2,estimatedMinutes:25,firstStep:'Open bill',placeTriggerOverride:'EXIT',
    dueDate:+new Date(2027,1,1),reminderAt:+new Date(2027,0,18,8,30),isCompleted:true});
  state.backup.tasks.push(source);
  state.backup.tags.push({id:'tax',name:'Tax'},{id:'old',name:'Old',isDeleted:true});
  state.backup.taskTagCrossRefs.push({taskId:source.id,tagId:'tax'},{taskId:source.id,tagId:'old'});
  const rule={year:0,period:1,total:4};
  const next=createNextInstallment(state,source,rule);
  assert.deepEqual([next.priority,next.estimatedMinutes,next.firstStep,next.placeTriggerOverride],[2,25,'Open bill','EXIT']);
  assert.deepEqual([next.dueDate,next.reminderAt,next.isCompleted],[null,null,false]);
  assert.equal(next.installmentReminderRule,'preset:20160:510');
  assert.deepEqual(state.backup.taskTagCrossRefs.filter(r=>r.taskId===next.id).map(r=>r.tagId),['tax']);
  state.backup=validateBackup(JSON.parse(JSON.stringify(state.backup)));
  const following=createNextInstallment(state,next,rule);
  assert.equal(following.installmentReminderRule,next.installmentReminderRule);
  assert.equal(resolveInstallmentReminder(following.installmentReminderRule,+new Date(2027,2,18),true),+new Date(2027,2,4,8,30));
  const restored=state.backup.tasks.find(t=>t.id===next.id);
  restored.reminderDisabled=true;delete restored.installmentReminderRule;
  state.backup.taskTagCrossRefs=state.backup.taskTagCrossRefs.filter(r=>r.taskId!==restored.id);
  assert.equal(createNextInstallment(state,source,rule).reminderDisabled,true);
  assert.equal(state.backup.taskTagCrossRefs.some(r=>r.taskId===restored.id),false);
});

test('custom clocks and timed presets follow the new deadline across clock changes',async()=>{
  const {inheritedReminderRule,resolveInstallmentReminder}=await import('../src/model.mjs');
  const task={dueDate:+new Date(2027,2,16,16,30),reminderAt:+new Date(2027,2,9,16,30),isAllDay:false};
  const preset=inheritedReminderRule(task);
  assert.equal(resolveInstallmentReminder(preset,+new Date(2027,10,9),true),+new Date(2027,10,2,16,30));
  assert.equal(resolveInstallmentReminder(preset,+new Date(2027,10,9,13),false),+new Date(2027,10,2,13));
  const custom=inheritedReminderRule({...task,reminderAt:+new Date(2027,2,14,8,20)});
  assert.equal(resolveInstallmentReminder(custom,+new Date(2027,10,9,12),false),+new Date(2027,10,7,8,20));
  const state={backup:emptyBackup(),prefs:{}}, source=newTask('FY26 Q4',{dueDate:task.dueDate,reminderDisabled:true});
  state.backup.tasks.push(source);
  const off=createNextInstallment(state,source,{year:0,period:1,total:4});
  assert.equal(off.reminderDisabled,true);
  assert.equal(off.installmentReminderRule,null);
});
