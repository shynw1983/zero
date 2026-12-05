const assert = require('node:assert/strict');
const fs = require('node:fs/promises');

async function eventCalendarFlow(page, width) {
  await page.setViewportSize({width,height:840});
  await page.evaluate(async () => {
    const base=document.querySelector('script[type=module]').src;
    const {read,save}=await import(new URL('./store.mjs',base).href);
    const {newCalendarEvent}=await import(new URL('./model.mjs',base).href);
    const state=await read();
    const start=new Date(); start.setHours(10,0,0,0);
    await save(state.revision,s=>{
      s.backup.calendarEvents=[
        newCalendarEvent('東京で打ち合わせ',{id:'export-event',startMillis:+start,endMillis:+start+3600000,
          recurrenceRule:'FREQ=WEEKLY;COUNT=3',reminderMinutesBefore:10080,location:'東京駅',
          locationLatitude:35.68,locationLongitude:139.76,notes:'地図を持参',url:'https://example.test/meeting'}),
        newCalendarEvent('Other event',{id:'exclude-event',startMillis:+start,endMillis:+start+600000})
      ];
    });
  });
  await page.reload();
  await page.locator('.shell').waitFor();
  await page.keyboard.press('Control+3');
  await page.locator('[data-action=calmode][data-id=day]:visible').first().click();
  await page.locator('[data-action=editevent][data-id=export-event]:visible').first().click();
  const form=page.locator('dialog[open] form[data-form=event]');
  await form.locator('[name=title]').fill('次回の打ち合わせ');
  const transfer=form.locator('details.event-transfer');
  assert.equal(await transfer.getAttribute('open'),null);
  assert.equal(await form.locator('[value=eventics]').isVisible(),false);
  await transfer.locator('summary').click();
  const [download]=await Promise.all([page.waitForEvent('download'),form.locator('[value=eventics]').click()]);
  const file=await fs.readFile(await download.path(),'utf8');
  assert.equal(file.match(/BEGIN:VEVENT/g)?.length,1);
  for(const line of ['SUMMARY:次回の打ち合わせ','UID:event-export-event@zero.todo','RRULE:FREQ=WEEKLY;COUNT=3',
    'LOCATION:東京駅','GEO:35.68;139.76','URL:https://example.test/meeting','TRIGGER:-PT10080M','DTSTART;TZID=Asia/Tokyo:']){
    assert.ok(file.includes(line),line);
  }
  assert.ok(await form.isVisible());
  const rows=await page.evaluate(async()=>{
    const {read}=await import(new URL('./store.mjs',document.querySelector('script[type=module]').src).href);
    return (await read()).backup.calendarEvents.map(e=>[e.title,e.isDeleted]);
  });
  assert.deepEqual(rows,[['東京で打ち合わせ',false],['Other event',false]]);
}
module.exports={eventCalendarFlow};
