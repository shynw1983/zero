const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const { parseArgs } = require('node:util');
const { chromium, webkit } = require('playwright');

const { values } = parseArgs({ options: {
  url: { type: 'string', default: process.env.BASE_URL || 'http://127.0.0.1:4178/' },
  screenshots: { type: 'string' }, browser: { type: 'string', default: process.env.BROWSER || 'chromium' },
  'android-report': { type: 'string' },
} });
const stageSelectors = { monolith: '.exec-monolith', runway: '.exec-runway', atlas: '#atlas-map' };
const accent = {
  light: { slate: '#3b5b82', mono: '#18181b', sage: '#3e6b54', clay: '#a85a3b' },
  dark: { slate: '#7b9cc2', mono: '#e4e4e7', sage: '#7aa38d', clay: '#c98365' },
};
const titles = ['麻辣湯新店舗', '物件情報整理', '不動産屋へメール'];
const refs = [
  { key: 'monolith-390', label: 'MONOLITH 执行页', w: 390, h: 800 },
  { key: 'runway-390', label: 'RUNWAY 执行页', w: 390, h: 800 },
  { key: 'vault-320', label: '手机外屏', w: 320, h: 720 },
  { key: 'vault-700', label: '折叠屏双栏', w: 700, h: 840 },
  { key: 'vault-900', label: '平板三栏', w: 900, h: 800 },
];

function control(scope, name, id) {
  const match = id === undefined ? '' : `[data-id="${id}"]`;
  return scope.locator(`[data-action="${name}"]${match}:visible`).first();
}

async function seed(page) {
  // Each run starts with an empty, disposable browser context. Seed via the
  // app's actual storage transaction to make the comparison reproducible.
  await page.evaluate(async names => {
    const entry = document.querySelector('script[type=module]').src;
    const { read, save } = await import(new URL('./store.mjs', entry).href);
    const { newTask, dateKey } = await import(new URL('./model.mjs', entry).href);
    const original = await read();
    await save(original.revision, state => {
      Object.assign(state.prefs, { language: 'ja', theme: 'dark', accent: 'mono', execution: 'monolith', capacity: 240 });
      state.backup.tasks = names.map((name, i) => newTask(name, {
        id: 'theme-task-' + i, sortOrder: i, plannedDate: dateKey(), estimatedMinutes: null,
        firstStep: i === 0 ? '物件資料を開く' : null,
      }));
      state.backup.tags = [{ id: 'theme-tag', name: '本店', isPlaceTag: true }];
      state.backup.tagPlaces = [{
        id: 'theme-place', tagId: 'theme-tag', label: '本店', latitude: 35.68, longitude: 139.76,
        isEnabled: true, radiusMeters: 150, address: '東京',
      }];
      state.backup.taskTagCrossRefs = [0, 1].map(i => ({ taskId: 'theme-task-' + i, tagId: 'theme-tag' }));
    });
  }, titles);
  await page.reload();
}

async function bounds(locator) {
  if (!await locator.count() || !await locator.isVisible()) return null;
  const r = await locator.boundingBox();
  if (!r || !r.width || !r.height) return null;
  const visible = await locator.evaluate(el => {
    const r = el.getBoundingClientRect();
    const style = getComputedStyle(el);
    return !el.closest('[inert]') && style.visibility !== 'hidden' &&
      r.right > 1 && r.bottom > 1 && r.left < innerWidth && r.top < innerHeight;
  });
  return visible ? r : null;
}

async function assertModeBar(page, atlas = false) {
  const nav = page.locator('.modebar');
  const a = await bounds(control(nav, 'nav', 'now'));
  const b = await bounds(control(nav, 'nav', 'all'));
  assert.ok(a && b, 'Both bottom switcher segments must be on screen');
  const { width, height } = page.viewportSize();
  assert.ok(Math.abs(a.width - b.width) <= 3, 'Workspace switcher segments should have equal width');
  assert.ok(Math.abs(a.y - b.y) <= 2 && b.x >= a.x + a.width - 1, 'Segments must share one row');
  const span = b.x + b.width - a.x;
  assert.ok(span <= (atlas ? 265 : 361), 'The mode switcher exceeds the Android capsule width');
  assert.ok(Math.abs((a.x + b.x + b.width) / 2 - width / 2) <= 3, 'Center the switcher in the viewport');
  const capsule = await bounds(nav);
  const inset = height - capsule.y - capsule.height;
  assert.ok(Math.abs(inset - (atlas ? 10 : 8)) <= 2, `Native bottom capsule inset, measured ${inset}px`);
  assert.ok(a.height >= (atlas ? 34 : 38), 'The switcher segment lost its native control height');
}

async function assertFits(page) {
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), 'Horizontal overflow');
}

async function theme(page, id) {
  await control(page, 'themes').click();
  await control(page, 'settheme', id).click();
  // Selecting the already-active theme keeps the same stage selector while
  // IndexedDB commits the preference and the shell replaces its DOM.
  await page.locator('dialog[open][data-view=themes]').waitFor({ state: 'hidden' });
  await page.locator(`.shell[data-mode=now][data-execution=${id}]`).waitFor();
  await page.locator(stageSelectors[id]).waitFor();
}

async function colorToken(locator, css) {
  return locator.evaluate((el, value) => {
    const probe = document.createElement('span');
    probe.style.color = value;
    el.append(probe);
    const color = getComputedStyle(probe).color;
    probe.remove();
    const ctx = document.createElement('canvas').getContext('2d');
    ctx.fillStyle = color;
    return ctx.fillStyle.toLowerCase();
  }, css);
}

async function assertDarkStage(page) {
  const painted = await page.evaluate(() => {
    for (let p = document.querySelector('.execution-stage'); p; p = p.parentElement) {
      const color = getComputedStyle(p).backgroundColor;
      if (color !== 'rgba(0, 0, 0, 0)' && color !== 'transparent') return color;
    }
  });
  assert.equal(painted, 'rgb(9, 9, 11)', 'MONOLITH and RUNWAY use the native obsidian stage');
}

async function checkThemes(page) {
  for (const id of Object.keys(stageSelectors)) {
    await theme(page, id);
    for (const other of Object.keys(stageSelectors).filter(other => other !== id)) {
      assert.equal(await page.locator(stageSelectors[other] + ':visible').count(), 0, `Themes ${id} and ${other} overlap`);
    }
    if (id === 'monolith') {
      await assertDarkStage(page);
      assert.equal((await page.locator('.mono-title').innerText()).trim(), titles[0]);
      assert.ok((await page.locator('.mono-step').innerText()).includes('物件資料を開く'));
      const title = await bounds(page.locator('.mono-title'));
      assert.ok(title && title.y > 150 && title.y + title.height < 600, 'Center the active title on the focus stage');
    }
    if (id === 'runway') {
      await assertDarkStage(page);
      const rows = page.locator('.runway-row[data-runway-id]');
      assert.equal(await rows.count(), 3, 'RUNWAY should display one block per task');
      for (const [i, name] of titles.entries()) assert.ok((await rows.nth(i).innerText()).includes(name));
      const first = await rows.nth(0).boundingBox(), next = await rows.nth(1).boundingBox();
      assert.ok(next.y >= first.y + first.height - 2, 'RUNWAY task blocks must have distinct vertical positions');
      await page.locator('.runway-reticle').waitFor();
    }
    if (id === 'atlas') {
      assert.equal(await colorToken(page.locator('.execution-stage'), 'var(--accent)'), '#e54300', 'ATLAS uses its execution accent');
      const map = await bounds(page.locator('#atlas-map'));
      assert.ok(map && map.height > 350 && map.width >= 360, 'ATLAS needs a full map stage');
    }
    if (values.screenshots) {
      await page.screenshot({ path: path.join(values.screenshots, 'web-' + id + '-390.png'), animations: 'disabled' });
    }
    if (id === 'monolith') {
      await control(page, 'monoactions', 'theme-task-0').click();
      const sheet = page.locator('dialog[open] form[data-form=execoptions]');
      assert.equal(await sheet.locator('[name=firstStep]').inputValue(), '物件資料を開く');
      await page.keyboard.press('Escape');
    }
    if (id === 'atlas') {
      const card = page.locator('.atlas-card');
      assert.ok((await card.innerText()).includes('本店'));
      const initial = await card.locator('.atlas-task-title').getAttribute('data-id');
      await card.locator('[data-action=atlastask]').last().click();
      const active = await card.locator('.atlas-task-title').getAttribute('data-id');
      assert.notEqual(active, initial);
      assert.equal(await card.locator('.atlas-complete').getAttribute('data-id'), active);
      const selector = await bounds(card.locator('.atlas-selector'));
      const done = await bounds(card.locator('.atlas-complete'));
      assert.ok(selector && done && Math.abs(selector.height - done.height) <= 2, 'ATLAS selectors and completion must align');
    }
    await assertFits(page);
    await assertModeBar(page, id === 'atlas');
  }
}

async function changeWorkspace(page, id) {
  await control(page.locator('.modebar'), 'nav', id).click();
  await page.locator(`.shell[data-mode=${id === 'now' ? 'now' : 'vault'}]`).waitFor();
}

async function checkPalette(page) {
  // Open settings on the full-width VAULT where the sidebar stays visible.
  await page.setViewportSize({ width: 1000, height: 800 });
  await changeWorkspace(page, 'all');
  await control(page, 'settings').click();
  for (const section of ['appearance', 'interaction', 'places', 'ai', 'data']) {
    await control(page, 'settingsPage', section).waitFor();
  }
  await control(page, 'settingsPage', 'appearance').click();
  for (const [surface, tones] of Object.entries(accent)) {
    await control(page, 'preference', 'theme:' + surface).click();
    for (const [key, expected] of Object.entries(tones)) {
      await control(page, 'preference', 'accent:' + key).click();
      await page.waitForFunction(({ surface, key }) =>
        document.documentElement.dataset.theme === surface && document.documentElement.dataset.accent === key, { surface, key });
      for (const locator of [page.locator('.shell'), page.locator('dialog[open]')]) {
        assert.equal(await colorToken(locator, 'var(--accent)'), expected, `${surface} ${key} accent`);
        assert.equal(await colorToken(locator, 'var(--bg)'), surface === 'light' ? '#f7f7f9' : '#09090b');
      }
    }
  }
  await control(page, 'preference', 'theme:light').click();
  // Leave while the preference may still be saving. Its completion must not
  // reopen Appearance or Settings after either back action.
  await page.keyboard.press('Escape');
  await page.locator('dialog[open] [data-settings-page=home]').waitFor();
  await page.keyboard.press('Escape');
  await page.locator('dialog[open]').waitFor({ state: 'hidden' });
  await page.waitForFunction(() => document.documentElement.dataset.theme === 'light');
  await changeWorkspace(page, 'now');
  await theme(page, 'monolith');
  await assertDarkStage(page);
  await theme(page, 'runway');
  await assertDarkStage(page);
}

async function paneTest(page, width, selected) {
  const side = await bounds(page.locator('.side')), list = await bounds(page.locator('.listpane'));
  const detail = await bounds(page.locator('.detailpane'));
  const compact = width < 600, wide = width >= 840;
  assert.equal(!!side, wide || (!compact && !selected), `${width}px tree, selected=${selected}`);
  assert.equal(!!list, !compact || !selected, `${width}px list, selected=${selected}`);
  assert.equal(!!detail, wide || selected, `${width}px detail, selected=${selected}`);
  const panes = [side, list, detail].filter(Boolean);
  for (let i = 1; i < panes.length; i++) {
    const a = panes[i-1], b = panes[i];
    assert.ok(b.x >= a.x + a.width - 2, `${width}px panes overlap horizontally`);
    assert.ok(Math.abs(b.y - a.y) <= 5, `${width}px panes are vertically stacked`);
  }
  if (list) {
    const fonts = await page.locator('.listpane').evaluate(el => {
      const date = getComputedStyle(el.querySelector('.taskbody small'));
      const counter = getComputedStyle(document.querySelector('.modebar small'));
      const root = parseFloat(getComputedStyle(document.documentElement).fontSize);
      return { date: parseFloat(date.fontSize) / root, counter: parseFloat(counter.fontSize) / root,
        dateFont: date.fontFamily, countFont: counter.fontFamily };
    });
    assert.equal(fonts.date, 11 / 16, 'Task dates use Android dateCompact');
    assert.equal(fonts.counter, 11 / 16, 'Switcher badges use Android dateCompact');
    assert.match(fonts.dateFont, /mono|consolas/i);
    assert.match(fonts.countFont, /mono|consolas/i);
  }
  if (side) {
    const nativeWidth = wide ? 268 : Math.min(276, Math.max(240, width * 0.36));
    assert.ok(Math.abs(side.width - nativeWidth) <= 3, `${width}px folder pane width ${side.width}`);
  }
  await assertFits(page);
  await assertModeBar(page);
}

async function checkMonthAgendaMotion(page) {
  await control(page,'calmode','month').click();
  const month=page.locator('.cal-month');
  const days=await month.locator('.cal-day-cell:not(.othermonth)').evaluateAll(cells=>cells.map(cell=>cell.dataset.id));
  const day=id=>month.locator(`.cal-day-cell[data-id="${id}"]`);
  const active=month.locator('.cal-agenda-slot.open > .cal-inline-agenda:not([inert])');
  await page.emulateMedia({reducedMotion:'no-preference'});
  try {
    await day(days[9]).click();
    const slot=month.locator('.cal-agenda-slot.open');
    const heights=await slot.evaluate(el=>{
      const motion=el.getAnimations()[0];
      motion.pause();
      return [0,120,300].map(time=>{
        motion.currentTime=time;
        return el.getBoundingClientRect().height;
      });
    });
    assert.ok(heights[0]<1 && heights[1]>1 && heights[1]<heights[2], `Opening heights ${heights}`);
    const sameWeekDay=await slot.evaluate(el=>el.previousElementSibling.querySelector('.cal-day-cell:not(.active):not(.othermonth)').dataset.id);
    await day(sameWeekDay).click();
    assert.equal(await active.getAttribute('data-day'),sameWeekDay);
    assert.ok(Math.abs((await slot.boundingBox()).height-heights[2])<1);

    // Retarget while the old week is still closing.
    await day(days[20]).dispatchEvent('click');
    await day(days[9]).dispatchEvent('click');
    await month.locator(`.cal-agenda-slot.open > [data-day="${days[9]}"]`).waitFor();
    await month.evaluate(el=>Promise.all(el.getAnimations({subtree:true}).map(a=>a.finished)));
    assert.equal(await month.locator('.cal-inline-agenda').count(),1);
    await active.locator('[data-action=togglecal]').click();
    const closed=await month.locator('.cal-agenda-slot:has([inert])').evaluate(el=>{
      const animation=el.getAnimations()[0];
      animation.pause();
      animation.currentTime=120;
      const middle=el.getBoundingClientRect().height;
      animation.finish();
      return [middle,el.getBoundingClientRect().height];
    });
    assert.ok(closed[0]>0 && closed[0]<heights[2] && closed[1]<1, `Closing heights ${closed}`);
  } finally {
    await page.emulateMedia({reducedMotion:'reduce'});
  }
  await day(days[9]).click();
  assert.equal(await month.locator('.cal-agenda-slot.open').evaluate(el=>el.getAnimations().length),0);
  await day(days[9]).click();
}

async function checkCalendarAndPaneEdges(page) {
  for (const width of [320, 700, 1050]) {
    await page.setViewportSize({ width, height: 800 });
    await changeWorkspace(page, 'now');
    await changeWorkspace(page, 'all');
    await page.keyboard.press('Control+5');
    await page.locator('.vaulthead').waitFor();
    if (width >= 600) {
      const sidebar = await bounds(page.locator('.sidehead'));
      const list = await bounds(page.locator('.vaulthead'));
      assert.ok(sidebar && list, `Both VAULT headers are visible at ${width}px`);
      assert.ok(Math.abs(sidebar.y + sidebar.height - list.y - list.height) <= 1, 'Parallel VAULT toolbar dividers');
    }
    await page.keyboard.press('Control+3');
    if(width!==700) await checkMonthAgendaMotion(page);
    await control(page,'calmode','week').click();
    await control(page,'calstep','1').click();
    await page.evaluate(() => { document.documentElement.style.fontSize = '160%'; });
    const tabs = await page.locator('.cal-tabs button').evaluateAll(items => items.map(el => {
      const {x,y,width,height} = el.getBoundingClientRect(); return {x,y,width,height};
    }));
    const previous = await bounds(control(page,'calstep','-1'));
    const today = await bounds(page.locator('.cal-views [data-action=day]'));
    assert.equal(tabs.length, 3);
    for (const tab of tabs) {
      assert.ok(tab.height >= 44 && tab.width >= 44 && tab.y >= previous.y + previous.height);
      assert.ok(Math.abs(tab.height-tabs[0].height) <= 1 && Math.abs(tab.width-tabs[0].width) <= 1);
      assert.ok(tab.x + tab.width <= today.x + 1);
    }
    const grid = await bounds(page.locator('.calendar'));
    const dock = await bounds(page.locator('.capture-dock .quick-capsule'));
    assert.ok(Math.abs(tabs[0].x - dock.x) <= 2 && Math.abs(grid.x + 16 - dock.x) <= 2);
    await control(page,'calmode','day').click();
    await page.locator('.timeslot').first().waitFor();
    await page.evaluate(() => { document.documentElement.style.fontSize = ''; });
  }
}

async function checkFoldableQuickCapture(page) {
  await page.setViewportSize({ width: 700, height: 460 });
  await changeWorkspace(page, 'now');
  await changeWorkspace(page, 'all');
  await page.keyboard.press('Control+2');
  await control(page,'task','theme-task-0').click();
  const pane=page.locator('.listpane'), quick=pane.locator('.quick-capsule');
  const input=quick.locator('[name=title]');
  await page.evaluate(()=>{document.documentElement.style.fontSize='150%';});
  await input.focus();
  await quick.locator('.quick-date:visible').waitFor();
  assert.equal(await quick.locator('[data-action=quickplan]').first().getAttribute('aria-pressed'),'true');
  const line=await bounds(quick.locator('.quick-line')), list=await bounds(pane.locator('.listcontent'));
  const title=await bounds(input), add=await bounds(quick.locator('.quick-tools')), voice=await bounds(quick.locator('.quick-voice'));
  assert.ok(add.x+add.width<=title.x+1 && title.x+title.width<=voice.x+1);
  assert.ok(list.y+list.height<=line.y+1 && line.height>=44);
  const area=await bounds(pane);
  const cells=await quick.locator('.quick-plans > :visible').evaluateAll(items=>items.map(el=>el.getBoundingClientRect().toJSON()));
  for(const [i,cell] of cells.entries()) {
    assert.ok(cell.x>=line.x && cell.right<=line.x+line.width+1 && cell.y>=line.y+line.height+4);
    assert.ok(cell.width>=44 && cell.height>=44 && cell.bottom<=area.y+area.height);
    assert.ok(cells.slice(0,i).every(other=>cell.top>=other.bottom || cell.left>=other.right));
  }
  const tomorrow=quick.locator('[data-action=quickplan]').nth(1);
  await tomorrow.click();
  assert.equal(await tomorrow.getAttribute('aria-pressed'),'true');
  assert.equal(await input.evaluate(el=>el===document.activeElement),true);
  const picker=quick.locator('[name=quickDate]');
  await picker.fill('2031-05-24');
  await quick.locator('.quick-date.active').waitFor();
  assert.equal(await picker.inputValue(),'2031-05-24');
  assert.equal(await input.evaluate(el=>el===document.activeElement),true);
  await picker.fill('');
  await quick.locator('.quick-date:not(.active)').waitFor();
  assert.equal(await quick.locator('[aria-pressed=true]').count(),0);
  await input.fill('資料を送る');
  assert.ok(await quick.locator('.quick-send').isVisible());
  await input.fill('');
  await page.evaluate(()=>{document.documentElement.style.fontSize='';});
}

async function checkLocalizedQuickShortcuts(page) {
  for (const locale of ['en','zh','ko','ja']) {
    await page.evaluate(async lang => {
      const entry=document.querySelector('script[type=module]').src;
      const {read,save}=await import(new URL('./store.mjs',entry).href);
      const state=await read();
      await save(state.revision,draft=>{draft.prefs.language=lang;});
    },locale);
    await page.reload();
    await changeWorkspace(page,'all');
    const quick=page.locator('.listpane .quick-capsule');
    const input=quick.locator('[name=title]');
    for (const [width,scale] of [[320,1],[340,1],[500,1],[280,1.6]]) {
      await page.setViewportSize({width,height:720});
      await page.evaluate(scale=>{document.documentElement.style.fontSize=scale*100+'%';},scale);
      await input.focus();
      await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
      const plans=quick.locator('.quick-plans');
      const box=await bounds(plans);
      const cells=await plans.locator(':scope > :visible').evaluateAll(items=>items.map(el=>el.getBoundingClientRect().toJSON()));
      const tops=[...new Set(cells.map(r=>r.top))];
      assert.equal(cells.length,6,locale);
      if(width>=320)assert.equal(tops.length,1,`${locale} at ${width}: ${await plans.getAttribute("data-fit")}, ${box.width}px, ${cells.map(r=>Math.round(r.width)+"@"+r.top)}`);
      else assert.ok(tops.length>1);
      for(const top of tops) {
        const row=cells.filter(r=>r.top===top);
        assert.ok(Math.abs(row[0].left-box.x)<1 && Math.abs(row.at(-1).right-box.x-box.width)<1);
        assert.ok(row.every(r=>r.width>=44 && r.height>=44));
        assert.ok(row.slice(1).every((r,i)=>row[i].right<r.left));
      }
      if(width===500)assert.ok(await plans.locator('[data-action=continuous] span').isVisible());
    }
    await page.evaluate(()=>{document.documentElement.style.fontSize='';});
    await page.setViewportSize({width:340,height:720});
    const title='Quick '+locale;
    await input.fill(title+' !2');
    await quick.locator('[data-action=quicktoken][data-id="/"]').click();
    await quick.locator('[data-action=quicktoken][data-id="!1"]').click();
    assert.equal(await input.inputValue(),title+' !1 /');
    assert.ok(await quick.locator('.quick-analysis').isVisible());
    assert.equal(await input.evaluate(el=>el===document.activeElement),true);
    const toggle=quick.locator('[data-action=continuous]');
    const previous=await toggle.getAttribute('aria-pressed');
    await toggle.click();
    await quick.locator(`[data-action=continuous][aria-pressed="${previous==='false'}"]`).waitFor();
    await input.fill((await input.inputValue())+'Office');
    await quick.locator('[data-action=quickplan]').nth(1).click();
    const planned=await quick.locator('[name=quickDate]').inputValue();
    await quick.locator('.quick-send').click();
    await page.waitForFunction(async ({title,planned})=>{
      const entry=document.querySelector('script[type=module]').src;
      const {read}=await import(new URL('./store.mjs',entry).href);
      const {backup}=await read();
      const task=backup.tasks.find(t=>t.title===title);
      return task?.priority===1 && task.plannedDate===planned &&
        backup.folders.some(f=>f.id===task.folderId && f.name==='Office');
    },{title,planned});
  }
}

async function checkPanes(page) {
  for (const width of [320, 599, 600, 700, 839, 840, 900]) {
    await page.setViewportSize({ width, height: 800 });
    await changeWorkspace(page, 'now');
    await changeWorkspace(page, 'all');
    await paneTest(page, width, false);
    await control(page, 'task', 'theme-task-0').click();
    await page.locator('.detailpane form[data-form=detail]').waitFor();
    await paneTest(page, width, true);
  }
}

async function captureVault(page) {
  await page.evaluate(async () => {
    const src = document.querySelector('script[type=module]').src;
    const { read, save } = await import(new URL('./store.mjs', src).href);
    const original = await read();
    await save(original.revision, state => {
      Object.assign(state.prefs, { theme: 'light', accent: 'slate' });
      state.backup.folders = [{ id: 'native-folder', name: '新店舗', isExpanded: true }];
      state.backup.tags = [];
      state.backup.tagPlaces = [];
      state.backup.taskTagCrossRefs = [];
      for (const t of state.backup.tasks) Object.assign(t, {
        folderId: 'native-folder', parentTaskId: null, plannedDate: null, firstStep: null,
      });
      Object.assign(state.backup.tasks[1], {
        parentTaskId: 'theme-task-0', plannedDate: '2026-11-29', description: '- [ ] 物件資料を確認',
      });
    });
  });
  await page.reload();
  for (const ref of refs.filter(r => r.key.startsWith('vault-'))) {
    await page.setViewportSize({ width: ref.w, height: ref.h });
    // Match the Android report's 160% text-size case on the 320px outer display.
    await page.evaluate(size => { document.documentElement.style.fontSize = size; }, ref.w === 320 ? '160%' : '');
    await changeWorkspace(page, 'all');
    if (!await bounds(page.locator('.side'))) await control(page, 'drawer').click();
    await control(page, 'scope', 'folder:native-folder').click();
    if (ref.w >= 600) await control(page, 'task', 'theme-task-1').click();
    await assertFits(page);
    await page.screenshot({ path: path.join(values.screenshots, 'web-' + ref.key + '.png'), animations: 'disabled' });
    if (ref.w === 320) {
      await control(page, 'task', 'theme-task-1').click();
      await page.locator('form[data-form=detail]').waitFor();
      await assertFits(page);
      await page.screenshot({ path: path.join(values.screenshots, 'web-vault-320-detail.png'), animations: 'disabled' });
    }
    await changeWorkspace(page, 'now');
  }
}

async function writeComparison() {
  const destination = values.screenshots;
  const report = values['android-report'] ?? path.resolve(__dirname, '../../outputs/design-review-v2.23.0/ZERO-界面对照.html');
  let reference;
  try { reference = await fs.readFile(report, 'utf8'); }
  catch (error) {
    if (error.code !== 'ENOENT' || values['android-report']) throw error;
    return; // Android render evidence is a local review artifact.
  }
  for (const {key, label} of refs) {
    const image = (reference.match(/<img\b[^>]*>/g) || []).find(tag => tag.includes('alt="' + label + ' · v2.23.0"'));
    const bytes = image?.match(/src="data:image\/png;base64,([^"]+)"/)?.[1];
    assert.ok(bytes, 'Missing original Android render for ' + label);
    await fs.writeFile(path.join(destination, 'android-' + key + '.png'), Buffer.from(bytes, 'base64'));
  }
  async function picture(filename, label, w, h) {
    const png = await fs.readFile(path.join(destination, filename));
    return `<figure><figcaption>${label}</figcaption><img width="${w}" height="${h}" src="data:image/png;base64,${png.toString('base64')}" alt="${label}"></figure>`;
  }
  const cards = [];
  for (const {key, label, w, h} of refs) {
    const android = await picture('android-' + key + '.png', 'Android v2.23.0 · Compose', w, h);
    const web = await picture('web-' + key + '.png', 'Web App · ' + values.browser, w, h);
    cards.push(`<section><h2>${label}</h2><p>${w} × ${h}${w === 320 ? ' · 160% 字号' : ''}</p><div>${android}${web}</div></section>`);
  }
  const detail = await picture('web-vault-320-detail.png', 'Web App · 手机外屏选中「物件情報整理」', 320, 720);
  const atlas = await picture('web-atlas-390.png', 'Web App · ATLAS 地点任务与底部操作', 390, 800);
  cards.push(`<section><h2>网页实测补图</h2><p>ATLAS 图使用离线场景核对地图工具和地点卡布局。</p><div>${detail}${atlas}</div></section>`);
  await fs.writeFile(path.join(destination, 'index.html'), `<!doctype html><html lang="zh"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>ZERO 原生与网页实测对照</title><style>html{font:16px system-ui;color:#eee;background:#19191c}main{max-width:1200px;margin:auto;padding:16px}section{margin:40px 0}section>div{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}figure{margin:0}figcaption{padding:8px 0}img{max-width:100%;height:auto}@media(max-width:560px){section>div{grid-template-columns:1fr}}</style><main><h1>ZERO 原生与网页实测对照</h1><p>使用同一组日语任务。执行页使用黑白强调色，整理库使用浅色和石板蓝。Android 图取自项目 v2.23.0 Compose 渲染记录，网页图取自实际浏览器。</p>${cards.join('')}</main></html>`);

}

async function main() {
  assert.ok(['chromium','webkit'].includes(values.browser));
  if (values.screenshots) await fs.mkdir(values.screenshots, { recursive: true });
  const engine = values.browser === 'webkit' ? webkit : chromium;
  const browser = await engine.launch({ executablePath: values.browser === 'chromium' ? process.env.CHROME_PATH : undefined });
  try {
    const page = await browser.newPage({ viewport: { width: 390, height: 800 }, locale: 'ja-JP',
      timezoneId: 'Asia/Tokyo', colorScheme: 'dark', deviceScaleFactor: 1, reducedMotion: 'reduce', serviceWorkers: 'block' });
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    // Keep map-provider traffic out of the browser layout test.
    const origin = new URL(values.url).origin;
    await page.route('**/*', route => new URL(route.request().url()).origin === origin ? route.continue() : route.abort());
    await page.addInitScript(expectedOrigin=>{
      if(window!==window.top || location.origin!==expectedOrigin)return;
      // This signed-in layout fixture has no remote workspace.
      const fetch=window.fetch.bind(window);
      window.fetch=(input,init)=>{
        if(init?.method==='POST' && new URL(input.url??input,location.href).pathname==='/rest/v1/rpc/zero_sync')
          return Promise.resolve(Response.json({versions:{},invitations:[]}));
        return fetch(input,init);
      };
      sessionStorage.setItem('zero-pilot-session',JSON.stringify({
        id:'theme-fixture',email:'theme@example.test',nickname:'Robin',token:'fixture',expires:Date.now()+3600000
      }));
    },origin);
    await page.goto(values.url);
    await page.locator('.shell').waitFor();
    await seed(page);
    await page.locator('.shell[data-mode=now]').waitFor();
    await checkThemes(page);
    await checkPalette(page);
    await checkPanes(page);
    await checkCalendarAndPaneEdges(page);
    await checkFoldableQuickCapture(page);
    await checkLocalizedQuickShortcuts(page);
    if (values.screenshots) { await captureVault(page); await writeComparison(); }
    await require('./installment-flow.cjs').installmentFlow(page, values.browser === 'webkit' ? 390 : 1024);
    await require('./checklist-flow.cjs').checklistFlow(page, values.browser === 'webkit' ? 390 : 1024);
    await require('./event-calendar-flow.cjs').eventCalendarFlow(page, values.browser === 'webkit' ? 390 : 1024);
    assert.deepEqual(errors, []);
    console.log('Verified all three NOW stages, eight color palettes and seven VAULT widths.');
  } finally { await browser.close(); }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
