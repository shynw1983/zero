// Network adapters are opt-in. Calling code owns user consent, review and persistence.
class IntegrationError extends Error {
  constructor(code, status) {
    super(code)
    this.code = code
    if (status !== undefined) this.status = status
  }
}

function httpsEndpoint(value) {
  let url
  try { url = new URL(value) } catch { throw new IntegrationError('config') }
  if (url.protocol !== 'https:' || url.username || url.password || url.hash) {
    throw new IntegrationError('config')
  }
  return url
}

async function request(url, init, options = {}, read = () => true, allowedStatuses = []) {
  const controller = new AbortController()
  const cancel = () => controller.abort()
  const timer = setTimeout(cancel, options.timeoutMs ?? 60_000)
  options.signal?.addEventListener('abort', cancel, {once: true})
  if (options.signal?.aborted) cancel()
  try {
    const response = await (options.fetch ?? globalThis.fetch)(url.href, {
      ...init,
      mode: 'cors', redirect: 'error', credentials: 'omit',
      cache: 'no-store', referrerPolicy: 'no-referrer', signal: controller.signal
    })
    if (!response.ok && !allowedStatuses.includes(response.status)) {
      throw new IntegrationError('http', response.status)
    }
    return await read(response)
  } catch (error) {
    if (options.signal?.aborted) throw options.signal.reason ?? error
    if (error instanceof IntegrationError) throw error
    if (error instanceof SyntaxError) throw new IntegrationError('invalid')
    throw new IntegrationError('network')
  } finally {
    clearTimeout(timer)
    options.signal?.removeEventListener('abort', cancel)
  }
}

function base64(bytes) {
  // Keep allocations and argument lists bounded on iOS.
  const chunks = []
  for (let offset = 0; offset < bytes.length; offset += 0x6000) {
    chunks.push(btoa(String.fromCharCode(...bytes.subarray(offset, offset + 0x6000))))
  }
  return chunks.join('')
}

function davRequest(config, method, options, backup) {
  if (!config?.username?.trim() || config.username.includes(':')) throw new IntegrationError('config')
  const url = httpsEndpoint(config.url)
  if (method !== 'OPTIONS' && !/\.json\/?$/i.test(url.pathname)) {
    url.pathname = url.pathname.replace(/\/+$/, '') + '/zero_backup.json'
  }
  const bytes = new TextEncoder().encode(config.username + ':' + (config.password ?? ''))
  const headers = {Authorization: 'Basic ' + base64(bytes)}
  const init = {method, headers}
  if (method === 'PUT') {
    if (!backup || typeof backup !== 'object' || Array.isArray(backup)) throw new IntegrationError('invalid')
    headers['Content-Type'] = 'application/json; charset=utf-8'
    init.body = JSON.stringify(backup)
  }
  return request(url, init, options, method === 'GET' ? response => response.json() : undefined,
    method === 'OPTIONS' ? [405] : [])
}

export async function webdavTest(config, options) { return davRequest(config, 'OPTIONS', options) }
export async function webdavPush(config, backup, options) { return davRequest(config, 'PUT', options, backup) }
export async function webdavPull(config, options) { return davRequest(config, 'GET', options) }

const cleanText = value => typeof value === 'string' ? value.trim() : ''
function textList(values, prefix) {
  if (!Array.isArray(values)) return []
  return [...new Set(values.map(value => cleanText(value).replace(prefix, '').trim()).filter(Boolean))]
}
function estimatedMinutes(value) {
  const minutes = Number(value)
  if (!Number.isFinite(minutes) || minutes <= 0) return null
  if (minutes <= 10) return 5
  if (minutes <= 40) return 25
  return minutes <= 90 ? 60 : 120
}
function validDue(value) {
  if (typeof value !== 'string') return null
  const match = /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2}))?$/.exec(value.trim())
  if (!match) return null
  const [, year, month, day, hours = '00', minutes = '00'] = match
  const date = new Date(Date.UTC(+year, +month - 1, +day))
  if (date.getUTCMonth() !== +month - 1 || date.getUTCDate() !== +day || +hours >= 24 || +minutes >= 60) return null
  return value.trim()
}
function draftFields(item) {
  return {
    title: cleanText(item?.title),
    tags: textList(item?.tags, /^#/),
    dueDateIso: validDue(item?.dueDate ?? item?.dueDateIso),
    priority: [1, 2, 3].includes(Number(item?.priority)) ? Number(item.priority) : 4,
    estimatedMinutes: estimatedMinutes(item?.estimatedMinutes)
  }
}
function steps(item) {
  return {
    firstStep: cleanText(item.firstStep).slice(0, 36) || null,
    estimatedMinutes: estimatedMinutes(item.estimatedMinutes),
    subtasks: (Array.isArray(item.subtasks) ? item.subtasks : []).map(draftFields).filter(draft => draft.title),
    checklistItems: textList(item.checklistItems, /^(?:- \[ \]\s*|-\s+|•\s+|☐\s*)/)
  }
}
function folderPath(raw, existing = []) {
  const path = cleanText(raw).replace(/^\/+|\/+$/g, '').toLowerCase()
  if (!path) return null
  const folders = existing.map(value => cleanText(value).replace(/^\/+|\/+$/g, '')).filter(Boolean)
  const exact = folders.find(folder => folder.toLowerCase() === path)
  if (exact) return exact
  const line = path.split('/').at(-1)
  const siblings = folders.filter(folder => folder.toLowerCase().split('/').at(-1) === line)
  return siblings.length === 1 ? siblings[0] : null
}

async function imageContent(image) {
  if (!(image instanceof Blob) || image.size === 0 || !['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(image.type)) {
    throw new IntegrationError('invalid')
  }
  const data = base64(new Uint8Array(await image.arrayBuffer()))
  return {type: 'image_url', image_url: {url: 'data:' + image.type + ';base64,' + data, detail: 'high'}}
}

async function chat(config, system, content, options) {
  if (!cleanText(config?.apiKey) || !cleanText(config?.model)) throw new IntegrationError('config')
  const url = httpsEndpoint(config.baseUrl)
  const base = url.pathname.replace(/\/+$/, '')
  url.pathname = base.endsWith('/chat/completions') ? base : base + '/chat/completions'
  const json = await request(url, {
    method: 'POST', headers: {Authorization: 'Bearer ' + config.apiKey.trim(), 'Content-Type': 'application/json'},
    body: JSON.stringify({model: config.model.trim(), response_format: {type: 'json_object'},
      messages: [{role: 'system', content: system}, {role: 'user', content}]})
  }, options, response => response.json())
  const reply = json?.choices?.[0]?.message?.content
  if (typeof reply !== 'string') throw new IntegrationError('invalid')
  try { return JSON.parse(reply.trim().replace(/^```(?:json)?\s*|\s*```$/gi, '')) }
  catch { throw new IntegrationError('invalid') }
}

function contextFor(input) {
  const date = new Date()
  const localDate = [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-')
  return {
    locale: input.locale || 'en', today: localDate,
    folderPaths: input.folderPaths ?? [], tagPaths: input.tagPaths ?? []
  }
}

const draftSchema = 'Task fields: title, description, folderPath (exact existing path or null), tags (array), dueDate (local YYYY-MM-DD or YYYY-MM-DD HH:mm or null), priority (1 urgent to 4 none), firstStep (optional tiny physical action), estimatedMinutes (5, 25, 60, 120 or null), subtasks (distinct prerequisites with title, tags, dueDate, priority and estimatedMinutes), checklistItems (strings for same-sitting checks). Do not infer a deadline when none is given. Return concise actionable text in the requested locale.'

export async function aiExtract(config, input, options) {
  const text = cleanText(input?.text)
  if (!text && !input?.image) throw new IntegrationError('invalid')
  const prompt = 'Extract tasks from the supplied note or image. Return JSON {"tasks":[...]}. ' + draftSchema
  const message = JSON.stringify({context: contextFor(input), note: text})
  const content = input.image ? [{type: 'text', text: message}, await imageContent(input.image)] : message
  const json = await chat(config, prompt, content, options)
  const items = Array.isArray(json) ? json : json?.tasks ?? (typeof json?.title === 'string' ? [json] : null)
  if (!Array.isArray(items)) throw new IntegrationError('invalid')
  return items.filter(item => cleanText(item?.title)).map(item => {
    const breakdown = steps(item)
    return {...draftFields(item), description: cleanText(item.description),
      folderPath: folderPath(item.folderPath, input.folderPaths), ...breakdown,
      firstStep: breakdown.subtasks.length ? null : breakdown.firstStep}
  })
}

export async function aiBreakdown(config, input, options) {
  if (!cleanText(input?.title)) throw new IntegrationError('invalid')
  const prompt = 'Break down the supplied task. Return a JSON object with firstStep, estimatedMinutes, subtasks and checklistItems. ' + draftSchema
  const content = JSON.stringify({context: contextFor(input), title: input.title, description: input.description ?? ''})
  const result = await chat(config, prompt, content, options)
  if (!result || typeof result !== 'object' || !['firstStep', 'estimatedMinutes', 'subtasks', 'checklistItems'].some(key => key in result)) throw new IntegrationError('invalid')
  return steps(result)
}

export async function aiTest(config, options) {
  const result = await chat(config, 'Return only the JSON object {"ok":true}.', 'Ping', options)
  if (result?.ok !== true) throw new IntegrationError('invalid')
  return true
}

export function navigationUrl(place, provider = 'google') {
  const {latitude, longitude, label} = place ?? {}
  if (!Number.isFinite(latitude) || Math.abs(latitude) > 90 ||
      !Number.isFinite(longitude) || Math.abs(longitude) > 180) throw new IntegrationError('invalid')
  const destination = latitude + ',' + longitude
  let url, args
  switch (provider) {
    case 'amap':
      url = 'https://uri.amap.com/marker'
      args = {position: longitude + ',' + latitude, coordinate: 'wgs84', name: label ?? '', src: 'ZERO'}
      break
    case 'apple':
      url = 'https://maps.apple.com/'
      args = {daddr: destination, dirflg: 'w'}
      break
    case 'google':
      url = 'https://www.google.com/maps/dir/'
      args = {api: '1', destination, travelmode: 'walking'}
      break
    default: throw new IntegrationError('config')
  }
  return url + '?' + new URLSearchParams(args)
}

export async function locate({geolocation = globalThis.navigator?.geolocation} = {}) {
  if (!geolocation) throw new IntegrationError('unsupported')
  return new Promise((resolve, reject) => geolocation.getCurrentPosition(
    ({coords: {latitude, longitude, accuracy}}) => resolve({latitude, longitude, accuracy}),
    () => reject(new IntegrationError('geo')),
    {enableHighAccuracy: true, maximumAge: 60_000, timeout: 15_000}
  ))
}

export async function searchWebPlaces(query, {locale = 'en', limit = 6, ...options} = {}) {
  const q = cleanText(query)
  if (!q) return []
  const url = new URL('https://nominatim.openstreetmap.org/search')
  url.searchParams.set('format', 'jsonv2')
  url.searchParams.set('addressdetails', '1')
  url.searchParams.set('limit', String(limit))
  url.searchParams.set('accept-language', locale || 'en')
  url.searchParams.set('q', q)
  const raw = await request(url, {method: 'GET', headers: {Accept: 'application/json'}}, {...options, timeoutMs: options.timeoutMs ?? 8_000}, r => r.json())
  if (!Array.isArray(raw)) return []
  return raw.map(item => {
    const latitude = Number(item.lat), longitude = Number(item.lon)
    if (!Number.isFinite(latitude) || !Number.isFinite(longitude)) return null
    const address = cleanText(item.display_name)
    const rawName = cleanText(item.name)
    const firstPart = address.split(',').map(s => s.trim()).find(Boolean) ?? ''
    const label = (rawName && !/^\d[\d\-]*$/.test(rawName)) ? rawName : (firstPart || q)
    return {label, address: address || label, latitude, longitude}
  }).filter(Boolean)
}
