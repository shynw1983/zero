// Task coordinates stay in WGS84. Mainland coverage comes from the same offline
// Natural Earth rings as AtlasMainlandBoundary on Android.
export function insideMainland(point, rings) {
  if (!point || point.latitude < 17.5 || point.latitude > 54 || point.longitude < 73 || point.longitude > 136) return false
  let inside = false
  const {latitude, longitude} = point
  for (const ring of rings) {
    for (let i = 0, j = ring.length - 2; i < ring.length; j = i, i += 2) {
      const y = ring[i + 1], prevY = ring[j + 1]
      if ((y > latitude) !== (prevY > latitude) &&
          longitude < ring[i] + (ring[j] - ring[i]) * (latitude - y) / (prevY - y)) inside = !inside
    }
  }
  return inside
}

let lastCamera
let boundary
function mainlandBoundary() {
  boundary ??= fetch('/atlas_mainland_boundary.json').then(async response => {
    if (!response.ok) throw new Error('boundary')
    const {rings} = await response.json()
    if (!Array.isArray(rings) || !rings.length) throw new Error('boundary')
    return rings
  }).catch(() => { boundary = undefined; return [] })
  return boundary
}

function coordinates(point) {
  return point && Number.isFinite(point.latitude) && Math.abs(point.latitude) <= 90 &&
    Number.isFinite(point.longitude) && Math.abs(point.longitude) <= 180
}

export function atlasProvider(prefs, inMainland) {
  const amap = prefs.amapConsent === true && !!prefs.amapKey?.trim()
  if (amap && (prefs.mapProvider === 'amap' || (prefs.autoMainland !== false && inMainland))) return 'amap'
  if (prefs.mapProvider === 'mapbox' && prefs.mapboxToken?.trim().startsWith('pk.')) return 'mapbox'
  return 'google'
}

export function googleEmbed(point, route = [], language) {
  const pair = p => p.latitude + ',' + p.longitude
  const params = route.length > 1
    ? new URLSearchParams({saddr: pair(route[0]), daddr: route.slice(1).map(pair).join(' to:'), dirflg:'w', output:'embed'})
    : new URLSearchParams({q:pair(point), z:'15', output:'embed'})
  if (language) params.set('hl',language)
  return 'https://www.google.com/maps?' + params
}

function iframe(title, sandbox) {
  const el = document.createElement('iframe')
  el.title = title
  el.width = '100%'
  el.height = '340'
  el.style.cssText = 'display:block;border:0;border-radius:8px;width:100%'
  el.referrerPolicy = 'strict-origin-when-cross-origin'
  if (sandbox) el.setAttribute('sandbox', sandbox)
  return el
}

// The cleanup function removes message listeners and map contexts (also during asynchronous loading).
export function mountAtlas(container, {places = [], selectedId, prefs = {}, deviceLocation, centerOnDevice, route = [], dark = false, threeD = true, title = 'ATLAS', onSelect, onError}) {
  // Send only the minimum display data to mapping providers.
  places = places.filter(coordinates).map(({id, label, latitude, longitude, taskCount}) => ({id, label, latitude, longitude,
    taskCount: Number.isSafeInteger(taskCount) && taskCount > 0 ? taskCount : 1}))
  const selected = places.find(p => p.id === selectedId) ?? places[0]
  route = route.filter(coordinates).slice(0,7).map(({latitude,longitude})=>({latitude,longitude}))
  const here = coordinates(deviceLocation) ? deviceLocation : null
  const center = (centerOnDevice ? here : null) ?? selected ?? here ?? {latitude:35.6812, longitude:139.7671}
  const language = globalThis.document?.documentElement?.lang || 'en'
  let stopped = false
  let frame, listener, timeout, port
  const pending = new AbortController()

  function clearChannel() {
    if (listener) window.removeEventListener('message', listener)
    clearTimeout(timeout)
    port?.close()
    listener = port = timeout = null
  }

  function showGoogle() {
    clearChannel()
    container.setAttribute?.('data-map-mode','google')
    frame = iframe(title)
    frame.src = googleEmbed(center, route, language)
    container.replaceChildren(frame)
  }

  async function fallback(provider) {
    clearChannel()
    if (stopped) return
    if (provider === 'mapbox') {
      // Domain-restricted tokens need a referrer which opaque sandbox frames
      // cannot send. Check the style in the app origin before using Mapbox's
      // cross-origin, interactive hosted view for that case.
      const style = prefs.mapStyle === 'satellite' ? 'standard-satellite' : 'standard'
      const url = new URL('https://api.mapbox.com/styles/v1/mapbox/' + style)
      url.searchParams.set('access_token', prefs.mapboxToken.trim())
      try {
        const response = await fetch(url, {credentials:'omit', referrerPolicy:'strict-origin-when-cross-origin', signal:pending.signal})
        if (stopped) return
        if (response.ok) {
          const hosted = iframe(title)
          url.pathname += '.html'
          url.searchParams.set('title','false')
          url.searchParams.set('mapboxGLVersion','3.15.0')
          url.hash = '14/' + center.latitude + '/' + center.longitude
          hosted.src = url.href
          frame = hosted
          container.setAttribute?.('data-map-mode','hosted')
          container.replaceChildren(hosted)
          return
        }
      } catch { if (stopped) return }
    }
    showGoogle()
    onError?.(provider)
  }

  function showSdk(provider, rings) {
    const cameraKey = [provider,selected?.id || '',center.latitude,center.longitude,!!centerOnDevice].join('|')
    frame = iframe(title, 'allow-scripts')
    frame.src = '/map-frame.html'
    // Use one transferred port. Once bootstrapped, a third-party script never
    // gets another channel or another provider's settings from the parent.
    listener = event => {
      if (event.source !== frame.contentWindow || event.origin !== 'null' || event.data !== 'zero-atlas-ready') return
      window.removeEventListener('message', listener)
      listener = null
      const channel = new MessageChannel()
      port = channel.port1
      port.onmessage = ({data}) => {
        if (stopped || !data) return
        if (data.type === 'selected' && places.some(p => p.id === data.id)) onSelect?.(data.id)
        if (data.type === 'loaded') {
          container.setAttribute?.('data-map-mode','sdk')
          clearTimeout(timeout)
        }
        // Preserve manual pan/zoom when a display preference is changed.
        // AMap's camera is SDK-local GCJ-02. Never reuse it on another provider.
        if (data.type === 'camera' && coordinates(data) && Number.isFinite(data.zoom) &&
            data.zoom >= 0 && data.zoom <= 24 && Number.isFinite(data.bearing)) {
          lastCamera = {key:cameraKey, latitude:data.latitude, longitude:data.longitude, zoom:data.zoom, bearing:data.bearing}
        }
        if (data.type === 'failed') void fallback(provider)
      }
      const displayPoint = point => ({...point, mainland: provider === 'amap' && insideMainland(point, rings)})
      const options = provider === 'amap'
        ? {key:prefs.amapKey.trim(), securityCode:prefs.amapSecurityCode?.trim() || ''}
        : {token:prefs.mapboxToken.trim(), satellite:prefs.mapStyle === 'satellite'}
      frame.contentWindow.postMessage({type:'zero-atlas-init', provider, options, language, dark:!!dark, threeD:!!threeD,
        camera:lastCamera?.key===cameraKey ? lastCamera : null, center:displayPoint(
        {latitude:center.latitude,longitude:center.longitude}), places:places.map(displayPoint),
        route:route.map(displayPoint), selectedId:selected?.id}, '*', [channel.port2])
    }
    window.addEventListener('message', listener)
    timeout = setTimeout(() => { void fallback(provider) }, 22_000)
    container.replaceChildren(frame)
  }

  async function start() {
    let rings = []
    if (prefs.amapConsent && prefs.amapKey?.trim()) rings = await mainlandBoundary()
    if (stopped) return
    const inRegion = insideMainland(center, rings) || insideMainland(selected,rings) || insideMainland(here,rings)
    const provider = atlasProvider(prefs, inRegion)
    container.setAttribute?.('data-provider',provider)
    if (provider === 'amap' && !rings.length) { await fallback(provider); return }
    if (provider === 'google') showGoogle()
    else showSdk(provider, rings)
  }
  void start()
  return () => {
    stopped = true
    clearChannel()
    pending.abort()
    frame?.remove()
  }
}
