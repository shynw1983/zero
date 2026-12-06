const NAME='zero2do-@@HASH@@';
const FILES=@@FILES@@;
self.addEventListener('install',event=>{
  event.waitUntil(caches.open(NAME).then(cache=>cache.addAll(FILES)));
});
// A release activates after the tabs using the previous bundle close.
self.addEventListener('message',event=>{
  if(event.data==='zero-apply-update')event.waitUntil(self.skipWaiting());
});
self.addEventListener('activate',event=>event.waitUntil((async()=>{
  for(const key of await caches.keys()) if(key.startsWith('zero2do-') && key!==NAME) await caches.delete(key);
  await self.clients.claim();
})()));
self.addEventListener('fetch',event=>{
  const url=new URL(event.request.url);
  if(event.request.method!=='GET' || url.origin!==location.origin) return;
  const loginPage=url.pathname==='/login/' || url.pathname==='/login';
  const key=event.request.mode==='navigate' && loginPage ? '/' : url.pathname;
  if(!FILES.includes(key)) return;
  event.respondWith(caches.open(NAME).then(async cache=>(await cache.match(key)) || fetch(event.request)));
});
self.addEventListener('push',event=>{
  const display = async () => {
    const cache = await caches.open('zero-push-binding-v1');
    const binding = await (await cache.match('/_push-owner'))?.json();
    if (!binding?.owner) return;
    const data = event.data?.json();
    const owner = /^(?:task|event):([^:]+):/.exec(data?.tag || '')?.[1];
    if (owner !== binding.owner) return;
    const sub = await self.registration.pushManager.getSubscription();
    if (!sub || sub.endpoint !== binding.endpoint) return;
    await self.registration.showNotification(data.title || 'ZERO', {
      body:data.body || '', icon:'/art/icon-192.png', badge:'/art/icon-192.png',
      tag:data.tag, data:{url:data.url || '/'}
    });
  };
  event.waitUntil(self.navigator.locks ? self.navigator.locks.request('zero-push-binding-v1',display) : display());
});
self.addEventListener('notificationclick',event=>{
  event.notification.close();
  const target=new URL(event.notification.data?.url||'/',self.location.origin).href;
  event.waitUntil(self.clients.matchAll({type:'window',includeUncontrolled:true}).then(clients=>{
    for(const client of clients) {
      if(client.url.startsWith(self.location.origin) && 'focus' in client) {
        return client.navigate(target).catch(()=>client).then(()=>client.focus());
      }
    }
    return self.clients.openWindow(target);
  }));
});
