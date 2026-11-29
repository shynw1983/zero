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
