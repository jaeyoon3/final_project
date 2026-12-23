import test from 'node:test'
import assert from 'node:assert/strict'
import { createRenderer, h, ref, nextTick } from 'vue'
import { parse, compileScript } from 'vue/compiler-sfc'
import { readFileSync } from 'node:fs'
import { iso, jobYear } from '../src/domain/market/jobcho.js'

// Run Market's real setup, watchers and API client without rendering its child controls.
const filename = new URL('../src/components/market/Market.vue', import.meta.url)
const { descriptor } = parse(readFileSync(filename, 'utf8'), { filename: filename.pathname })
const code = compileScript(descriptor, { id: 'market-test' }).content
  .replace(/import (\w+) from ['"].+\.vue['"]/g, 'const $1 = {}')
  .replace(/from ['"]([^'"]+)['"]/g, (_, dep) =>
    'from "' + (dep.startsWith('.') ? new URL(dep, filename).href : import.meta.resolve(dep)) + '"')
async function marketComponent(dev) {
  const source = code.replaceAll('import.meta.env.DEV', String(dev)).replaceAll('import.meta.env.VITE_MARKET_ARCHIVE', "'1'")
  const { default: component } = await import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'))
  component.render = () => null
  return component
}
const Market = await marketComponent(false)
const DevMarket = await marketComponent(true)
const renderer = createRenderer({
  insert() {}, remove() {}, createComment: () => ({}), parentNode() {}, nextSibling() {},
})
const tick = () => new Promise(resolve => setImmediate(resolve))
const ok = body => ({ ok: true, json: async () => body })

async function mount(t, { activity, holdPage=false, startActive=true, files, calendar,
  now=() => Date.parse('2026-12-22T01:00:00Z') }={}) {
  t.mock.method(Date, 'now', now)
  const calls = [], active = ref(startActive), home = ref(!startActive), onlyStars = ref(!!calendar)
  const favorites = calendar ? [{companyId:1,corpCode:'00126380',name:'기업'}] : []
  const chunks = [], local = []
  t.mock.method(globalThis, 'fetch', async (url, { signal }) => {
    const { pathname, searchParams } = new URL(url, 'http://localhost')
    if (files && pathname.startsWith('/.local/')) {
      local.push(pathname)
      return files[pathname] ? ok(files[pathname]) : { ok:false }
    }
    if (calendar && pathname.endsWith('/disclosures/calendar')) {
      const year = Number(searchParams.get('year'))
      return ok({year, disclosures:calendar(year)})
    }
    if (pathname === '/api/v1/disclosures/activity') {
      const length = Number(searchParams.get('days'))
      chunks.push([searchParams.get('end'), length])
      const days = Array.from({ length }, (_, i) =>
        ({ date: iso(searchParams.get('end'), i + 1 - length), count: 31 }))
      const result = ok({ checkedAt: new Date().toISOString(), days })
      return activity ? activity(result, signal) : result
    }
    assert.equal(pathname, '/api/v1/disclosures/day')
    const date = searchParams.get('date'), page = Number(searchParams.get('page'))
    const version = searchParams.get('version')
    const skipped = version === 'A' && page > 1 ? 3 : 0
    const rows = Array.from({ length: 31 }, (_, i) => {
      const rceptNo = date.replaceAll('-', '') + String(i + 1).padStart(6, '0')
      return { rceptNo, corpCode: '00126380', companyName: '기업', title: '공시 ' + (i + 1),
        sourceUrl: 'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + rceptNo }
    })
    const filings = rows.slice(10 * (page - 1) + skipped, 10 * page)
    const preview = searchParams.get('preview') === 'true' ? rows.slice(10 * page, 10 * page + 3) : []
    return new Promise(resolve => {
      const send = () => resolve(ok({ date, page, filings, count: 31, preview, skipped, version: 'A' }))
      calls.push({ date, page, signal, send, version, filings, preview, fail: () => resolve({ ok: false, json: async () => ({}) }) })
      if (page === 1 && !holdPage) send()
    })
  })
  const app = renderer.createApp({ render: () => h(files ? DevMarket : Market, {
    active: active.value, home: home.value, favorites, signedIn:true, onlyStars:onlyStars.value,
  }) })
  const vm = app.mount({}).$.subTree.component.setupState
  t.after(() => app.unmount())
  await tick()
  return { vm, calls, active, home, onlyStars, chunks, local, pages: () => calls.map(c => c.page) }
}

test('explore reveals verified days progressively while waiting for the selected list', async t => {
  const first = Promise.withResolvers(), rest = Promise.withResolvers()
  let chunks = 0
  const { vm, active, calls } = await mount(t, { startActive:false, holdPage:true,
    activity:async result => { await (++chunks === 1 ? first : rest).promise; return result },
  })
  active.value = true
  await nextTick()
  assert.equal(vm.pendingGrass, true)
  assert.equal(vm.loadingRows, 10)
  assert.equal(vm.selected, '')
  first.resolve()
  await tick()
  assert.equal(vm.known, 1)
  assert.equal(vm.selected, '2026-12-22')
  assert.equal(vm.pendingGrass, false)
  assert.equal(vm.loadingRows, 10)
  calls[0].send()
  await tick()
  assert.equal(vm.pageRows.length, 10)
  assert.equal(vm.loadingRows, 0)
  assert.equal(vm.busy, true)
  rest.resolve()
  await tick()
  assert.equal(vm.known, 365)
})

test('yesterday’s development snapshot cannot claim the landing page selection before today is known', async t => {
  const first = Promise.withResolvers()
  const yesterday = '2026-12-21'
  const days = jobYear(yesterday).dates.map(date => ({ date, count:55, checkedAt:'2026-12-21T10:00:00Z' }))
  const files = { '/.local/opendart/activity.json': { source:'OPENDART_ACTIVITY', end:yesterday, days } }
  const { vm, calls, active, home, chunks, local } = await mount(t, { files, startActive:false,
    activity:async result => { await first.promise; return result },
  })
  home.value = false
  active.value = true
  await tick()
  assert.equal(vm.selected, '')
  assert.equal(vm.loadingRows, 10)
  assert.equal(calls.length, 0)
  first.resolve()
  await tick()
  assert.deepEqual(chunks.slice(0,2), [['2026-12-22',1],['2026-12-21',28]])
  assert.equal(chunks.length, 14)
  assert.equal(vm.selected, '2026-12-22')
  assert.equal(vm.counts[yesterday], 31)
  assert.deepEqual(calls.map(c => c.date), ['2026-12-22'])
  assert.deepEqual(local, [])
})

test('a confirmed weekday zero stays selected even when yesterday has filings', async t => {
  const { vm, calls } = await mount(t, { activity:async result => {
    const data = await result.json()
    if (data.days[0].date === '2026-12-22') data.days[0].count = 0
    return ok(data)
  } })
  assert.equal(vm.selected, '2026-12-22')
  assert.equal(vm.counts['2026-12-21'], 31)
  assert.equal(vm.count, 0)
  assert.equal(vm.loadingRows, 0)
  assert.equal(calls.length, 0)
})

test('Sunday opens Friday, while KST midnight re-entry requests the new weekday only', async t => {
  let now = Date.parse('2026-12-20T14:59:59Z')
  const { vm, calls, active, home } = await mount(t, { now:() => now })
  assert.equal(vm.selected, '2026-12-18')
  active.value = false
  home.value = true
  await tick()
  now += 1000
  active.value = true
  home.value = false
  await tick()
  assert.equal(vm.end, '2026-12-21')
  assert.equal(vm.selected, '2026-12-21')
  assert.deepEqual(calls.map(c => c.date), ['2026-12-18','2026-12-21'])
})

test('a failed today falls back to a verified day, retries recover today unless the user chose a day', async t => {
  let offline = true
  const retry = Promise.withResolvers()
  let waiting = false
  const { vm, calls, active, home } = await mount(t, { activity:async result => {
    const data = await result.json()
    if (data.days[0].date === '2026-12-22') {
      if (offline) throw new Error('offline')
      if (waiting) await retry.promise
    }
    return result
  } })
  assert.equal(vm.selected, '2026-12-21')
  assert.equal(vm.counts['2026-12-22'], undefined)
  offline = false
  await vm.load()
  assert.equal(vm.selected, '2026-12-22')
  waiting = true
  const loading = vm.load()
  await vm.showDay('2026-12-18')
  retry.resolve()
  await loading
  assert.equal(vm.selected, '2026-12-18')
  assert.equal(vm.pageRows[0].rceptNo.slice(0,8), '20261218')
  active.value = false // company detail
  await tick()
  active.value = true
  await tick()
  assert.equal(vm.selected, '2026-12-18')
  active.value = false
  home.value = true
  await tick()
  active.value = true
  home.value = false
  await tick()
  assert.equal(vm.selected, '2026-12-22')
  assert.equal(calls.at(-1).date, '2026-12-22')
})

test('favorite companies still open their latest filing even if it is in the previous year', async t => {
  const rceptNo = '20251231000001'
  const { vm, calls } = await mount(t, {
    now: () => Date.parse('2026-01-02T01:00:00Z'),
    calendar: year => year === 2026 ? [] : [{ publishedOn:'2025-12-31', rceptNo, title:'공시',
      sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + rceptNo }],
  })
  assert.equal(vm.selected, '2025-12-31')
  assert.equal(vm.pageRows[0].rceptNo, rceptNo)
  assert.equal(calls.length, 0)
})

test('an abandoned request cannot cover empty favorites, and failure leaves retry available', async t => {
  const stale = Promise.withResolvers()
  let first
  const { vm, onlyStars } = await mount(t, { activity:async (result, signal) => {
    if (first) throw new Error('offline')
    first = signal
    await stale.promise
    return result
  } })
  onlyStars.value = true
  await tick()
  assert.ok(first.aborted)
  assert.equal(vm.pendingGrass, false)
  assert.equal(vm.loadingRows, 0)
  onlyStars.value = false
  await tick()
  stale.resolve()
  await tick()
  assert.equal(vm.known, 0)
  assert.equal(vm.error, true)
  assert.equal(vm.pendingGrass, false)
  assert.equal(vm.loadingRows, 0)
})

test('a warm landing-page calendar and a confirmed empty day need no artificial wait', async t => {
  const { vm, active, calls } = await mount(t, { startActive:false, activity:async result => {
    const data = await result.json()
    return ok({ ...data, days:data.days.map(day => ({ ...day, count:0 })) })
  } })
  active.value = true
  await nextTick()
  assert.equal(vm.known, 365)
  assert.equal(vm.count, 0)
  assert.equal(vm.pendingGrass, false)
  assert.equal(vm.loadingRows, 0)
  assert.equal(calls.length, 0)
})

test('one request delivers 10+3, a click shows three immediately then appends seven', async t => {
  const { vm, calls, pages } = await mount(t)
  assert.deepEqual(pages(), [1])
  assert.equal(calls[0].preview.length, 3)
  assert.equal(vm.pageRows.length, 10)
  const move = vm.showDay(vm.selected, 2)
  assert.equal(vm.page, 2)
  assert.deepEqual(vm.pageRows.map(r => r.title), ['공시 11','공시 12','공시 13'])
  assert.equal(vm.placeholders, 7)
  assert.equal(vm.loadingRows, 7)
  assert.deepEqual(pages(), [1, 2])
  assert.equal(calls[1].version, 'A')
  assert.equal(calls[1].filings.length, 7)
  calls[1].send()
  await move
  assert.equal(vm.pageRows.length, 10)
  assert.equal(vm.pageRows.at(-1).title, '공시 20')
  assert.equal(vm.placeholders, 0)
  assert.equal(vm.loadingRows, 0)
  await vm.showDay(vm.selected, 1)
  await vm.showDay(vm.selected, 2)
  assert.deepEqual(pages(), [1, 2])
  const third = vm.showDay(vm.selected, 3)
  calls[2].send()
  await third
  await vm.showDay(vm.selected, 4)
  assert.equal(vm.pageRows.length, 1)
  assert.equal(vm.pageRows[0].title, '공시 31')
  assert.deepEqual(pages(), [1, 2, 3])
})

test('changing dates cancels the remainder and discards the previous prefix', async t => {
  const { vm, calls, pages } = await mount(t)
  const other = iso(vm.selected, -7)
  const move = vm.showDay(vm.selected, 2)
  await vm.showDay(other)
  assert.equal(calls[1].signal.aborted, true)
  calls[1].send()
  await move
  assert.deepEqual(pages(), [1, 2, 1])
  assert.equal(vm.page, 1)
  assert.equal(vm.pageRows.length, 10)
  assert.equal(vm.pageRows[0].rceptNo.slice(0, 8), other.replaceAll('-', ''))
})

test('failed remainder restores the old list, retry requests the full page, leaving aborts loading', async t => {
  const { vm, calls, active } = await mount(t)
  const move = vm.showDay(vm.selected, 2)
  calls[1].fail()
  await move
  assert.equal(vm.listError, 2)
  assert.equal(vm.page, 1)
  assert.equal(vm.pageRows.length, 10)
  const retry = vm.showDay(vm.selected, 2, true)
  assert.equal(calls[2].version, null)
  calls[2].send()
  await retry
  const third = vm.showDay(vm.selected, 3)
  active.value = false
  await nextTick()
  assert.equal(calls[3].signal.aborted, true)
  calls[3].send()
  await third
  assert.equal(vm.page, 2)
  assert.equal(vm.pageRows.length, 10)
})
