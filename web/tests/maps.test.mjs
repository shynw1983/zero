import test from 'node:test'
import {strict as assert} from 'node:assert'
import {readFileSync} from 'node:fs'
import {createHash} from 'node:crypto'
import {atlasProvider, insideMainland, googleEmbed, mountAtlas} from '../src/maps.mjs'

const {rings} = JSON.parse(readFileSync(new URL('../../app/src/main/res/raw/atlas_mainland_boundary.json',import.meta.url)))

test('ATLAS uses the Android multi-ring mainland geometry for places and device location', () => {
  for (const [latitude, longitude, expected] of [[31.23,121.47,true],[20.02,110.35,true],[25.03,121.57,false],[35.68,139.76,false],[37.56,126.98,false],[0,0,false]]) {
    assert.equal(insideMainland({latitude,longitude}, rings), expected)
  }
})

test('AMap requires a web key and consent; region override can be disabled', () => {
  const prefs = {mapProvider:'mapbox',mapboxToken:'pk.sample',amapKey:'web-key'}
  assert.equal(atlasProvider(prefs,true),'mapbox')
  assert.equal(atlasProvider({...prefs,amapConsent:true},true),'amap')
  assert.equal(atlasProvider({...prefs,amapConsent:true,autoMainland:false},true),'mapbox')
  assert.equal(atlasProvider({...prefs,amapConsent:true},false),'mapbox')
  assert.equal(atlasProvider({mapProvider:'amap'},true),'google')
  assert.equal(atlasProvider({mapProvider:'mapbox',mapboxToken:'sk.invalid'},false),'google')
})

test('Google map uses a coordinate embed and sends no task text or API key', () => {
  const url=new URL(googleEmbed({latitude:31.23,longitude:121.47,label:'a private label'}))
  assert.equal(url.origin,'https://www.google.com')
  assert.equal(url.searchParams.get('q'),'31.23,121.47')
  assert.equal(url.searchParams.get('output'),'embed')
  assert.equal(url.searchParams.size,3)
})

test('sandbox map document permits only its unchanged inline script hash', () => {
  const source = readFileSync(new URL('../src/map-frame.html',import.meta.url),'utf8')
  const script = source.match(/<script>([\s\S]*?)<\/script>/)[1]
  const hash = createHash('sha256').update(script).digest('base64')
  assert.ok(source.includes("script-src 'sha256-" + hash + "'"))
  assert.doesNotThrow(() => new Function(script))
})

test('SDK frames receive only their own settings through an opaque sandbox and authenticated port', {timeout:4000}, async t => {
  const listeners = new Map()
  let frame
  t.mock.method(globalThis, 'setTimeout', () => 1)
  const windowDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'window')
  const documentDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'document')
  Object.defineProperty(globalThis,'window',{configurable:true,value:{
    addEventListener:(event,listener) => listeners.set(event,listener),
    removeEventListener:(event,listener) => { if (listeners.get(event)===listener) listeners.delete(event) }
  }})
  let payload, channel, target, acknowledge
  const selected = new Promise(resolve => { acknowledge = resolve })
  Object.defineProperty(globalThis,'document',{configurable:true,value:{
    createElement:() => ({style:{},setAttribute(k,v){this[k]=v},remove(){},
      contentWindow:{postMessage:(data,origin,ports) => { payload=data;target=origin;channel=ports[0] }}})
  }})
  t.after(() => {
    channel?.close()
    if (windowDescriptor) Object.defineProperty(globalThis,'window',windowDescriptor)
    else delete globalThis.window
    if (documentDescriptor) Object.defineProperty(globalThis,'document',documentDescriptor)
    else delete globalThis.document
  })
  const cleanup = mountAtlas({replaceChildren(el){frame=el}}, {
    prefs:{mapProvider:'mapbox',mapboxToken:'pk.test',amapKey:'unrelated',apiKey:'unrelated'},
    places:[{id:'p',latitude:0,longitude:0,label:'place',privateNote:'unrelated'}],
    selectedId:'p',onSelect:acknowledge
  })
  t.after(cleanup)
  assert.equal(frame.sandbox,'allow-scripts')
  const ready = {data:'zero-atlas-ready', source:frame.contentWindow, origin:'null'}
  const listener = listeners.get('message')
  listener({...ready, source:{}})
  listener({...ready, origin:'https://wrong.example.test'})
  assert.equal(payload,undefined)
  listener(ready)
  assert.equal(target,'*')
  assert.deepEqual(payload.options,{token:'pk.test',satellite:false})
  assert.ok(!JSON.stringify(payload).includes('unrelated'))
  assert.ok(!listeners.has('message'))
  channel.postMessage({type:'selected',id:'invented'})
  channel.postMessage({type:'selected',id:'p'})
  assert.equal(await selected,'p')
})
