// An installing worker can still fail while caching the new offline bundle.
// Reload only after activation has finished and its cache is ready.
export function activateUpdate(worker) {
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => finish(false), 90000);
    function finish(ok) {
      clearTimeout(timeout);
      worker.removeEventListener('statechange', check);
      if (ok) resolve();
      else reject(Error('web_update_failed'));
    }
    function check() {
      switch (worker.state) {
        case 'installed':
          worker.postMessage('zero-apply-update');
          break;
        case 'activated': finish(true); break;
        case 'redundant': finish(false); break;
      }
    }
    worker.addEventListener('statechange', check);
    check();
  });
}

export async function checkForUpdate(currentEntry = new URL('./entry.mjs', import.meta.url).pathname) {
  const response = await fetch('/web-release.json', {cache:'no-store', signal:AbortSignal.timeout(15000)});
  if (!response.ok) throw Error('web_update_failed');
  const {entry} = await response.json();
  const match = /^\/assets\/([a-f0-9]{16})\/entry\.mjs$/.exec(entry);
  if (!match) throw Error('web_update_failed');
  const nextHash = match[1];
  if (entry === currentEntry) return false;

  const registration = await navigator.serviceWorker?.getRegistration();
  if (registration) {
    const previousActive = registration.active;
    await registration.update();
    const candidate = registration.installing ?? registration.waiting;
    if (candidate) {
      await activateUpdate(candidate);
      return true;
    }
    if (registration.active && registration.active !== previousActive) {
      await activateUpdate(registration.active);
      return true;
    }
    if (typeof caches !== 'undefined' && await caches.has('zero2do-' + nextHash)) {
      return true;
    }
    if (previousActive) throw Error('web_update_failed');
  }
  // Another tab may have activated the newest worker while this page was open.
  return true;
}
