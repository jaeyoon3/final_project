import test from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as settle } from 'node:timers/promises'
import { effectScope, ref } from 'vue'
import { useCompanyCalendar } from '../src/composables/useCompanyCalendar.js'
import { useCompanyDisclosures } from '../src/composables/useCompanyDisclosures.js'
import { useReportChanges } from '../src/composables/useReportChanges.js'

test('both refresh actions retry a failed comparison even with unchanged receipts', async t => {
  const company = {companyId:88195, name:'예스24', corpCode:'00362858'}
  const reports = ['20261116001972','20261111000446'].map((rceptNo, i) => ({
    rceptNo, publishedOn:i ? '2026-11-11' : '2026-11-16',
    title:i ? '[기재정정]반기보고서 (2026.06)' : '분기보고서 (2026.09)',
    sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + rceptNo,
  }))
  let calls = 0, failDetail = false
  t.mock.method(globalThis, 'fetch', async url => {
    if (url.includes('/changes?')) {
      calls++
      return calls < 3 ? Response.json({}, {status:502}) :
        Response.json({status:'NO_MATCH', current:reports[0], previous:reports[1], highlights:[], issues:[]})
    }
    if (url.includes('/calendar')) return Response.json({year:Number(new URL(url,'http://localhost').searchParams.get('year')),disclosures:reports})
    return Response.json({company,refreshStatus:failDetail?'FAILED':'CACHED',disclosures:[]})
  })
  const scope = effectScope()
  t.after(() => scope.stop())
  const state = scope.run(() => useCompanyDisclosures(company))
  await settle()
  const changes = scope.run(() => useReportChanges({
    companyId:company.companyId, get year(){return state.year.value},
    get calendar(){return state.calendar.value}, get rows(){return state.rows.value},
  }))
  await settle()
  assert.equal(changes.failed.value, true)
  await state.load(true)
  await settle()
  assert.equal(state.noticeError.value, false)
  assert.equal(changes.failed.value, true)
  assert.equal(calls, 2)
  await state.loadYear(true)
  await settle()
  assert.equal(calls, 3)
  assert.equal(changes.failed.value, false)
  assert.equal(changes.current.value.rceptNo, reports[0].rceptNo)
  failDetail = true
  await state.load(true)
  assert.equal(state.noticeError.value, true)
})

test('company detail stays in the loading view until the requested year is ready, even with a saved excerpt', async t => {
  const company = {companyId:96680, name:'국민은행', corpCode:'00386937'}
  const detail = Promise.withResolvers()
  const requests = []
  t.mock.method(globalThis, 'fetch', url => {
    if (!url.includes('/calendar')) return detail.promise
    const task = Promise.withResolvers()
    const year = Number(new URL(url, 'http://localhost').searchParams.get('year'))
    requests.push(() => task.resolve(Response.json({year, disclosures:[]})))
    return task.promise
  })
  const scope = effectScope()
  t.after(() => scope.stop())
  const state = scope.run(() => useCompanyDisclosures(company))
  assert.equal(state.loadingYear.value, true)
  const prior = state.year.value - 1
  detail.resolve(Response.json({company, disclosures:[{publishedOn:prior+'-11-14', title:'분기보고서'}]}))
  await settle()
  assert.equal(state.loadingYear.value, true)
  requests[0]()
  await settle()
  assert.equal(state.loadingYear.value, false)
  state.chooseYear(prior)
  assert.equal(state.rows.value.length, 1)
  assert.equal(state.loadingYear.value, true)
  requests[1]()
  await settle()
  assert.equal(state.loadingYear.value, false)
  const refresh = state.loadYear(true)
  assert.equal(state.loadingYear.value, false)
  requests[2]()
  await refresh
})

function calendar(t) {
  const pending = []
  t.mock.method(globalThis, 'fetch', (url, {signal}) => {
    const task = Promise.withResolvers()
    pending.push({signal, finish: (year, status=200) =>
      task.resolve(Response.json({year, disclosures:[]}, {status}))})
    return task.promise
  })
  const scope = effectScope()
  t.after(() => scope.stop())
  const state = scope.run(() => useCompanyCalendar(
    ref({companyId:96680, corpCode:'00386937'}), ref(2026), ref({})))
  return {pending, state}
}

test('a late 2024 response cannot clear the 2025 loading state or replace the new calendar', async t => {
  const {pending, state} = calendar(t)
  state.chooseYear(2024)
  state.chooseYear(2025)
  assert.equal(pending[0].signal.aborted, true)
  pending[0].finish(2024)
  await settle()
  assert.equal(state.calendarBusy.value, true)
  assert.equal(state.calendar.value, null)
  pending[1].finish(2025)
  await settle()
  assert.equal(state.calendarBusy.value, false)
  assert.equal(state.calendar.value.year, 2025)
  assert.match(state.message(0), /2025년.*없습니다/)
})

test('manual refresh retains visible data and failed new years release the loading state', async t => {
  const {pending, state} = calendar(t)
  state.chooseYear(2025)
  pending[0].finish(2025)
  await settle()
  const first = state.calendar.value
  const refresh = state.loadYear(true)
  assert.equal(state.calendar.value, first)
  pending[1].finish(2025, 503)
  await refresh
  assert.equal(state.calendar.value, first)
  assert.equal(state.calendarBusy.value, false)
  state.chooseYear(2024)
  assert.equal(state.calendar.value, null)
  pending[2].finish(2024, 503)
  await settle()
  assert.equal(state.calendarBusy.value, false)
  assert.equal(state.calendarError.value, 503)
  assert.doesNotMatch(state.message(0), /표시할 공시가 없습니다/)
})
