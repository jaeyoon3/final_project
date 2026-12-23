import test from 'node:test'
import assert from 'node:assert/strict'
import { applicationState, filterApplications, loadApplications } from '../src/domain/application/applicationSearch.js'

const ids = rows => rows.map(row => row.applicationId)
const row = applicationId => ({ applicationId })

test('search includes a single result on the last API page and forwards the same abort signal', async () => {
  const { signal } = new AbortController()
  const calls = []
  const list = Array.from({ length:41 }, (_,i) => row(i+1))
  list[40].companyName = 'LG 씨엔에스'
  const records = await loadApplications({
    async listApplications(page, requestSignal) {
      assert.equal(requestSignal, signal)
      calls.push(page)
      return { page, size:20, totalElements:list.length, items:list.slice(page*20, page*20+20) }
    },
  }, signal)
  assert.deepEqual(calls, [0,1,2])
  assert.deepEqual(records, list)
  assert.deepEqual(ids(filterApplications(records, { query:'lg씨엔에스' })), [41])
})

test('the loader accepts an empty account and deduplicates IDs across pages', async () => {
  const empty = await loadApplications({ listApplications:async () => ({ items:[], totalElements:0 }) })
  assert.deepEqual(empty, [])
  const results = await loadApplications({
    listApplications:async page => ({
      page, size:2, totalElements:3, items:(page ? [2,3] : [1,2]).map(row),
    }),
  })
  assert.deepEqual(ids(results), [1,2,3])
})

test('a short, repeated, misnumbered or stale API page cannot masquerade as complete results', async () => {
  for (const second of [
    { items:[row(3)] }, { items:[row(1),row(2)] }, { page:0 }, { totalElements:3 }, { size:4 },
    { items:[row(3),row(2)] }, { items:[row(3),row(null)] },
  ]) {
    const calls = []
    const library = {
      listApplications:async page => {
        calls.push(page)
        return { page, size:2, totalElements:4, items:[row(2*page+1),row(2*page+2)], ...(page ? second : {}) }
      },
    }
    await assert.rejects(loadApplications(library), /지원 목록/)
    assert.deepEqual(calls, [0,1])
  }
})

test('cancellation before and during a request prevents stale account records from being returned', async () => {
  const controller = new AbortController()
  let calls = 0
  const library = {
    async listApplications() {
      calls++
      controller.abort()
      return { items:[row(1)], totalElements:1 }
    },
  }
  await assert.rejects(loadApplications(library, controller.signal), { name:'AbortError' })
  await assert.rejects(loadApplications(library, controller.signal), { name:'AbortError' })
  assert.equal(calls, 1)
})

const records = Object.freeze([
  { applicationId:1, companyName:'삼성 전자', roleName:'백엔드 개발자', updatedAt:'2026-12-20T10:00:00',
    postingText:'Spring Boot\n기반 API 개발', documents:[{ fileName:'경력 기술서.PDF' }],
    keywords:['공시 분석'], recentIssues:['인프라 투자'],
    guides:[{ changeReasons:[] }, { changeReasons:['INPUT'] }] },
  { applicationId:2, companyName:'가온', roleName:'백엔드', updatedAt:'2026-12-21T10:00:00Z',
    postingText:null, guides:[], changeReasons:['INPUT'] },
  { applicationId:3, companyName:'가온', roleName:'프론트엔드', updatedAt:'2026-12-20T18:01:00+09:00',
    guides:[{ changeReasons:['INPUT'] }] },
  { applicationId:4, companyName:'하늘', roleName:'백엔드', updatedAt:'2026-12-20T10:00:00Z',
    guides:[{},{}], changeReasons:['COMPANY'] },
])

test('only the latest guide or application flags can set changed, and unanalysed records stay drafts', () => {
  assert.deepEqual(records.map(applicationState), ['ready','draft','changed','changed'])
  assert.equal(applicationState({}), 'draft')
  assert.deepEqual(ids(filterApplications(records, { status:'ready' })), [1])
  assert.deepEqual(ids(filterApplications(records, { status:'draft' })), [2])
  assert.deepEqual(ids(filterApplications(records, { status:'changed', query:'백엔드' })), [4])
})

test('all query terms must match the same row, allowing different fields, case and Korean spacing', () => {
  const query = '  삼성전자  백엔드개발 SPRINGboot\t경력기술서.pdf 공시분석 인프라투자  '.normalize('NFD')
  assert.deepEqual(ids(filterApplications(records, { query })), [1])
  assert.deepEqual(filterApplications(records, { query:'가온 공시분석' }), [])
  assert.deepEqual(filterApplications(records, { query:'삼성전자백엔드' }), [])
  assert.deepEqual(filterApplications(records, { query:'[' }), [])
})

test('sort is deterministic with tied dates, names or guide counts and never mutates the source', () => {
  assert.deepEqual(ids(filterApplications(records)), [2,4,1,3])
  assert.deepEqual(ids(filterApplications(records, { sort:'oldest' })), [3,1,4,2])
  assert.deepEqual(ids(filterApplications(records, { sort:'company' })), [2,3,1,4])
  assert.deepEqual(ids(filterApplications(records, { sort:'guides' })), [4,1,3,2])
  assert.deepEqual(ids(records), [1,2,3,4])
})
