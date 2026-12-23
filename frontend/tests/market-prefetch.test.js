import test from 'node:test'
import assert from 'node:assert/strict'
import { createRenderer, h, ref, nextTick } from 'vue'
import { parse, compileScript } from 'vue/compiler-sfc'
import { readFileSync } from 'node:fs'
import { iso } from '../src/domain/market/jobcho.js'

// Run Market's real setup, watchers and API client without rendering its child controls.
const filename = new URL('../src/components/market/Market.vue', import.meta.url)
const { descriptor } = parse(readFileSync(filename, 'utf8'), { filename: filename.pathname })
const code = compileScript(descriptor, { id: 'market-test' }).content
  .replace(/import (\w+) from ['"].+\.vue['"]/g, 'const $1 = {}')
  .replace(/from ['"]([^'"]+)['"]/g, (_, dep) =>
    'from "' + (dep.startsWith('.') ? new URL(dep, filename).href : import.meta.resolve(dep)) + '"')
  .replaceAll('import.meta.env.DEV', 'false')
const { default: Market } = await import('data:text/javascript;base64,' + Buffer.from(code).toString('base64'))
Market.render = () => null
const renderer = createRenderer({
  insert() {}, remove() {}, createComment: () => ({}), parentNode() {}, nextSibling() {},
})
const tick = () => new Promise(resolve => setImmediate(resolve))
const ok = body => ({ ok: true, json: async () => body })

async function mount(t) {
  const calls = [], active = ref(true)
  t.mock.method(globalThis, 'fetch', async (url, { signal }) => {
    const { pathname, searchParams } = new URL(url, 'http://localhost')
    if (pathname === '/api/v1/disclosures/activity') {
      const length = Number(searchParams.get('days'))
      const days = Array.from({ length }, (_, i) =>
        ({ date: iso(searchParams.get('end'), i + 1 - length), count: 31 }))
      return ok({ checkedAt: new Date().toISOString(), days })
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
      calls.push({ page, signal, send, version, filings, preview, fail: () => resolve({ ok: false, json: async () => ({}) }) })
      if (page === 1) send()
    })
  })
  const app = renderer.createApp({ render: () => h(Market, { active: active.value }) })
  const vm = app.mount({}).$.subTree.component.setupState
  t.after(() => app.unmount())
  await tick()
  return { vm, calls, active, pages: () => calls.map(c => c.page) }
}

test('one request delivers 10+3, a click shows three immediately then appends seven', async t => {
  const { vm, calls, pages } = await mount(t)
  assert.deepEqual(pages(), [1])
  assert.equal(calls[0].preview.length, 3)
  assert.equal(vm.pageRows.length, 10)
  const move = vm.showDay(vm.selected, 2)
  assert.equal(vm.page, 2)
  assert.deepEqual(vm.pageRows.map(r => r.title), ['공시 11','공시 12','공시 13'])
  assert.equal(vm.placeholders, 7)
  assert.deepEqual(pages(), [1, 2])
  assert.equal(calls[1].version, 'A')
  assert.equal(calls[1].filings.length, 7)
  calls[1].send()
  await move
  assert.equal(vm.pageRows.length, 10)
  assert.equal(vm.pageRows.at(-1).title, '공시 20')
  assert.equal(vm.placeholders, 0)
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
