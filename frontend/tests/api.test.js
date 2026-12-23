import assert from 'node:assert/strict'
import test from 'node:test'
import { getCompany, originalLink, searchCompanies } from '../src/api/api.js'

test('search encodes a Korean name and omits the first cursor, then uses the returned token', async t => {
  const first = { items: [{ companyId: 9, name: '한 & A+전기' }], hasNext: true, nextCursor: 'xY_-4' }
  const last = { items: [], hasNext: false, nextCursor: null }
  const signal = new AbortController().signal
  const requests = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    requests.push(new URL(url, 'http://localhost'))
    assert.equal(options.signal, signal)
    assert.equal(options.method ?? 'GET', 'GET')
    return Response.json(requests.length === 1 ? first : last)
  })

  const page = await searchCompanies('  한 & A+전기  ', null, signal)
  assert.deepEqual(page, first)
  assert.deepEqual(await searchCompanies('한 & A+전기', page.nextCursor, signal), last)
  assert.equal(requests[0].pathname, '/api/v1/companies/scroll')
  const query = { keyword: '한 & A+전기', size: '10' }
  assert.deepEqual(Object.fromEntries(requests[0].searchParams), query)
  assert.deepEqual(Object.fromEntries(requests[1].searchParams), { ...query, cursor: 'xY_-4' })
})

test('LG CNS aliases use the registered DART name on the first and subsequent cursor requests', async t => {
  const keywords = []
  t.mock.method(globalThis, 'fetch', async url => {
    const params = new URL(url, 'http://localhost').searchParams
    keywords.push([params.get('keyword'), params.get('cursor')])
    return Response.json(params.has('cursor') ? {items:[],hasNext:false}
      : {items:[{companyId:123,name:'LG씨엔에스'}],hasNext:true,nextCursor:'opaque-42'})
  })
  for (const input of ['  LG CNS  ', 'lG cNs', 'LG씨엔에스', 'lg 씨엔에스', 'LGCNS', '엘지씨엔에스', '엘지 씨엔에스']) {
    const page = await searchCompanies(input)
    assert.equal(page.items[0].name, 'LG씨엔에스')
    await searchCompanies(input, page.nextCursor)
    assert.deepEqual(keywords.splice(0), [['LG씨엔에스', null], ['LG씨엔에스', 'opaque-42']])
  }
})

test('partial, extended and unrelated company names retain the original trimmed query', async t => {
  const received = []
  t.mock.method(globalThis, 'fetch', async url => {
    received.push(new URL(url, 'http://localhost').searchParams.get('keyword'))
    return Response.json({items:[], hasNext:false})
  })
  const names = ['LG', 'CNS', 'LG CN', 'LG CNS America', '엘지씨엔에스서비스', '한국LG씨엔에스',
    'LG-CNS', 'LG  CNS', '엘지 CNS', '씨엔에스', 'LG전자', '00126380']
  for (const input of names) await searchCompanies(' ' + input + ' ')
  assert.deepEqual(received, names)
})

test('detail preserves saved disclosures even after a failed refresh and only sends a GET', async t => {
  const detail = { company: { companyId: 7 }, refreshStatus: 'FAILED', disclosures: [{ sourceId: 3 }] }
  const request = t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, '/api/v1/companies/7')
    assert.equal(options.method ?? 'GET', 'GET')
    return Response.json(detail)
  })
  assert.deepEqual(await getCompany(7), detail)
  await assert.rejects(getCompany('7/refresh'), TypeError)
  assert.equal(request.mock.callCount(), 1)
})

test('errors distinguish an expired cursor from an empty search or an unavailable server', async t => {
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json(
    { field: 'cursor', code: 'ERR_INVALID_INPUT', message: '검색 조건을 확인해 주세요.' },
    { status: 400 },
  ))
  await assert.rejects(searchCompanies('기업', 'old'), { status: 400, field: 'cursor', code: 'ERR_INVALID_INPUT' })
  request.mock.mockImplementation(async () => new Response('Bad gateway', { status: 502 }))
  await assert.rejects(getCompany('7'), { status: 502 })
})

test('aborting a stale request keeps the AbortError for the caller', async t => {
  t.mock.method(globalThis, 'fetch', async (_, { signal }) => signal.throwIfAborted())
  await assert.rejects(getCompany(7, AbortSignal.abort()), { name: 'AbortError' })
})

test('original links prefer the stored text and only fall back to HTTPS DART filings', () => {
  const originalUrl = '/api/v1/companies/7/disclosures/3/original'
  const sourceUrl = 'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260310002820'
  assert.equal(originalLink({ originalUrl, sourceUrl }), originalUrl + '?download=false')
  assert.equal(originalLink({ originalUrl: '//other.test/file', sourceUrl }), sourceUrl)
  assert.equal(originalLink({ sourceUrl: 'http://dart.fss.or.kr/dsaf001/main.do?rcpNo=1' }), null)
  assert.equal(originalLink({ sourceUrl: 'https://dart.fss.or.kr.other.test/dsaf001/main.do?rcpNo=1' }), null)
  assert.equal(originalLink({ originalUrl: '/api/auth/login', sourceUrl: 'javascript:void(0)' }), null)
  assert.equal(originalLink({}), null)
})
