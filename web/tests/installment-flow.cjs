const assert = require('node:assert/strict');

async function installmentFlow(page, width) {
  await page.setViewportSize({width,height:840});
  await page.evaluate(async()=>{
    const base=document.querySelector('script[type=module]').src;
    const {read,save}=await import(new URL('./store.mjs',base).href);
    const {newTask}=await import(new URL('./model.mjs',base).href);
    const state=await read();
    await save(state.revision,s=>{
      s.prefs.language='zh';
      s.prefs.allDayReminderMinutes=510;
      s.backup.tags=[{id:'tax-tag',name:'納税'}];
      s.backup.taskTagCrossRefs=[{taskId:'installment-4',tagId:'tax-tag'}];
      s.backup.tasks=[
        newTask('住民税',{id:'tax'}),
        newTask('令和8年度第4期',{id:'installment-4',parentTaskId:'tax',dueDate:new Date(2027,0,31).getTime(),reminderAt:+new Date(2027,0,17,8,30),priority:2,estimatedMinutes:25}),
        newTask('令和8年度第1期',{id:'last-year',parentTaskId:'tax',dueDate:new Date(2026,5,30).getTime(),isCompleted:true}),
        newTask('Store 77 · 26 · 04',{id:'custom-term'}),
        newTask('Tax 4/4',{id:'fraction'})
      ];
    });
  });
  const menu=page.locator('[data-action=installment]:visible');
  const form=page.locator('form[data-form=installment]');
  async function openSource(id='installment-4') {
    await page.reload();
    await page.locator('.modebar [data-id=all]').click();
    await page.locator(`[data-action=task][data-id="${id}"]:visible`).first().click();
    await page.locator('.detailbar [data-action=rowoptions]:visible').click();
  }
  await openSource();
  await page.context().setOffline(true);
  await menu.click();
  assert.ok(await form.locator('[type=submit]').isDisabled());
  await form.locator('[name=total]').fill('4');
  assert.equal(await form.locator('[data-series-preview]').textContent(),'令和9年度第1期');
  assert.match(await form.locator('[data-series-history]').textContent(),/2026/);
  await form.locator('[type=submit]').click();
  await page.waitForFunction(()=>document.querySelector('.detailform input[name=title]')?.value==='令和9年度第1期');
  await page.context().setOffline(false);
  await openSource();
  assert.match(await menu.textContent(),/令和9年度第1期/);
  await menu.click();
  assert.equal(await form.locator('[type=submit]').textContent(),'打开已有任务');
  await form.locator('[type=submit]').click();
  await page.waitForFunction(()=>document.querySelector('.detailform input[name=title]')?.value==='令和9年度第1期');
  const result=await page.evaluate(async()=>{
    const {read}=await import(new URL('./store.mjs',document.querySelector('script[type=module]').src).href);
    return (await read()).backup.tasks.filter(t=>t.title==='令和9年度第1期').map(t=>[t.parentTaskId,t.plannedDate,t.dueDate,t.isCompleted]);
  });
  assert.deepEqual(result,[['tax',null,null,false]]);

  const detail=page.locator('form[data-form=detail]:visible');
  assert.equal(await detail.locator('[name=tagId][value=tax-tag]').isChecked(),true);
  assert.equal(await detail.locator('[name=priority]').inputValue(),'2');
  assert.equal(await detail.locator('[name=estimatedMinutes]').inputValue(),'25');
  assert.match(await detail.locator('[data-reminder-preview]').textContent(),/截止日期/);
  await detail.locator('[data-edit-date=deadline]').click();
  await detail.locator('[name=due]').fill('2027-06-30');
  await detail.locator('.detail-save').click();
  await page.waitForFunction(async()=>{
    const {read}=await import(new URL('./store.mjs',document.querySelector('script[type=module]').src).href);
    const t=(await read()).backup.tasks.find(t=>t.title==='令和9年度第1期');
    return t?.reminderAt===+new Date(2027,5,16,8,30);
  });

  await openSource('custom-term');
  await menu.click();
  await form.locator('[name=year]').selectOption('1');
  await form.locator('[name=period]').selectOption('2');
  await form.locator('[name=total]').fill('4');
  assert.equal(await form.locator('[data-series-preview]').textContent(),'Store 77 · 27 · 01');
  await form.locator('[type=submit]').click();
  await page.waitForFunction(()=>document.querySelector('.detailform input[name=title]')?.value==='Store 77 · 27 · 01');
  await page.locator('.detailbar [data-action=rowoptions]:visible').click();
  assert.match(await menu.textContent(),/Store 77 · 27 · 02/);

  await openSource('fraction');
  await menu.click();
  assert.equal(await form.locator('[name=total]').inputValue(),'4');
  assert.match(await form.locator('[data-series-hint]').textContent(),/斜线/);
  assert.equal(await form.locator('[data-series-preview]').textContent(),'Tax 1/4');
}

module.exports = {installmentFlow};
