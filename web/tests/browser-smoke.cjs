const assert = require('node:assert/strict');
const http = require('node:http');
const { existsSync } = require('node:fs');
const { chromium, webkit, devices } = require('playwright');

const origin = new URL(process.env.BASE_URL || 'http://127.0.0.1:4178/').origin;
const target = process.env.BROWSER || process.argv[2] || 'auto';

// WebKit's automated offline mode can interrupt main-frame navigation before a
// service worker receives it. Dropping the origin connection exercises its cache.
async function disconnectableOrigin() {
  let online = true;
  const server = http.createServer(async (req, res) => {
    if (!online) return req.socket.destroy();
    try {
      const url = new URL(req.url, origin);
      if (url.origin !== origin || req.method !== 'GET') {
        res.writeHead(404).end();
        return;
      }
      const response = await fetch(url, { redirect: 'error' });
      const headers = {};
      for (const name of ['content-type', 'content-security-policy', 'cache-control']) {
        if (response.headers.has(name)) headers[name] = response.headers.get(name);
      }
      res.writeHead(response.status, headers).end(Buffer.from(await response.arrayBuffer()));
    } catch {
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
  await control(page,'schedule','10:00').click();
  const schedule=page.locator('dialog[open] form[data-form=schedule]');
  await schedule.locator('select[name=taskId]').selectOption({label:'Check priority board'});
  await submit(schedule);
  await storedTask(page,'Check priority board',{plannedStartMinute:600});
  await page.locator('.timeslot .cal-entry').filter({hasText:'Check priority board'}).waitFor();
  await page.keyboard.press('Control+5');
  const quick=page.locator('.listpane [data-form=quick]');
  await quick.locator('input[name=title]').fill('From native capsule');
  await quick.locator('[data-action=quickplan]').first().click();
  await quick.locator('.quick-send').click();
  await storedTask(page,'From native capsule');
}
async function signedInFixture(context) {
  await context.addInitScript(() => {
    if(window!==window.top || !/^https?:$/.test(location.protocol))return;
    sessionStorage.setItem('zero-pilot-session',JSON.stringify({
      id:'layout-fixture', nickname:'Robin', email:'fixture@example.test', token:'fixture', expires:Date.now()+3600000,
    }));
  });
  await context.route('**/rest/v1/rpc/zero_sync', route=>route.fulfill({json:{versions:{},invitations:[]}}));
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
    await control(page.locator('dialog[open]'),'capture').click();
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
    await control(detail, 'rowoptions', id).click();
    await control(page.locator('dialog[open]'), 'shareTask', id).click();
    const shareDialog = page.getByRole('dialog');
    await shareDialog.getByText(title, {exact:true}).waitFor();
    assert.equal(await shareDialog.locator('[name=recipient]').count(), 1);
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
    await detail.locator('[data-date-editor=deadline] [name=reminder]').selectOption('15');
    await detail.locator('[data-edit-date=plan]').click();
    assert.equal(await detail.locator('[data-reminder-home] [name=reminder]').inputValue(), '15');
    const order = await detail.evaluate(form => [...form.querySelectorAll('[name=description],[name=firstStep],[name=newCheck],[data-action=child]')]
      .map(el => el.name || el.dataset.action));
    assert.deepEqual(order, ['description', 'firstStep', 'newCheck', 'child']);
    await detail.locator('[name=plannedDate]').fill(plan);
    await submit(detail);
    await storedTask(page, title, { plannedDate: plan, priority: 2, estimatedMinutes: 25, description: 'Notes from the store' });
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

async function checkTaskSharing(browser, mobile) {
  const { newTask } = await import('../src/model.mjs');
  const tasks = [newTask('Private'), newTask('Team project'), newTask('Project child')];
  tasks[2].parentTaskId = tasks[1].id;
  const rows = tasks.map(body => ({kind:'tasks', id:body.id, body}));
  const token = '6cdad953-698a-419b-b005-8091b33515e4';
  const invites = [];
  const joins = [];
  const grants=[
    {handle:'member',name:'Mina',source:tasks[1].id,sourceTitle:tasks[1].title,pending:false},
    {handle:'pending',name:'Ken',source:tasks[2].id,sourceTitle:tasks[2].title,pending:true},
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
      if(op==='zero_task_sharing' || op==='zero_remove_task_access'){
        const args=req.postDataJSON();
        if(op==='zero_remove_task_access'){
          const i=grants.findIndex(row=>row.handle===args.handle&&row.pending===args.pending&&row.source===args.task_id);
          assert.ok(i>=0);grants.splice(i,1);removed.push(args.handle);
        }
        return route.fulfill({json:{owner:'Robin',canManage:true,entries:grants.filter(row=>row.source===args.task_id||args.task_id===tasks[2].id)}});
      }
      if(op==='zero_find_recipient')return route.fulfill({json:{id:'recipient-id',nickname:'Mina'}});
      if(op==='zero_invite_person') {
        invites.push(req.postDataJSON());
        return route.fulfill({json:true});
      }
      if(op==='zero_join') {
        joins.push(req.postDataJSON());
        return route.fulfill({json:'test-project'});
      }
      return route.fulfill({json:{rows:joins.length?[...rows,{kind:'tasks',id:incomingTask.id,body:incomingTask}]:rows,
        versions:{owner:1}, invitations:joins.length?[]:[offered]}});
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
    await fromDetail(tasks[1]);
    const dialog = page.getByRole('dialog');
    await dialog.getByText(tasks[1].title, {exact:true}).waitFor();
    const email = dialog.locator('input[name=recipient]');
    await email.fill('member@example.test');
    await submit(dialog.locator('form'));
    await dialog.getByText('Mina',{exact:true}).waitFor();
    await submit(dialog.locator('form'));
    const result=dialog.locator('[data-invite-result]');
    await dialog.getByText('Invitation sent. Mina can accept in ZERO.',{exact:true}).waitFor();
    assert.equal(await result.textContent(),'Invitation sent. Mina can accept in ZERO.');
    assert.equal(await dialog.locator('input[name=link]').count(),0);
    assert.deepEqual(invites, [{task_id:tasks[1].id, recipient_id:'recipient-id'}]);
    await email.fill('another@example.test');
    assert.equal(await result.isVisible(), false, 'Changing recipient clears the confirmation');
    await control(dialog, 'close').click();
    // Navigate through the nested task link in the selected project's detail.
    const detail = page.locator('form[data-form=detail]:visible');
    await control(detail, 'task', tasks[2].id).click();
    await control(detail, 'rowoptions', tasks[2].id).click();
    await control(dialog, 'shareTask', tasks[2].id).click();
    await dialog.getByText(tasks[2].title, {exact:true}).waitFor();
    await email.fill('child-member@example.test');
    await submit(dialog.locator('form'));
    await dialog.getByText('Mina',{exact:true}).waitFor();
    await submit(dialog.locator('form'));
    await dialog.getByText('Invitation sent. Mina can accept in ZERO.',{exact:true}).waitFor();
    assert.equal(await result.textContent(),'Invitation sent. Mina can accept in ZERO.');
    assert.deepEqual(invites[1], {task_id:tasks[2].id, recipient_id:'recipient-id'});
    assert.equal(invites.length, 2);
    await control(dialog,'close').click();
    await control(detail,'rowoptions',tasks[2].id).click();
    await control(dialog,'manageSharing',tasks[2].id).click();
    await dialog.getByText('From “Team project”',{exact:true}).waitFor();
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
  } finally { await context.close(); }
}

async function main() {
  assert.ok(['auto', 'chromium', 'webkit', 'all'].includes(target), 'Unknown BROWSER target');
  if (target !== 'webkit') {
    const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || undefined });
    try {
      await checkEntry(browser,false);
      await checkTaskSharing(browser, false);
      await scenario(browser, 'chromium', false);
      await scenario(browser, 'chromium', true);
    } finally { await browser.close(); }
  }
  if (target === 'webkit' || target === 'all' || (target === 'auto' && existsSync(webkit.executablePath()))) {
    const browser = await webkit.launch();
    try {
      await checkEntry(browser,true);
      await checkTaskSharing(browser, true);
      await scenario(browser, 'webkit', true);
    } finally { await browser.close(); }
  }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
