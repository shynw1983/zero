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

export async function getPushSubscription() {
  if (!pushSupported()) return null;
  try {
    const reg = await navigator.serviceWorker.ready;
    return await reg.pushManager.getSubscription();
  } catch {
    return null;
  }
}

export async function subscribeWebPush(vapidPublicKey, rpc) {
  if (!pushSupported()) throw new Error('push_unsupported');
  if (!vapidPublicKey) throw new Error('push_unconfigured');
  const permission = Notification.permission === 'granted' ? 'granted' : await Notification.requestPermission();
  if (permission !== 'granted') throw new Error('web_alert_blocked');
  const reg = await navigator.serviceWorker.ready;
  let sub = await reg.pushManager.getSubscription();
  if (!sub) {
    sub = await reg.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: urlBase64ToUint8Array(vapidPublicKey)
    });
  }
  const json = sub.toJSON();
  await rpc('register_push', {
    sub_endpoint: json.endpoint || sub.endpoint,
    sub_p256dh: json.keys?.p256dh || '',
    sub_auth: json.keys?.auth || '',
    sub_user_agent: navigator.userAgent || ''
  });
  return sub;
}

export async function unsubscribeWebPush(rpc) {
  const sub = await getPushSubscription();
  if (!sub) return false;
  await rpc('unregister_push', { sub_endpoint: sub.endpoint }).catch(() => {});
  await sub.unsubscribe();
  return true;
}
