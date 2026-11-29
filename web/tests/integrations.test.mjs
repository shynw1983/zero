import assert from 'node:assert/strict'
import test from 'node:test'
import {webdavTest, webdavPush, webdavPull, aiTest, aiExtract, aiBreakdown, navigationUrl, locate} from '../src/integrations.mjs'

const dav = {url: 'https://files.example.test/dav/zero/', username: '山田', password: 'sample'}
const ai = {baseUrl: 'https://model.example.test/v1', apiKey: 'sample', model: 'example'}
const options = callback => ({fetch: async (url, init) => {
  assert.equal(init.mode, 'cors')
  assert.equal(init.redirect, 'error')
  assert.equal(init.credentials, 'omit')
  return callback(new URL(url), init)
}})
const completion = content => Response.json({choices: [{message: {content}}]})
const noNetwork = () => assert.fail('Unexpected request')

test('WebDAV tests the directory and uses the native backup filename for UTF-8 PUT/GET', async () => {
  await webdavTest(dav, options((url, init) => {
    assert.equal(init.method, 'OPTIONS')
    assert.equal(url.pathname, '/dav/zero/')
    return new Response(null, {status: 405})
  }))
  const backup = {app: 'ZERO', schemaVersion: 7, tasks: []}
  await webdavPush(dav, backup, options((url, init) => {
    assert.equal(url.pathname, '/dav/zero/zero_backup.json')
    assert.equal(init.method, 'PUT')
    assert.deepEqual(JSON.parse(init.body), backup)
    assert.equal(Buffer.from(init.headers.Authorization.slice(6), 'base64').toString('utf8'), '山田:sample')
    return new Response(null, {status: 201})
  }))
  const restored = await webdavPull({...dav, url: 'https://files.example.test/custom.JSON?part=1'}, options((url, init) => {
    assert.equal(url.pathname, '/custom.JSON')
    assert.equal(url.search, '?part=1')
    assert.equal(init.method, 'GET')
    return Response.json(backup)
  }))
  assert.deepEqual(restored, backup)
})

test('WebDAV rejects invalid endpoints and propagates network, HTTP and parse errors', async () => {
  for (const url of ['http://files.example.test', 'https://x:y@files.example.test', '/backup',
    'https://files.example.test/a#fragment']) {
    await assert.rejects(webdavTest({...dav, url}, options(noNetwork)), {code:'config'})
  }
  await assert.rejects(webdavTest(dav, options(() => new Response(null, {status:401}))), {code:'http', status:401})
  await assert.rejects(webdavPull(dav, options(() => new Response('invalid'))), {code:'invalid'})
  await assert.rejects(webdavPush(dav, {}, options(() => {throw new TypeError('Failed to fetch')})), {code:'network'})
})

test('AI extraction returns editable Android-compatible drafts with independent subtasks and local dates', async () => {
  const note = {text:'会議資料の準備', locale:'ja', folderPaths:['仕事/会議'], image:new Blob(['example'], {type:'image/jpeg'})}
  const drafts = await aiExtract(ai, note, options((url, init) => {
    assert.equal(url.href, ai.baseUrl + '/chat/completions')
    assert.equal(init.headers.Authorization, 'Bearer sample')
    const {messages} = JSON.parse(init.body)
    const content = messages[1].content
    assert.equal(JSON.parse(content[0].text).context.locale, 'ja')
    assert.equal(content[1].image_url.url, 'data:image/jpeg;base64,ZXhhbXBsZQ==')
    return completion(JSON.stringify({tasks:[{title:' 資料を作成 ', folderPath:'会議', tags:['#資料','資料'], estimatedMinutes:35,
      dueDate:'2026-11-30 14:05', firstStep:'start', subtasks:[{title:'請求書を探す', dueDate:'2026-02-30'}],
      checklistItems:['- [ ] 金額','金額']}, {title:'   ' }]}))
  }))
  assert.equal(drafts.length, 1)
  assert.equal(drafts[0].folderPath, '仕事/会議')
  assert.equal(drafts[0].estimatedMinutes, 25)
  assert.equal(drafts[0].dueDateIso, '2026-11-30 14:05')
  assert.deepEqual(drafts[0].tags, ['資料'])
  assert.deepEqual(drafts[0].checklistItems, ['金額'])
  assert.equal(drafts[0].subtasks[0].dueDateIso, null)
  assert.equal(drafts[0].firstStep, null)
  drafts[0].title = '修正'
  assert.equal(drafts[0].title, '修正')
})

test('AI checks the model and parses fenced breakdowns, never sending arbitrary image URLs', async () => {
  const config = {...ai,baseUrl:ai.baseUrl + '/chat/completions/'}
  assert.equal(await aiTest(config, options(url => {
    assert.equal(url.pathname, '/v1/chat/completions')
    return completion('{"ok":true}')
  })), true)
  const breakdown = await aiBreakdown(ai,{title:'Trip',locale:'en'},options(() =>
    completion('```json\n{"subtasks":[{"title":"Book train","priority":2}],"firstStep":"Check fare"}\n```')))
  assert.equal(breakdown.subtasks[0].priority,2)
  assert.equal(breakdown.firstStep,'Check fare')
  await assert.rejects(aiExtract(ai,{image:'https://files.example.test/secret.jpeg'},options(noNetwork)),{code:'invalid'})
  await assert.rejects(aiExtract(ai,{text:' '},options(noNetwork)),{code:'invalid'})
  await assert.rejects(aiBreakdown(ai,{title:'Trip'},options(() => completion('invalid'))),{code:'invalid'})
})

test('navigation preserves WGS84 and escapes place labels; foreground location has explicit failure states', async () => {
  const place = {latitude:31.23,longitude:121.47,label:'A&B / 会議'}
  const amap = new URL(navigationUrl(place,'amap'))
  assert.equal(amap.searchParams.get('coordinate'),'wgs84')
  assert.equal(amap.searchParams.get('name'),place.label)
  assert.equal(amap.searchParams.get('position'),'121.47,31.23')
  assert.equal(new URL(navigationUrl(place,'apple')).searchParams.get('daddr'),'31.23,121.47')
  assert.equal(new URL(navigationUrl(place)).searchParams.get('destination'),'31.23,121.47')
  assert.throws(() => navigationUrl({...place,latitude:Infinity}),{code:'invalid'})
  await assert.rejects(locate({geolocation:null}),{code:'unsupported'})
  await assert.rejects(locate({geolocation:{getCurrentPosition:(_,fail) => fail()}}),{code:'geo'})
  const coords = {latitude:0,longitude:0,accuracy:15}
  assert.deepEqual(await locate({geolocation:{getCurrentPosition:success => success({coords})}}),coords)
})
