export function pushSupported() {
  return typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window;
}

export function urlBase64ToUint8Array(base64String = '') {
  const padded = String(base64String).replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (String(base64String).length % 4)) % 4);
  const raw = atob(padded);
  const bytes = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i += 1) bytes[i] = raw.charCodeAt(i);
  return bytes;
}

// The worker can read this binding while every app tab is closed.
const bindingCache = 'zero-push-binding-v1';
const bindingKey = '/_push-owner';

function withPushLock(action) {
  return navigator.locks ? navigator.locks.request(bindingCache, action) : action();
}

async function forgetBinding() {
  const cache = await caches.open(bindingCache);
  await cache.delete(bindingKey);
}

async function discardSubscription(reg, sub, rpc) {
  try {
    for (const notification of await reg?.getNotifications() ?? []) notification.close();
  } catch { /* Notification cleanup and browser unsubscription can fail independently. */ }
  if (!sub) return;
  const endpoint = sub.endpoint;
  try {
    await sub.unsubscribe();
  } finally {
    if (rpc) await rpc('unregister_push', {sub_endpoint:endpoint}).catch(()=>{});
  }
}

const deviceTimeZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';

async function registerBound(sub, rpc, zone) {
  const {keys} = sub.toJSON();
  await rpc('register_bound_push', {sub_endpoint:sub.endpoint, sub_p256dh:keys?.p256dh || '',
    sub_auth:keys?.auth || '', sub_user_agent:navigator.userAgent || '', sub_time_zone:zone});
}

export async function restoreWebPush(accountId, rpc, currentAccount) {
  if (!pushSupported()) return false;
  return withPushLock(async () => {
    const reg = await navigator.serviceWorker.getRegistration();
    if (!reg) return false;
    const sub = await reg.pushManager.getSubscription();
    const cache = await caches.open(bindingCache);
    const binding = await (await cache.match(bindingKey))?.json();
    if (sub && binding?.owner === accountId && binding.endpoint === sub.endpoint) {
      const zone = deviceTimeZone();
      if (rpc && binding.zone !== zone && currentAccount() === accountId) {
        try { await registerBound(sub,rpc,zone); }
        catch { return currentAccount() === accountId; }
        if (currentAccount() !== accountId) {
          await forgetBinding();
          await discardSubscription(reg,sub);
          return false;
        }
        await cache.put(bindingKey,new Response(JSON.stringify({...binding,zone})));
      }
      return true;
    }
    if (sub || binding) {
      await forgetBinding();
      await discardSubscription(reg, sub);
    }
    return false;
  });
}

export async function subscribeWebPush(vapidPublicKey, rpc, accountId, currentAccount) {
  if (!pushSupported()) throw new Error('push_unsupported');
  if (!vapidPublicKey) throw new Error('push_unconfigured');
  const permission = Notification.permission === 'granted' ? 'granted' : await Notification.requestPermission();
  if (permission !== 'granted') throw new Error('web_alert_blocked');
  const reg = await navigator.serviceWorker.ready;
  return withPushLock(async () => {
    if (!accountId || accountId !== currentAccount()) throw new Error('cloud_auth_error');
    const cache = await caches.open(bindingCache);
    let sub = await reg.pushManager.getSubscription();
    const binding = await (await cache.match(bindingKey))?.json();
    if (sub && (binding?.owner !== accountId || binding.endpoint !== sub.endpoint)) {
      await forgetBinding();
      await discardSubscription(reg, sub);
      sub = null;
    }
    sub ??= await reg.pushManager.subscribe({
      userVisibleOnly:true, applicationServerKey:urlBase64ToUint8Array(vapidPublicKey)
    });
    const zone = deviceTimeZone();
    await registerBound(sub,rpc,zone);
    if (accountId !== currentAccount()) {
      await forgetBinding();
      await discardSubscription(reg, sub);
      throw new Error('cloud_auth_error');
    }
    await cache.put(bindingKey, new Response(JSON.stringify({owner:accountId, endpoint:sub.endpoint, zone})));
    return sub;
  });
}

export async function unsubscribeWebPush(rpc) {
  if (!pushSupported()) return;
  return withPushLock(async () => {
    try {
      await forgetBinding();
    } finally {
      const reg = await navigator.serviceWorker.getRegistration();
      const sub = await reg?.pushManager.getSubscription();
      await discardSubscription(reg, sub, rpc);
    }
  });
}
