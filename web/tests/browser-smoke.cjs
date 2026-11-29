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
  await control(page, 'focus', id).click();
  const start = page.locator('dialog[open] form[data-form="startfocus"]');
  await start.locator('select[name=mode]').selectOption('STOPWATCH');
  await submit(start);
  await control(page, 'pausefocus').click();
  await control(page, 'finishfocus').click();
  await page.locator('dialog[open]').waitFor({ state: 'hidden' });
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

async function scenario(browser, engine, mobile) {
  const context = await browser.newContext({
    ...(mobile ? devices['iPhone 13'] : { viewport: { width: 1280, height: 900 } }),
    locale: 'en-US', timezoneId: 'Asia/Tokyo', serviceWorkers: 'allow',
  });
  let proxy;
  const page = await context.newPage();
  page.setDefaultTimeout(30000);
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  try {
    if (engine === 'webkit') proxy = await disconnectableOrigin();
    await page.goto(proxy?.url || origin);
    const title = 'Review release notes';
    const capture = control(page, 'capture');
    await capture.waitFor();
    assert.equal(await page.locator('html').getAttribute('lang'), 'en');
    await assertFits(page);

    await capture.click();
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
    await control(page, 'task', id).click();
    const detail = page.locator('form[data-form=detail]:visible');
    assert.equal(await detail.locator('[name=title]').inputValue(), title);
    const plan = '2031-10-03';
    await detail.locator('[name=plannedDate]').fill(plan);
    await submit(detail);
    await storedTask(page, title, { plannedDate: plan });
    if (mobile) await control(page, 'closeDetail').click();

    const complete = control(page, 'complete', id);
    await hold(page, complete, 70);
    await storedTask(page, title, { isCompleted: false });
    await hold(page, complete, 450);
    await storedTask(page, title, { isCompleted: true });
    await control(page, 'undo').click();
    await storedTask(page, title, { isCompleted: false, plannedDate: plan });

    await page.waitForFunction(() => !!navigator.serviceWorker.controller);
    if (proxy) proxy.disconnect();
    else await context.setOffline(true);
    await page.reload({ waitUntil: 'domcontentloaded' });
    await capture.waitFor();
    await storedTask(page, title, { isCompleted: false, plannedDate: plan });
    await assertFits(page);
    assert.deepEqual(errors, []);
    console.log(`Passed ${engine} ${mobile ? '390px mobile' : '1280px desktop'}`);
  } finally {
    await context.close();
    if (proxy) await proxy.close();
  }
}

async function main() {
  assert.ok(['auto', 'chromium', 'webkit', 'all'].includes(target), 'Unknown BROWSER target');
  if (target !== 'webkit') {
    const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || undefined });
    try {
      await scenario(browser, 'chromium', false);
      await scenario(browser, 'chromium', true);
    } finally { await browser.close(); }
  }
  if (target === 'webkit' || target === 'all' || (target === 'auto' && existsSync(webkit.executablePath()))) {
    const browser = await webkit.launch();
    try {
      await scenario(browser, 'webkit', true);
    } finally { await browser.close(); }
  }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
