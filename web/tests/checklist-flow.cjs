const assert = require('node:assert/strict');

async function checklistFlow(page, width) {
  await page.setViewportSize({width,height:840});
  await page.evaluate(async()=>{
    const base=document.querySelector('script[type=module]').src;
    const {read,save}=await import(new URL('./store.mjs',base).href);
    const {newTask}=await import(new URL('./model.mjs',base).href);
    const state=await read();
    await save(state.revision,s=>{
      s.prefs.language='ja';
      s.backup.tasks=[newTask('発注',{id:'orders'}),newTask('食材',{id:'order',parentTaskId:'orders',description:'午前中に連絡\r\n- [X] 米 *3袋'})];
    });
  });
  await page.reload();
  await page.locator('.modebar [data-id=all]').click();
  await page.locator('[data-action=task][data-id=order]:visible').first().click();
  const detail=page.locator('form[data-form=detail]:visible'),checks=detail.locator('.checkrow');
  const act=(scope,action)=>scope.locator('[data-action='+action+']').click();
  const dlg=page.locator('dialog[open]'),edit=dlg.locator('[name=value]');
  const add=detail.locator('[name=newCheck]');
  await add.fill('牛すじ *2.5kg\n牛バラ ＊３パック\n袋 30×40cm *2盒');
  await add.press('Enter');
  await checks.nth(3).waitFor();
  assert.equal(await checks.nth(1).locator('.checkamount').innerText(),'2.5 kg');
  assert.equal(await checks.nth(3).locator('.checkline span').innerText(),'袋 30×40cm');
  for(const expected of ['true','false']){
    await checks.nth(1).locator('[data-check]').click();
    await page.waitForFunction(expected=>document.querySelectorAll('.checkrow')[1]?.dataset.done===expected,expected);
    assert.equal(await checks.nth(1).locator('.checkline span').innerText(),'牛すじ');
  }
  await act(checks.nth(1),'checkquantity');
  await edit.fill('invalid'); await dlg.locator('[type=submit]').click();
  assert.equal(await edit.evaluate(el=>el.validity.valid),false);
  await edit.fill('5kg'); await dlg.locator('[type=submit]').click();
  await checks.nth(1).getByRole('button',{name:'5 kg'}).waitFor();
  await act(checks.nth(2),'checkrowmenu');await act(dlg,'checkup');
  await checks.nth(1).getByRole('button',{name:'3 パック'}).waitFor();
  await act(detail,'checkmenu');await act(dlg,'checkhide');
  await page.waitForFunction(()=>document.querySelectorAll('.detailchecks .checkrow').length===3);
  assert.equal(await checks.first().locator('.checkline span').innerText(),'牛バラ');
  // Capture only this isolated page's write, independently of OS clipboard permission prompts.
  await page.evaluate(()=>Object.defineProperty(navigator,'clipboard',{configurable:true,value:{writeText:async value=>{window.testChecklistCopy=value;}}}));
  await act(detail,'checkmenu');await act(dlg,'checkcopy');
  assert.equal(await page.evaluate(()=>window.testChecklistCopy),'牛バラ × 3 パック\n牛すじ × 5 kg\n袋 30×40cm × 2 盒');
  await act(detail,'checkmenu');await act(dlg,'checkreuse');
  await edit.fill('翌日の発注');await dlg.locator('[type=submit]').click();
  await page.waitForFunction(()=>document.querySelector('.detailform input[name=title]')?.value==='翌日の発注');
  assert.equal(await checks.count(),4);
  assert.equal(await detail.locator('[data-check]:checked').count(),0);
  const saved=await page.evaluate(async()=>{
    const {read}=await import(new URL('./store.mjs',document.querySelector('script[type=module]').src).href);
    return (await read()).backup.tasks.filter(t=>t.parentTaskId==='orders').map(t=>[t.title,t.description]);
  });
  assert.deepEqual(saved,[['食材','午前中に連絡\r\n- [X] 米 *3袋\r\n- [ ] 牛バラ ＊３パック\r\n- [ ] 牛すじ *5 kg\r\n- [ ] 袋 30×40cm *2盒'],['翌日の発注','- [ ] 米 *3袋\n- [ ] 牛バラ ＊３パック\n- [ ] 牛すじ *5 kg\n- [ ] 袋 30×40cm *2盒']]);
  await act(checks.first(),'checkquantity');
  await edit.fill('');await dlg.locator('[type=submit]').click();
  await checks.first().locator('.checkamount').waitFor({state:'detached'});
  await act(checks.first(),'checkrowmenu');await act(dlg,'checkquantity');
  await edit.fill('2袋');await dlg.locator('[type=submit]').click();
  await checks.first().getByRole('button',{name:'2 袋'}).waitFor();
  await act(checks.first(),'checkrowmenu');await act(dlg,'checkrename');
  await edit.fill('玄米 *2袋');await dlg.locator('[type=submit]').click();
  await checks.first().getByText('玄米',{exact:true}).waitFor();
  await act(checks.first(),'checkrowmenu');await act(dlg,'checkremove');
  await page.waitForFunction(()=>document.querySelectorAll('.checkrow').length===3);
  await page.reload();
  await page.locator('.modebar [data-id=all]').click();
  await page.locator('[data-action=task][data-id=order]:visible').first().click();
  assert.equal(await checks.count(),4);
  assert.equal(await checks.first().locator('.checkline span').innerText(),'米');
  assert.equal(await checks.first().locator('[data-check]').isChecked(),true);
}
module.exports={checklistFlow};
