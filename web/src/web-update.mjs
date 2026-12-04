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

export async function checkForUpdate() {
  const response = await fetch('/web-release.json', {cache:'no-store', signal:AbortSignal.timeout(15000)});
  if (!response.ok) throw Error('web_update_failed');
  const {entry} = await response.json();
  if (!/^\/assets\/[a-f0-9]{16}\/entry\.mjs$/.test(entry)) throw Error('web_update_failed');
  if (entry === new URL('./entry.mjs', import.meta.url).pathname) return false;

  const registration = await navigator.serviceWorker?.getRegistration();
  if (registration) {
    await registration.update();
    const worker = registration.installing ?? registration.waiting ?? registration.active;
    if (worker) await activateUpdate(worker);
  }
  // Another tab may have activated the newest worker while this page was open.
  return true;
}
