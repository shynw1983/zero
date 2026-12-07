const assert = require('node:assert/strict');
const http = require('node:http');
const { existsSync } = require('node:fs');
const { chromium, webkit, devices } = require('playwright');

const origin = new URL(process.env.BASE_URL || 'http://127.0.0.1:4178/').origin;
const target = process.env.BROWSER || process.argv[2] || 'auto';

// WebKit's automated offline mode can interrupt main-frame navigation before a
// service worker receives it. Dropping the origin connection exercises its cache.
async function disconnectableOrigin(currentHash) {
  let online = true;
  const previousHash = '0000000000000000';
  let previousRelease = Boolean(currentHash);
  const server = http.createServer(async (req, res) => {
    if (!online) return req.socket.destroy();
    try {
      const url = new URL(req.url, origin);
      if (url.origin !== origin || req.method !== 'GET') {
        res.writeHead(404).end();
        return;
      }
      if (currentHash) url.pathname = url.pathname.replace('/assets/' + previousHash + '/', '/assets/' + currentHash + '/');
      const response = await fetch(url, { redirect: 'error' });
      const headers = {};
      for (const name of ['content-type', 'content-security-policy', 'cache-control']) {
        if (response.headers.has(name)) headers[name] = response.headers.get(name);
      }
      if (previousRelease && ['/', '/sw.js', '/web-release.json'].includes(url.pathname)) {
        res.writeHead(response.status, headers).end((await response.text()).replaceAll(currentHash, previousHash));
      } else res.writeHead(response.status, headers).end(Buffer.from(await response.arrayBuffer()));
    } catch (err) {
      console.warn('Browser test proxy could not fetch', req.url, err.cause?.code ?? err.message);
      res.writeHead(502).end();
    }
  });
  await new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', resolve);
  });
  return {
    url: 'http://127.0.0.1:' + server.address().port,
    disconnect() { online = false; server.closeAllConnections(); },
    publishUpdate() { online = true; previousRelease = false; },
    close() { return new Promise(resolve => server.close(resolve)); },
  };
}

function control(page, action, id) {
  const identifier = id === undefined ? '' : `[data-id="${id}"]`;
  return page.locator(`[data-action="${action}"]${identifier}:visible`).first();
}

async function assertFits(page) {
  const fits = await page.evaluate(() =>
    document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1);
  assert.ok(fits, 'The document overflowed the viewport horizontally');
}

// Observe persisted data after interacting with the UI. The generated asset path
// comes from the page, so this works across releases and cached offline shells.
async function storedTask(page, title, expected = {}) {
  const handle = await page.waitForFunction(async ({ title, expected }) => {
    const entry = document.querySelector('script[type="module"][src]').src;
    const { read } = await import(new URL('./store.mjs', entry).href);
    const task = (await read()).backup.tasks.find(item => item.title === title);
    return task && Object.entries(expected).every(([key, value]) => task[key] === value) && task.id;
  }, { title, expected });
  try { return await handle.jsonValue(); } finally { await handle.dispose(); }
}

async function submit(form) {
  await form.locator('button[type=submit]').click();
}

async function focusTimer(page, id) {
  await control(page, 'monoactions', id).click();
  await control(page, 'focus', id).click();
  const start = page.locator('dialog[open] form[data-form="startfocus"]');
  await control(page.locator('dialog[open]'), 'focusmode', 'STOPWATCH').click();
  await submit(start);
  await control(page.locator('dialog[open]'), 'pausefocus').click();
  await control(page.locator('dialog[open]'), 'finishfocus').click();
  await page.locator('dialog[open]').waitFor({ state: 'hidden' });
}

async function checkNarrowTriage(page) {
  const originalSize = page.viewportSize();
  await page.setViewportSize({width:320,height:720});
  await control(page, 'listmenu').click();
  await control(page.locator('dialog[open]'), 'triage').click();
  const deck = page.locator('.triage-screen');
  await deck.waitFor();
  await page.evaluate(() => { document.documentElement.style.fontSize = '160%'; });
  const actions = await deck.locator('.triage-bottom button').evaluateAll(nodes => nodes.map(el => {
    const {width,height,top} = el.getBoundingClientRect();
    return {width,height,top,fits:el.scrollWidth <= el.clientWidth + 1};
  }));
  assert.equal(actions.length, 3);
  for (const action of actions) {
    assert.ok(action.fits && action.height >= 54 && action.top === actions[0].top);
    assert.ok(Math.abs(action.width-actions[0].width) <= 1 && action.height === actions[0].height);
  }
  await control(deck, 'close').click();
  await page.evaluate(() => { document.documentElement.style.fontSize = ''; });
  await page.setViewportSize(originalSize);
}

async function hold(page, button, milliseconds) {
  await button.scrollIntoViewIfNeeded();
  const rect = await button.boundingBox();
  assert.ok(rect, 'The complete control must be visible');
  await page.mouse.move(rect.x + rect.width / 2, rect.y + rect.height / 2);
  await page.mouse.down();
  await page.waitForTimeout(milliseconds);
  await page.mouse.up();
}

async function checkPlanner(page) {
  await page.keyboard.press('Control+4');
  const quadrant=control(page,'prioritycapture','2');
  await quadrant.click();
  const create=page.locator('dialog[open] form[data-form=capture]');
  await create.locator('input[name=title]').fill('Check priority board');
  await submit(create);
  await storedTask(page,'Check priority board',{priority:2});
  await page.keyboard.press('Control+3');
  await control(page,'calmode','day').click();
  await control(page,'slotaction','10:00').click();
  await control(page.getByRole('dialog'),'schedule','10:00').click();
  const schedule=page.locator('dialog[open] form[data-form=schedule]');
  await schedule.locator('select[name=taskId]').selectOption({label:'Check priority board'});
  await submit(schedule);
  await storedTask(page,'Check priority board',{plannedStartMinute:600});
  await page.locator('.timeslot .cal-entry').filter({hasText:'Check priority board'}).waitFor();
  await page.locator('.timeslot .cal-entry-row').filter({hasText:'Check priority board'}).locator('[data-action=shiftplan][data-id$=":30"]').click();
  await storedTask(page,'Check priority board',{plannedStartMinute:630});
  await page.keyboard.press('Control+5');
  const quick=page.locator('.listpane [data-form=quick]');
  await quick.locator('input[name=title]').fill('From native capsule');
  await quick.locator('[data-action=quickplan]').first().click();
  await quick.locator('.quick-send').click();
  await storedTask(page,'From native capsule');
}
async function signedInFixture(context, {stubSync = true} = {}) {
  await context.addInitScript(stubSync => {
    if(window!==window.top || !/^https?:$/.test(location.protocol))return;
    sessionStorage.setItem('zero-pilot-session',JSON.stringify({
      id:'layout-fixture', nickname:'Robin', email:'fixture@example.test', token:'fixture', expires:Date.now()+3600000,
    }));
    // WebKit can bypass Playwright routing after the offline worker takes control.
    const fetch=window.fetch.bind(window);
    window.fetch=(input,init)=>{
      const path=new URL(input.url??input,location.href).pathname;
      if(init?.method==='POST'){
        if(stubSync && path==='/rest/v1/rpc/zero_sync')return Promise.resolve(Response.json({versions:{},invitations:[]}));
        if(path==='/rest/v1/rpc/zero_task_sharing')return Promise.resolve(Response.json({owner:'Robin',canManage:true,entries:[]}));
      }
      return fetch(input,init);
    };
  }, stubSync);
}

async function checkUpgradeSync(browser, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {viewport: {width: 1280, height: 900}}),
    locale: 'en-US', serviceWorkers: 'block',
  });
  try {
    await signedInFixture(context, {stubSync: false});
    const records = new Map();
    let online = false;
    await context.route('**/rest/v1/rpc/zero_sync', route => {
      if (!online) return route.abort('internetdisconnected');
      const {changes} = route.request().postDataJSON();
      for (const {kind, id, after} of changes) records.set(id, {kind, id, body: after});
      return route.fulfill({json: {
        versions: {fixture: records.size}, ...(changes.length ? {rows: [...records.values()]} : {}),
      }});
    });
    const page = await context.newPage();
    await page.goto(origin);
    await page.locator('.shell').waitFor();
    await page.evaluate(async () => {
      const entry = document.querySelector('script[type=module][src]').src;
      const {read, save} = await import(new URL('./store.mjs', entry));
      const {newTask} = await import(new URL('./model.mjs', entry));
      await save((await read()).revision, state => {
        state.backup.schemaVersion = 7;
        delete state.backup.calendarEvents;
        state.backup.tasks = [newTask('Before', {id: 'upgrade-task'})];
        state.cloud = {versions: {}, local: structuredClone(state.backup), rows: [
          {kind: 'tasks', id: 'upgrade-task', body: structuredClone(state.backup.tasks[0])},
        ]};
        state.backup.tasks[0].title = 'Offline edit';
      });
    });
    await page.reload();
    await page.locator('.shell').waitFor();
    await page.evaluate(async () => {
      const entry = document.querySelector('script[type=module][src]').src;
      const {read, save} = await import(new URL('./store.mjs', entry));
      const {newCalendarEvent} = await import(new URL('./model.mjs', entry));
      const state = await read();
      await save(state.revision, s => {
        s.backup.calendarEvents.push(newCalendarEvent('New event', {id: 'upgrade-event'}));
      });
    });
    await control(page, 'settings').click();
    await control(page.getByRole('dialog'), 'settingsPage', 'account').click();
    online = true;
    await control(page.getByRole('dialog'), 'cloudSync').click();
    await page.getByRole('dialog').getByText(/Up to date ·|Live · Synced/).waitFor();
    await page.waitForFunction(async () => {
      const entry = document.querySelector('script[type=module][src]').src;
      const {read} = await import(new URL('./store.mjs', entry));
      const {changesSince} = await import(new URL('./cloud-sync.mjs', entry));
      const {backup, cloud} = await read();
      return cloud?.versions.fixture === 2 && backup.tasks[0]?.title === 'Offline edit' &&
        backup.calendarEvents[0]?.title === 'New event' && changesSince(backup, cloud).length === 0;
    });
    console.log('Verified v7 workspace sync upgrade on ' + (mobile ? 'phone' : 'desktop'));
  } finally { await context.close(); }
}

async function checkForceUpdate(browser, mobile) {
  const {entry} = await (await fetch(origin + '/web-release.json')).json();
  const proxy = await disconnectableOrigin(entry.split('/')[2]);
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {viewport:{width:1280,height:900}}), locale:'en-US',
  });
  try {
    await context.addInitScript(() => {
      const fetch = window.fetch.bind(window);
      window.fetch = (input, init) => new URL(input.url ?? input, location.href).pathname === '/rest/v1/rpc/zero_sync'
        ? Promise.resolve(Response.json({rows:[{kind:'futureCollection', body:{}}]}))
        : fetch(input, init);
    });
    const page = await context.newPage();
    await page.goto(proxy.url);
    // Let the first visit finish installing its offline cache before navigating.
    await page.waitForFunction(async () => (await navigator.serviceWorker.getRegistration())?.active?.state === 'activated');
    await page.evaluate(() => {
      localStorage.setItem('zero-pilot-session', JSON.stringify({
        id:'update-fixture', nickname:'Robin', email:'fixture@example.test', token:'fixture', expires:Date.now()+3600000,
      }));
    });
    await page.reload();
    await control(page, 'capturetools').click();
    await control(page.locator('[data-form=quick]'), 'capture').click();
    const form = page.locator('dialog[open] form[data-form=capture]');
    const title = 'Pending before update';
    await form.locator('input[name=title]').fill(title);
    await submit(form);
    const id = await storedTask(page, title);
    await page.waitForFunction(() => !!navigator.serviceWorker.controller);
    await control(page, 'settings').click();
    await control(page, 'forceUpdate').click();
    await page.getByText('You’re using the latest web version.').waitFor();
    await control(page, 'settingsPage', 'account').click();
    await page.locator('[data-cloud-status]').getByText(/can’t read the synced data/).waitFor();
    proxy.disconnect();
    await control(page, 'forceUpdate').click();
    await page.getByText(/Couldn’t update/).waitFor();
    proxy.publishUpdate();
    await control(page, 'forceUpdate').click();
    await page.waitForFunction(entry => document.querySelector('script[type=module]').getAttribute('src') === entry, entry);
    await page.locator('.shell').waitFor();
    assert.equal(await storedTask(page, title), id);
    await control(page, 'settings').click();
    await control(page, 'settingsPage', 'account').click();
    await page.getByRole('heading', {name:'Robin'}).waitFor();
    console.log('Verified manual web update, retry, session and pending edit on ' + (mobile ? 'phone' : 'desktop'));
  } finally {
    await context.close();
    await proxy.close();
  }
}

async function checkEntry(browser,mobile) {
  const context=await browser.newContext({...mobile?devices['iPhone 13']:{viewport:{width:1280,height:900}},locale:'en-US',serviceWorkers:'block'});
  const requests=[];
  let nickname=null;
  await context.route('**/auth/v1/**',route=>{
    const path=new URL(route.request().url()).pathname;
    requests.push({path,data:route.request().postDataJSON()});
    const data=path.endsWith('/verify')?{user:{id:'reg',email:'new@example.test'},access_token:'fixture',refresh_token:'fixture',expires_in:3600}:{};
    return route.fulfill({json:data});
  });
  await context.route('**/rest/v1/rpc/zero_*',route=>{
    const op=route.request().url().split('/').pop();
    if(op==='zero_register_profile'){
      const chosen=route.request().postDataJSON().nickname;
      if(chosen==='Taken')return route.fulfill({status:400,json:{message:'zero_nickname_taken'}});
      nickname=chosen;return route.fulfill({json:nickname});
    }
    return route.fulfill({json:op==='zero_profile'?{nickname}:{versions:{},invitations:[]}});
  });
  try {
    const page=await context.newPage();
    await page.goto(origin+'/login/');
    await page.getByRole('heading',{name:'Sign in to ZERO'}).waitFor();
    assert.equal(await page.locator('.shell').count(),0);
    await page.keyboard.press('Escape');
    await assertFits(page);
    if(process.env.ZERO_ENTRY_SCREENSHOTS)await page.screenshot({path:process.env.ZERO_ENTRY_SCREENSHOTS+'/'+(mobile?'mobile':'desktop')+'.png'});
    await page.locator('[data-entry=register]').click();
    await page.getByLabel('Email address').fill('new@example.test');
    await page.getByLabel('Nickname',{exact:true}).fill('Taken');
    await submit(page.locator('form'));
    await page.getByLabel('6-digit code').fill('123456');
    await submit(page.locator('form'));
    await page.getByText('This nickname is in use. Choose another.',{exact:true}).waitFor();
    assert.equal(await page.locator('.shell').count(),0);
    await page.getByLabel('Nickname',{exact:true}).fill('Robin');
    await submit(page.locator('form'));
    await page.locator('.shell').waitFor();
    const persisted = await page.evaluate(() => JSON.parse(localStorage.getItem('zero-pilot-session') ?? 'null')?.nickname);
    assert.equal(persisted, 'Robin');
    const reopened = await context.newPage();
    await reopened.goto(origin + '/');
    await reopened.locator('.shell').waitFor();
    await reopened.close();
    await control(page,'settings').click();
    await control(page.getByRole('dialog'),'settingsPage','account').click();
    await page.getByText('Robin',{exact:true}).waitFor();
    await control(page.getByRole('dialog'),'cloudLogout').click();
    await page.getByRole('heading',{name:'Sign in to ZERO'}).waitFor();
    await page.getByLabel('Email address').fill('new@example.test');
    await submit(page.locator('form'));
    await page.getByLabel('6-digit code').fill('123456');
    await submit(page.locator('form'));
    await page.locator('.shell').waitFor();
    assert.deepEqual(requests.filter(r=>r.path.endsWith('/otp')).map(r=>r.data.create_user),[true,false]);
    await control(page,'settings').click();
    await control(page.getByRole('dialog'),'settingsPage','account').click();
    await control(page.getByRole('dialog'),'cloudLogout').click();
    await page.locator('[data-entry=offline]').click();
    await page.locator('.shell').waitFor();
    assert.equal(await page.evaluate(()=>localStorage.getItem('zero-offline-mode')),'1');
  } finally {await context.close();}
}
async function scenario(browser, engine, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : { viewport: { width: 1280, height: 900 } }),
    locale: 'en-US', timezoneId: 'Asia/Tokyo', serviceWorkers: 'allow',
  });
  await signedInFixture(context);
  let proxy;
  const page = await context.newPage();
  page.setDefaultTimeout(30000);
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  try {
    if (engine === 'webkit') proxy = await disconnectableOrigin();
    await page.goto(proxy?.url || origin);
    const title = 'Review release notes';
    const capture = control(page, 'capturetools');
    await capture.waitFor();
    assert.equal(await page.locator('html').getAttribute('lang'), 'en');
    await assertFits(page);

    await capture.click();
    await control(page.locator('[data-form=quick]'),'capture').click();
    const form = page.locator('dialog[open] form[data-form=capture]');
    await form.locator('input[name=title]').fill(title);
    await assertFits(page);
    await submit(form);
    const id = await storedTask(page, title);
    await page.reload();
    await capture.waitFor();
    await storedTask(page, title);
    await focusTimer(page, id);

    await control(page, 'nav', 'all').click();
    if (mobile) await checkNarrowTriage(page);
    await control(page, 'task', id).click();
    const detail = page.locator('form[data-form=detail]:visible');
    assert.equal(await detail.locator('[name=title]').inputValue(), title);
    assert.equal(await detail.locator('.detailbar [data-action=complete]').count(), 0);
    await control(detail, 'rowoptions', id).click();
    assert.ok(await control(page.locator('dialog[open]'), 'complete', id).isVisible());
    await control(page.locator('dialog[open]'), 'shareTask', id).click();
    const shareDialog = page.getByRole('dialog');
    await shareDialog.getByText(title, {exact:true}).waitFor();
    await shareDialog.getByText('Robin',{exact:true}).waitFor();
    await shareDialog.getByRole('button',{name:'Invite someone'}).click();
    await shareDialog.locator('[name=recipient]').waitFor();
    await control(shareDialog, 'close').click();
    for (const field of ['firstStep', 'newCheck', 'description', 'priority', 'estimatedMinutes', 'recurrenceRule']) {
      assert.ok(await detail.locator(`[name="${field}"]`).isVisible(), `Direct access to ${field}`);
    }
    assert.ok(await control(detail, 'child', id).isVisible());
    const geometry = await detail.evaluate(form => {
      const bounds = el => {
        const {left,right,top,bottom,width,height} = el.getBoundingClientRect();
        return {left,right,top,bottom,width,height};
      };
      return {
        timing: [...form.querySelectorAll('.summaryfield')].map(bounds),
        heading: bounds(form.querySelector('.detailheading')),
        tray: bounds(form.querySelector('.detailsummary')),
        sections: [...form.querySelectorAll('.contentblock')].map(bounds),
      };
    });
    const [planCell, deadlineCell, estimateCell] = geometry.timing;
    assert.equal(geometry.tray.left, geometry.heading.left);
    assert.equal(geometry.tray.right, geometry.heading.right);
    assert.ok(Math.abs(planCell.right - deadlineCell.left) <= 0.1 && Math.abs(deadlineCell.right - estimateCell.left) <= 0.1);
    for (const cell of [deadlineCell, estimateCell]) {
      assert.ok(Math.abs(planCell.width - cell.width) <= 1 && planCell.top === cell.top && planCell.bottom === cell.bottom);
    }
    assert.ok(planCell.height >= 48);
    for (const section of geometry.sections) assert.equal(section.left, geometry.heading.left);
    await detail.locator('[name=newCheck]').fill('Check the invoice');
    await control(detail, 'addcheck', id).click();
    await detail.locator('.detailchecks .checkline').filter({hasText:'Check the invoice'}).waitFor();
    await detail.locator('[name=description]').fill('Notes from the store');
    const plan = '2031-10-03';
    const priority = detail.locator('[name=priority]');
    const titleBounds = await detail.locator('[name=title]').boundingBox();
    const priorityBounds = await priority.boundingBox();
    assert.ok(priorityBounds.x >= titleBounds.x + titleBounds.width - 1 && priorityBounds.height >= 44);
    await priority.selectOption('2');
    await detail.locator('[name=estimatedMinutes]').selectOption('25');
    const deadline = detail.locator('[data-edit-date=deadline]');
    await deadline.click();
    await detail.locator('[name=due]').fill('2031-10-07');
    const reminders = detail.locator('[data-date-editor=deadline] [name=reminder]');
    await reminders.selectOption('15');
    for (const [offset,day] of [['10080','2031-09-30'],['20160','2031-09-23']]) {
      await reminders.selectOption(offset);
      const expected = await page.evaluate(date => new Intl.DateTimeFormat(document.documentElement.lang,
        {year:'numeric',month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'}).format(new Date(date+'T09:00')), day);
      assert.equal(await detail.locator('[data-reminder-preview]').textContent(),expected);
    }
    await detail.locator('[data-edit-date=plan]').click();
    assert.equal(await detail.locator('[data-reminder-home] [name=reminder]').inputValue(), '20160');
    const order = await detail.evaluate(form => [...form.querySelectorAll('[name=description],[name=firstStep],[name=newCheck],[data-action=child]')]
      .map(el => el.name || el.dataset.action));
    assert.deepEqual(order, ['description', 'firstStep', 'newCheck', 'child']);
    await detail.locator('[name=plannedDate]').fill(plan);
    await submit(detail);
    await storedTask(page, title, { plannedDate: plan, priority: 2, estimatedMinutes: 25, description: 'Notes from the store', reminderAt:Date.parse('2031-09-23T09:00:00+09:00') });
    if (mobile) await control(page, 'closeDetail').click();

    const complete = control(page, 'complete', id);
    await hold(page, complete, 70);
    await storedTask(page, title, { isCompleted: false });
    await hold(page, complete, 450);
    await storedTask(page, title, { isCompleted: true });
    await control(page, 'undo').click();
    await storedTask(page, title, { isCompleted: false, plannedDate: plan });

    await checkPlanner(page);
    await page.waitForFunction(() => !!navigator.serviceWorker.controller);
    if (proxy) proxy.disconnect();
    else await context.setOffline(true);
    await page.reload({ waitUntil: 'domcontentloaded' });
    await capture.waitFor();
    await storedTask(page, title, { isCompleted: false, plannedDate: plan });
    await assertFits(page);
    await page.goto(new URL('/login/', page.url()).href, { waitUntil: 'domcontentloaded' });
    await capture.waitFor();
    await storedTask(page, title, { isCompleted: false, plannedDate: plan });
    assert.deepEqual(errors, []);
    console.log(`Passed ${engine} ${mobile ? '390px mobile' : '1280px desktop'}`);
  } finally {
    await context.close();
    if (proxy) await proxy.close();
  }
}

async function checkProjectFolders(browser, mobile) {
  const context = await browser.newContext(mobile ? devices['iPhone 13'] : {viewport:{width:1280,height:900}});
  try {
    await signedInFixture(context);
    const page = await context.newPage();
    await page.goto(origin);
    await page.locator('.shell').waitFor();
    await page.evaluate(async () => {
      const asset = document.querySelector('script[type=module][src]').src;
      const {read,save} = await import(new URL('./store.mjs',asset));
      const {newTask,dateKey} = await import(new URL('./model.mjs',asset));
      const {revision} = await read();
      await save(revision, state => {
        state.backup.folders.push({id:'shop',name:'新店舗'},{id:'other',name:'Other'});
        state.backup.tasks.push(
          newTask('新店舗プロジェクト',{id:'project',folderId:'shop',sortOrder:1}),
          newTask('仕様確認',{id:'existing',parentTaskId:'project',plannedDate:dateKey(),sortOrder:2}),
          newTask('物件申込み',{id:'moving',sortOrder:3}),
          newTask('資料',{id:'leaf',parentTaskId:'moving',sortOrder:4}),
          newTask('完了した手続き',{id:'done',parentTaskId:'existing',folderId:'other',isCompleted:true,sortOrder:5}),
          newTask('別件',{id:'outside',folderId:'other',isCompleted:true,sortOrder:6}),
          newTask('新店舗プロジェクト',{id:'second-project',folderId:'other',sortOrder:7}),
          newTask('納品確認',{id:'delivery',parentTaskId:'second-project',folderId:'other',plannedDate:dateKey(),sortOrder:8}));
      });
    });
    await page.reload();
    await control(page,'nav','all').click();
    const row = id => page.locator('.taskcards [data-row="'+id+'"]');
    await row('project').locator('[data-location=folder]').getByText('新店舗',{exact:true}).waitFor();
    await row('existing').locator('[data-location=project]').getByText('新店舗プロジェクト',{exact:true}).waitFor();
    assert.equal(await row('moving').locator('[data-location]').count(),0);

    const handle = await row('moving').locator('[data-task-grip]').boundingBox();
    const target = await row('existing').boundingBox();
    const x = handle.x + handle.width/2;
    await page.mouse.move(x,handle.y + handle.height/2);
    await page.mouse.down();
    await page.mouse.move(x,target.y + target.height/3,{steps:12});
    await page.mouse.up();
    await row('moving').locator('[data-location=project]').getByText('新店舗プロジェクト',{exact:true}).waitFor();
    await row('leaf').locator('[data-location=project]').getByText('新店舗プロジェクト',{exact:true}).waitFor();
    await storedTask(page,'物件申込み',{folderId:'shop',parentTaskId:'project'});
    await control(page,'undo').click();
    await storedTask(page,'物件申込み',{folderId:null,parentTaskId:null});
    await storedTask(page,'資料',{folderId:null,parentTaskId:'moving'});
    await row('leaf').locator('[data-location=project]').getByText('物件申込み',{exact:true}).waitFor();
    if (mobile) await control(page,'drawer').click();
    await control(page,'nav','today').click();
    await row('existing').locator('[data-location=project]').getByText('新店舗プロジェクト',{exact:true}).waitFor();
    await row('existing').locator('[data-location=folder]').getByText('新店舗',{exact:true}).waitFor();
    await row('delivery').locator('[data-location=folder]').getByText('Other',{exact:true}).waitFor();
    assert.equal(await row('project').count(),0);

    if (mobile) await control(page,'drawer').click();
    await control(page,'scope','folder:shop').click();
    assert.equal(await row('project').locator('[data-location]').count(),0);
    await row('existing').locator('[data-location=project]').getByText('新店舗プロジェクト',{exact:true}).waitFor();

    assert.equal(await row('existing').locator('[data-location=folder]').count(),0);
    const summary = page.locator('.filter-summary');
    async function applyStatus(status) {
      if (await control(page,'filters').isVisible()) await control(page,'filters').click();
      else {
        await control(page,'listmenu').click();
        await control(page.locator('dialog[open]'),'filters').click();
      }
      const form = page.locator('dialog[open] form[data-form=filters]');
      await form.locator('[name=status]').selectOption(status);
      await form.locator('button[type=submit].primary').click();
      await summary.waitFor();
    }
    for (const [status,ids] of [['',['done','existing','project']],['open',['existing','project']],['done',['done']]]) {
      await applyStatus(status);
      assert.deepEqual(await page.locator('.taskcards [data-row]').evaluateAll(rows=>rows.map(row=>row.dataset.row).sort()),ids);
      assert.equal(await page.locator('.vaultbar > small').textContent(),String(ids.length).padStart(2,'0'));
    }
    await control(summary,'clearfilters').click();
    assert.equal(await page.locator('.vaultbar > small').textContent(),'02');
    assert.equal(await row('done').count(),0);
    await control(row('project'),'task','project').click();
    const detail = page.locator('form[data-form=detail]:visible');
    const reveal = control(detail,'projectcompleted');
    assert.equal(await reveal.getAttribute('aria-expanded'),'false');
    assert.equal(await detail.locator('[data-row="done"]').isVisible(),false);
    await reveal.click();
    assert.equal(await detail.locator('[data-row="done"]').isVisible(),true);
    await control(detail,'task','existing').click();
    assert.equal(await reveal.getAttribute('aria-expanded'),'false');
    if(mobile)await control(detail,'closeDetail').click();

    async function toggleHiding(previous) {
      await control(page,'listmenu').click();
      const toggle=page.getByRole('switch');
      assert.equal(await toggle.getAttribute('aria-checked'),String(previous));
      await toggle.click();
      await page.locator('dialog').waitFor({state:'hidden'});
    }
    await toggleHiding(true);
    await row('done').waitFor();
    await applyStatus('open');
    assert.equal(await row('done').count(),0);
    if(mobile)await control(page,'drawer').click();
    await control(page,'scope','folder:other').click();
    await row('outside').waitFor();
    assert.equal(await summary.count(),0);
    await page.reload();
    await control(page,'nav','all').click();
    await row('outside').waitFor();
    await toggleHiding(false);
    assert.equal(await row('outside').count(),0);
    console.log('Verified global completion visibility, persistence and project reveal on '+(mobile?'phone':'desktop'));
    console.log('Verified folder filters and matching counts on '+(mobile?'phone':'desktop'));
    console.log('Verified project folders, dragging and undo on '+(mobile?'phone':'desktop'));
  } finally { await context.close(); }
}

async function checkTaskSharing(browser, mobile) {
  const { newTask } = await import('../src/model.mjs');
  const tasks = [newTask('Private'), newTask('Team project'), newTask('Project child')];
  tasks[2].parentTaskId = tasks[1].id;
  const rows = tasks.map(body => ({kind:'tasks', id:body.id, body}));
  const token = '6cdad953-698a-419b-b005-8091b33515e4';
  const invites = [];
  const roleChanges = [];
  const joins = [];
  const grants=[
    {handle:'member',name:'Mina',role:'editor',source:tasks[1].id,sourceTitle:tasks[1].title,pending:false},
    {handle:'pending',name:'Ken',role:'editor',source:tasks[2].id,sourceTitle:tasks[2].title,pending:true},
  ];
  const removed=[];

  const incomingTask = newTask('Incoming task');
  const offered = {token, title:incomingTask.title, sender:'Aiko'};
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {}), locale:'en-US', serviceWorkers:'block',
  });
  try {
    await context.addInitScript(expectedOrigin=>{
      if(window!==window.top || location.origin!==expectedOrigin)return;
      sessionStorage.setItem('zero-pilot-session',JSON.stringify({
        id:'test-owner', nickname:'Robin', email:'owner@example.test', token:'fixture', expires:Date.now()+3600000,
      }));
    },origin);
    await context.route('**/rest/v1/rpc/zero_*', async route => {
      const req=route.request(), op=req.url().split('/').pop();
      if(op==='zero_task_sharing' || op==='zero_remove_task_access' || op==='zero_update_member_role'){
        const args=req.postDataJSON();
        if(op==='zero_remove_task_access'){
          const i=grants.findIndex(row=>row.handle===args.handle&&row.pending===args.pending&&row.source===args.task_id);
          assert.ok(i>=0);grants.splice(i,1);removed.push(args.handle);
        } else if(op==='zero_update_member_role'){
          const entry=grants.find(row=>row.handle===args.handle&&!row.pending&&row.source===args.task_id);
          assert.ok(entry);entry.role=args.role;roleChanges.push(args);
        }
        return route.fulfill({json:{owner:'Robin',canManage:true,entries:grants.filter(row=>row.source===args.task_id||args.task_id===tasks[2].id)}});
      }
      if(op==='zero_find_recipient'){
        const name=req.postDataJSON().lookup.split('@')[0];
        return route.fulfill({json:{id:'user-'+name,nickname:name}});
      }
      if(op==='zero_invite_person') {
        const args=req.postDataJSON();
        invites.push(args);
        const name=args.recipient_id.slice(5);
        const direct=grants.find(row=>row.name===name && row.source===args.task_id);
        if(direct)return route.fulfill({json:direct.pending});
        grants.push({handle:'new-'+name,name,role:args.invite_role||'editor',source:args.task_id,sourceTitle:tasks.find(t=>t.id===args.task_id).title,pending:true});
        return route.fulfill({json:true});
      }
      if(op==='zero_join') {
        joins.push(req.postDataJSON());
        return route.fulfill({json:'test-project'});
      }
      const known=req.postDataJSON().known??{};
      const parentShared=grants.some(g=>!g.pending && g.source===tasks[1].id);
      const childShared=parentShared || grants.some(g=>!g.pending && g.source===tasks[2].id);
      const sharedTaskIds=[parentShared && tasks[1].id,childShared && tasks[2].id,joins.length && incomingTask.id].filter(Boolean);
      const versions={owner:1+joins.length,_sharing:sharedTaskIds.join(',')};
      const snapshot={versions,invitations:joins.length?[]:[offered]};
      if(known.owner!==versions.owner)snapshot.rows=joins.length?[...rows,{kind:'tasks',id:incomingTask.id,body:incomingTask}]:rows;
      if(snapshot.rows || known._sharing!==versions._sharing)snapshot.sharedTaskIds=sharedTaskIds;
      return route.fulfill({json:snapshot});
    });
    const page = await context.newPage();
    await page.goto(origin);
    await control(page,'cloudInbox').click();
    const inbox=page.getByRole('dialog');
    await inbox.getByText(offered.title,{exact:true}).waitFor();
    await inbox.getByText('Invited by '+offered.sender,{exact:true}).waitFor();
    await control(inbox,'cloudAccept',token).click();
    await control(page,'cloudInbox').waitFor({state:'detached'});
    assert.deepEqual(joins,[{invitation:token}]);
    await control(page,'task',incomingTask.id).waitFor();
    await control(page,'nav','now').click();
    await control(page, 'settings').click();
    await control(page.getByRole('dialog'), 'settingsPage', 'account').click();
    await page.getByText('Robin',{exact:true}).waitFor();
    assert.equal(await page.locator('form[data-form=cloudInvite]').count(), 0);
    await control(page.getByRole('dialog'), 'settingsPage', '').click();
    await control(page.getByRole('dialog'), 'close').click();
    await control(page, 'nav', 'all').click();
    async function fromDetail(task) {
      await control(page, 'task', task.id).click();
      const detail = page.locator('form[data-form=detail]:visible');
      await control(detail, 'rowoptions', task.id).click();
      await control(page.locator('dialog[open]'), 'shareTask', task.id).click();
    }
    const marked=task=>page.locator(`.listpane [data-row="${task.id}"] .rowtitle[aria-description="Shared task"]`);
    await marked(tasks[1]).waitFor();
    await marked(tasks[2]).waitFor();
    assert.equal(await marked(tasks[0]).count(),0);
    await fromDetail(tasks[1]);
    await page.locator('.detailheading').getByRole('img',{name:'Shared task'}).waitFor();

    const dialog = page.getByRole('dialog');
    const form=dialog.locator('form[data-form=cloudInvite]');
    const email=form.locator('[name=recipient]');
    const result=form.locator('[data-invite-result]');
    const roster=dialog.locator('.access-person');
    async function lookup(name) {
      await email.fill(name+'@example.test');
      assert.equal(await result.isVisible(),false);
      await submit(form);
      await result.waitFor();
    }
    await dialog.getByRole('heading',{name:'Share task',exact:true}).waitFor();
    await roster.filter({hasText:'Mina'}).getByText('Can edit',{exact:true}).waitFor();
    assert.equal(await email.isVisible(),false);
    await control(dialog,'addSharePerson',tasks[1].id).click();
    await lookup('Mina');
    assert.equal(await result.textContent(),'Mina already has access to this task.');
    assert.equal(await form.getByRole('button',{name:'Send invitation'}).count(),0);
    assert.equal(invites.length,0);
    await lookup('Rin');
    assert.equal(await result.textContent(),'Rin');
    await submit(form);
    await dialog.getByText('Invitation sent. Rin can accept in ZERO.',{exact:true}).waitFor();
    await roster.filter({hasText:'Rin'}).getByText('Can edit',{exact:true}).waitFor();
    await roster.filter({hasText:'Rin'}).getByRole('button',{name:'Withdraw invitation'}).waitFor();
    assert.equal(await dialog.locator('input[name=link]').count(),0);
    assert.deepEqual(invites,[{task_id:tasks[1].id,recipient_id:'user-Rin',invite_role:'editor'}]);
    await control(dialog,'changerole','member:viewer').click();
    await roster.filter({hasText:'Mina'}).getByText('Can view only',{exact:true}).waitFor();
    await control(dialog,'changerole','member:editor').click();
    await roster.filter({hasText:'Mina'}).getByText('Can edit',{exact:true}).waitFor();
    assert.deepEqual(roleChanges,[
      {task_id:tasks[1].id,handle:'member',role:'viewer'},
      {task_id:tasks[1].id,handle:'member',role:'editor'},
    ]);
    await control(dialog,'close').click();
    const detail=page.locator('form[data-form=detail]:visible');
    await control(detail,'task',tasks[2].id).click();
    await control(detail,'rowoptions',tasks[2].id).click();
    await control(dialog,'shareTask',tasks[2].id).click();
    await roster.filter({hasText:'Mina'}).getByText('From “Team project”',{exact:true}).waitFor();
    await roster.filter({hasText:'Ken'}).getByRole('button',{name:'Withdraw invitation'}).waitFor();
    await control(dialog,'addSharePerson',tasks[2].id).click();
    await lookup('Ken');
    assert.equal(await result.textContent(),'Ken already has a pending invitation.');
    assert.equal(await form.getByRole('button',{name:'Send invitation'}).count(),0);
    await lookup('Sora');
    assert.equal(await result.textContent(),'Sora');
    await form.locator('[name=role]').selectOption('viewer');
    await submit(form);
    await dialog.getByText('Invitation sent. Sora can accept in ZERO.',{exact:true}).waitFor();
    await roster.filter({hasText:'Sora'}).getByText('Can view only',{exact:true}).waitFor();
    await roster.filter({hasText:'Sora'}).getByRole('button',{name:'Withdraw invitation'}).waitFor();
    assert.deepEqual(invites[1],{task_id:tasks[2].id,recipient_id:'user-Sora',invite_role:'viewer'});
    assert.equal(invites.length,2);
    await control(dialog,'addSharePerson',tasks[2].id).click();
    await lookup('Kai');
    // A second owner device added this member after the dialog loaded.
    grants.push({handle:'concurrent',name:'Kai',source:tasks[2].id,sourceTitle:tasks[2].title,pending:false});
    await submit(form);
    await dialog.getByText('Kai already has access to this task.',{exact:true}).waitFor();
    await roster.filter({hasText:'Kai'}).getByText('Can edit',{exact:true}).waitFor();
    await control(dialog,'close').click();
    await control(detail,'rowoptions',tasks[2].id).click();
    await control(dialog,'manageSharing',tasks[2].id).click();
    await dialog.getByRole('heading',{name:'Manage sharing',exact:true}).waitFor();
    await roster.filter({hasText:'Mina'}).getByText('From “Team project”',{exact:true}).waitFor();
    await dialog.getByText('Ken',{exact:true}).waitFor();
    await control(dialog,'changeAccess','pending').click();
    await dialog.getByRole('button',{name:'Cancel',exact:true}).click();
    await dialog.getByText('Ken',{exact:true}).waitFor();
    assert.equal(removed.length,0);
    await control(dialog,'changeAccess','pending').click();
    await control(dialog,'confirm').click();
    await dialog.locator('.access-panel').waitFor();
    assert.equal(await dialog.getByText('Ken',{exact:true}).count(),0);
    await control(dialog,'sourceAccess',tasks[1].id).click();
    await control(dialog,'changeAccess','member').click();
    await dialog.getByText(/Mina.*Team project/).waitFor();
    await control(dialog,'confirm').click();
    await dialog.locator('.access-panel').waitFor();
    assert.equal(await dialog.getByText('Mina',{exact:true}).count(),0);
    assert.deepEqual(removed,['pending','member']);
    await marked(tasks[1]).waitFor({state:'detached'});
    assert.equal(await marked(tasks[2]).count(),1);
  } finally { await context.close(); }
}

async function checkP1Features(browser, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {viewport:{width:1280,height:900}}),
    locale: 'en-US',
  });
  try {
    await signedInFixture(context);
    const page = await context.newPage();
    await page.goto(origin);
    await page.locator('.shell').waitFor();
    await control(page,'nav','all').click();
    await page.locator('[data-form=quick] [name=title]').fill('Original Project');
    const send = page.locator('[data-form=quick] .quick-send');
    if (mobile) await send.tap(); else await send.click();
    const rowTitle=page.locator('.taskcards .rowtitle',{hasText:'Original Project'});
    await rowTitle.waitFor();
    const origId=await rowTitle.getAttribute('data-id');

    // Duplicate task via detail actions menu
    await rowTitle.click();
    const dForm=page.locator('form[data-form=detail]:visible');
    await dForm.waitFor();
    await control(dForm,'addattachment',origId).waitFor();
    await control(dForm,'rowoptions',origId).click();
    await control(page.locator('dialog[open]'),'duplicate',origId).click();
    await page.waitForFunction(() => document.querySelector('form[data-form=detail] [name=title]')?.value === 'Original Project (Copy)');
    if(mobile) await control(page.locator('form[data-form=detail]:visible'),'closeDetail').click();
    await page.locator('.taskcards .rowtitle',{hasText:'Original Project (Copy)'}).waitFor();

    // Save, apply, and delete a named filter view
    if(await control(page,'filters').isVisible()) await control(page,'filters').click();
    else { await control(page,'listmenu').click(); await control(page.locator('dialog[open]'),'filters').click(); }
    const fForm=page.locator('dialog[open] form[data-form=filters]');
    await fForm.locator('[name=viewName]').fill('P1 High View');
    await fForm.locator('[name=status]').selectOption('open');
    await fForm.locator('button[name=op][value=save]').click();
    await page.locator('dialog[open]').waitFor({state:'hidden'});

    await page.locator('.filter-summary').waitFor();
    await control(page.locator('.filter-summary'),'clearfilters').click();
    await page.locator('.filter-summary').waitFor({state:'detached'});

    if(mobile) await control(page,'drawer').click();
    const savedNav=page.locator('.sidenav [data-action=applyfilterview]',{hasText:'P1 High View'});
    await savedNav.waitFor();
    await savedNav.click();
    await page.locator('.filter-summary').waitFor();

    if(await control(page,'filters').isVisible()) await control(page,'filters').click();
    else { await control(page,'listmenu').click(); await control(page.locator('dialog[open]'),'filters').click(); }
    const delBtn=page.locator('dialog[open] [data-action=deletefilterview]');
    await delBtn.waitFor();
    await delBtn.click();
    await delBtn.waitFor({state:'detached'});
    await control(page.locator('dialog[open]'),'close').click();
    await savedNav.waitFor({state:'detached'});

    // Verify Weekly Review calibration section
    await control(page,'listmenu').click();
    await control(page.locator('dialog[open]'),'review').click();
    await page.locator('dialog[open] .review-pane').getByText('Time calibration').waitFor();
    await page.locator('dialog[open] .review-pane').getByText('Focus time by project').waitFor();
    await control(page.locator('dialog[open]'),'close').click();
    console.log('Verified P1 duplicate, named saved views and weekly calibration on '+(mobile?'phone':'desktop'));
  } finally { await context.close(); }
}

async function checkP2Features(browser, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {viewport:{width:1280,height:900}}),
    locale: 'en-US',
    serviceWorkers: 'block',
  });
  try {
    await signedInFixture(context);
    const page = await context.newPage();
    await page.goto(origin + '/?shortcut=capture');
    await page.locator('dialog[open] form[data-form=capture]').waitFor();
    assert.equal(new URL(page.url()).search, '');
    await control(page.locator('dialog[open]'), 'close').click();

    await page.goto(origin + '/?shortcut=now');
    await control(page, 'capturetools').waitFor();
    assert.equal(new URL(page.url()).search, '');

    await control(page, 'settings').click();
    await control(page.getByRole('dialog'), 'settingsPage', 'data').click();
    await page.locator('dialog[open] [data-action=exportics]').waitFor();
    await control(page.getByRole('dialog'), 'settingsPage', '').click();
    await control(page.getByRole('dialog'), 'close').click();
    console.log('Verified P2 shortcuts and .ics export entry on ' + (mobile ? 'phone' : 'desktop'));
  } finally { await context.close(); }
}

async function checkV229Features(browser, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {viewport:{width:1280,height:900}}),
    locale: 'en-US',
    serviceWorkers: 'block',
  });
  try {
    await signedInFixture(context);
    const page = await context.newPage();
    await page.goto(origin);
    await page.locator('.shell').waitFor();

    // Quick-start guide + Load starter project from empty state / Settings
    await control(page, 'settings').click();
    await control(page.getByRole('dialog'), 'openGuide').click();
    await control(page.getByRole('dialog'), 'guideStep', '1').click();
    await control(page.getByRole('dialog'), 'guideStep', '2').click();
    await control(page.getByRole('dialog'), 'loadStarter').click();
    await page.locator('dialog[open]').waitFor({state:'hidden'});
    await storedTask(page, 'Hold 0.3s to finish your first step');
    const doneFlag = await page.evaluate(async () => {
      const asset = document.querySelector('script[type=module][src]').src;
      const { read } = await import(new URL('./store.mjs', asset));
      return (await read()).prefs.onboardingDone;
    });
    assert.equal(doneFlag, true);

    // Seed deferred task (deferCount >= 3) + calibrated focus history -> verify nudge, triage hint, and reality capacity
    await page.evaluate(async () => {
      const asset = document.querySelector('script[type=module][src]').src;
      const { read, save } = await import(new URL('./store.mjs', asset));
      const { newTask, dateKey } = await import(new URL('./model.mjs', asset));
      const { revision } = await read();
      const now = Date.now();
      await save(revision, state => {
        state.prefs.execution = 'runway';
        const d1 = newTask('Heavy deferred work', {
          id: 'def-task', plannedDate: dateKey(now), deferCount: 3, estimatedMinutes: 20, sortOrder: 1,
        });
        const d2 = newTask('API spike', {
          id: 'cal-2', plannedDate: dateKey(now), estimatedMinutes: 20, sortOrder: 2,
        });
        const oldLate = newTask('Overdue deferred', {
          id: 'late-def', dueDate: now - 86400000, isAllDay: true, deferCount: 4, sortOrder: 3,
        });
        state.backup.tasks = [d1, d2, oldLate];
        state.backup.focusSessions = [
          { id: 'fs-1', taskId: 'def-task', mode: 'POMODORO', durationSeconds: 30 * 60, completedAt: now - 2000, createdAt: now, updatedAt: now, isDeleted: false },
          { id: 'fs-2', taskId: 'cal-2', mode: 'POMODORO', durationSeconds: 30 * 60, completedAt: now - 1000, createdAt: now, updatedAt: now, isDeleted: false },
        ];
      });
    });
    await page.reload();
    await page.locator('.runway-row.is-active .anti-procrastination-nudge').waitFor();
    await page.locator('.runway-reality').waitFor();

    await control(page, 'triage').first().click();
    await page.locator('.triage-deferred-hint').waitFor();
    await control(page.locator('.triage-screen'), 'close').click();
    console.log('Verified v2.29.0 quick-start guide, anti-procrastination nudge & reality pace on ' + (mobile ? 'phone' : 'desktop'));
  } finally { await context.close(); }
}

async function checkBulkAndRecurringDetail(browser, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : {viewport:{width:1280,height:900}}), serviceWorkers:'block'
  });
  try {
    await signedInFixture(context);
    const page = await context.newPage();
    await page.goto(origin);
    await page.locator('.shell').waitFor();
    const occurrence = 'zr1:1796500000000:base';
    await page.evaluate(async id => {
      const asset = document.querySelector('script[type=module][src]').src;
      const {read,save} = await import(new URL('./store.mjs',asset));
      const {newTask} = await import(new URL('./model.mjs',asset));
      await save((await read()).revision,s=>{
        const stamp = Date.now();
        s.backup.tasks.push(newTask('Series',{id,dueDate:stamp+7200000,reminderAt:stamp+3600000,isAllDay:true,extraReminders:[stamp+5400000]}),
          newTask('Mixed',{id:'mixed'}),newTask('Read only',{id:'locked',parentTaskId:'mixed',updatedAt:1000}));
        s.backup.folders.push({id:'target',name:'Target'});
        s.backup.tags.push({id:'tag',name:'Tag'});
        s.backup.taskFiles.push({id:'file:1',taskId:id,fileName:'Note.txt',mimeType:'text/plain',data:'YQ==',sizeBytes:1});
        s.backup.taskComments.push({id:'comment:1',taskId:id,authorName:'Robin',body:'Note',kind:'COMMENT',createdAt:stamp});
        s.cloud = {...s.cloud,readOnlyTaskIds:['locked']};
      });
    }, occurrence);
    await page.reload();
    await control(page,'nav','all').click();
    await control(page,'task',occurrence).click();
    for(const action of ['removeextrareminder','removefile','delcomment']){
      const button=control(page,action,occurrence);
      await button.click();
      await button.waitFor({state:'hidden'});
      assert.ok(await page.locator('form[data-form=detail][data-id="'+occurrence+'"]:visible').count());
    }
    if(mobile)await control(page,'closeDetail').click();
    await control(page,'listmenu').click();
    await control(page,'batch').click();
    await control(page,'chooseall').click();
    assert.ok(await control(page,'choose','locked').isDisabled());
    for(const [key,field,value] of [['batchmove','folder','target'],['batchtag','tag','tag'],['batchdate','due','2027-01-12']]){
      await control(page,'batchactions').click();
      const form=page.locator('form[data-form="'+key+'"]');
      if(key==='batchdate')await form.locator('[name="'+field+'"]').fill(value);
      else await form.locator('select').selectOption(value);
      await submit(form);
      await form.waitFor({state:'hidden'});
    }
    const results = await page.evaluate(async id=>{
      const asset=document.querySelector('script[type=module][src]').src;
      const {read}=await import(new URL('./store.mjs',asset));
      const {backup}=await read();
      const task=key=>backup.tasks.find(t=>t.id===key);
      return {expectedDue:new Date(2027,0,12).getTime(),locked:task('locked'),mixed:task('mixed'),edited:task(id),tags:backup.taskTagCrossRefs,
        files:backup.taskFiles,comment:backup.taskComments.find(c=>c.id==='comment:1')};
    },occurrence);
    assert.equal(results.locked.updatedAt,1000);
    assert.equal(results.locked.dueDate,null);
    assert.equal(results.mixed.folderId,null);
    assert.equal(results.edited.folderId,'target');
    assert.deepEqual(results.tags.map(r=>r.taskId).sort(),['mixed',occurrence].sort());
    assert.deepEqual(results.edited.extraReminders,[]);
    assert.equal(results.files.length,0);
    assert.equal(results.comment.isDeleted,true);
    assert.equal(results.edited.dueDate,results.expectedDue, 'bulk change uses local midnight for an all-day task');
    console.log('Verified mixed batch edits and recurring detail actions on '+(mobile?'phone':'desktop'));
  } finally { await context.close(); }
}

async function main() {
  assert.ok(['auto', 'chromium', 'webkit', 'all'].includes(target), 'Unknown BROWSER target');
  if (target !== 'webkit') {
    const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || undefined });
    try {
      await checkForceUpdate(browser, false);
      await checkUpgradeSync(browser, false);
      await checkEntry(browser,false);
      await checkProjectFolders(browser, false);
      await checkTaskSharing(browser, false);
      await checkP1Features(browser, false);
      await checkP2Features(browser, false);
      await checkV229Features(browser, false);
      await checkBulkAndRecurringDetail(browser, false);
      await scenario(browser, 'chromium', false);
      await scenario(browser, 'chromium', true);
    } finally { await browser.close(); }
  }
  if (target === 'webkit' || target === 'all' || (target === 'auto' && existsSync(webkit.executablePath()))) {
    const browser = await webkit.launch();
    try {
      await checkForceUpdate(browser, true);
      await checkUpgradeSync(browser, true);
      await checkEntry(browser,true);
      await checkProjectFolders(browser, true);
      await checkTaskSharing(browser, true);
      await checkP1Features(browser, true);
      await checkP2Features(browser, true);
      await checkV229Features(browser, true);
      await checkBulkAndRecurringDetail(browser, true);
      await scenario(browser, 'webkit', true);
    } finally { await browser.close(); }
  }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
