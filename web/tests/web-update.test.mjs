import assert from 'node:assert/strict';
import test from 'node:test';
import {checkForUpdate} from '../src/web-update.mjs';

function makeWorker(initialState) {
  const listeners = new Set();
  return {
    state: initialState,
    messages: [],
    addEventListener(type, fn) { if (type === 'statechange') listeners.add(fn); },
    removeEventListener(type, fn) { if (type === 'statechange') listeners.delete(fn); },
    postMessage(msg) {
      this.messages.push(msg);
      if (msg === 'zero-apply-update') {
        this.state = 'activated';
        listeners.forEach(fn => fn());
      }
    },
    transition(next) {
      this.state = next;
      listeners.forEach(fn => fn());
    },
  };
}

function withGlobals({entry, registration, cacheKeys = []}, run) {
  const prevFetch = globalThis.fetch;
  const prevNav = globalThis.navigator;
  const prevCaches = globalThis.caches;
  globalThis.fetch = async () => Response.json({entry});
  Object.defineProperty(globalThis, 'navigator', {
    value: {serviceWorker: {getRegistration: async () => registration}},
    configurable: true,
  });
  globalThis.caches = {has: async key => cacheKeys.includes(key)};
  return Promise.resolve().then(run).finally(() => {
    globalThis.fetch = prevFetch;
    if (prevNav === undefined) delete globalThis.navigator;
    else Object.defineProperty(globalThis, 'navigator', {value: prevNav, configurable: true});
    if (prevCaches === undefined) delete globalThis.caches;
    else globalThis.caches = prevCaches;
  });
}

test('checkForUpdate returns false when entry matches the current bundle', async () => {
  const entry = '/assets/0123456789abcdef/entry.mjs';
  await withGlobals({entry, registration: null}, async () => {
    assert.equal(await checkForUpdate(entry), false);
  });
});

test('checkForUpdate activates an installing worker through installed to activated', async () => {
  const worker = makeWorker('installing');
  const registration = {
    active: makeWorker('activated'),
    installing: null,
    waiting: null,
    async update() { this.installing = worker; },
  };
  await withGlobals({entry: '/assets/fedcba9876543210/entry.mjs', registration}, async () => {
    const pending = checkForUpdate('/assets/0123456789abcdef/entry.mjs');
    await Promise.resolve();
    await Promise.resolve();
    worker.transition('installed');
    assert.equal(await pending, true);
    assert.deepEqual(worker.messages, ['zero-apply-update']);
  });
});

test('checkForUpdate rejects when active worker is unchanged and new cache is missing', async () => {
  const stale = makeWorker('activated');
  const registration = {
    active: stale,
    installing: null,
    waiting: null,
    async update() {},
  };
  await withGlobals({entry: '/assets/fedcba9876543210/entry.mjs', registration, cacheKeys: ['zero2do-0123456789abcdef']}, async () => {
    await assert.rejects(
      checkForUpdate('/assets/0123456789abcdef/entry.mjs'),
      {message: 'web_update_failed'}
    );
  });
});

test('checkForUpdate succeeds when another tab has already cached the new bundle', async () => {
  const registration = {
    active: makeWorker('activated'),
    installing: null,
    waiting: null,
    async update() {},
  };
  await withGlobals({entry: '/assets/fedcba9876543210/entry.mjs', registration, cacheKeys: ['zero2do-fedcba9876543210']}, async () => {
    assert.equal(await checkForUpdate('/assets/0123456789abcdef/entry.mjs'), true);
  });
});
