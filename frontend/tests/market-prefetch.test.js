import test from 'node:test'
import assert from 'node:assert/strict'
import { createRenderer, h, ref, nextTick } from 'vue'
import { parse, compileScript } from 'vue/compiler-sfc'
import { readFileSync } from 'node:fs'
import { iso } from '../src/jobcho.js'

// Run Market's real setup, watchers and API client without rendering its child controls.
const filename = new URL('../src/Market.vue', import.meta.url)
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
    const filings = Array.from({ length: page === 4 ? 1 : 10 }, (_, i) => {
      const rceptNo = date.replaceAll('-', '') + String(10 * (page - 1) + i + 1).padStart(6, '0')
      return { rceptNo, corpCode: '00126380', companyName: '기업', title: '공시 ' + page,
        sourceUrl: 'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + rceptNo }
    })
    return new Promise(resolve => {
      const send = () => resolve(ok({ date, page, filings, count: 31 }))
      calls.push({ page, signal, send, fail: () => resolve({ ok: false, json: async () => ({}) }) })
      if (page === 1) send()
    })
  })
  const app = renderer.createApp({ render: () => h(Market, { active: active.value }) })
  const vm = app.mount({}).$.subTree.component.setupState
  t.after(() => app.unmount())
  await tick()
  return { vm, calls, active, pages: () => calls.map(c => c.page) }
}

test('an early click joins the prefetch, keeps the visible rows and reuses the previous page', async t => {
  const { vm, calls, pages } = await mount(t)
  assert.deepEqual(pages(), [1, 2])
  assert.equal(vm.listing, false)
  const move = vm.showDay(vm.selected, 2)
  await tick()
  assert.deepEqual(pages(), [1, 2])
  assert.equal(vm.pageRows[0].title, '공시 1')
  calls[1].send()
  await move
  assert.equal(vm.pageRows[0].title, '공시 2')
  assert.deepEqual(pages(), [1, 2, 3])
  calls[2].send()
  await tick()
  vm.showDay(vm.selected, 1)
  assert.equal(vm.page, 1)
  assert.equal(vm.listing, false)
  vm.showDay(vm.selected, 2)
  assert.equal(vm.page, 2)
  assert.equal(vm.listing, false)
  assert.deepEqual(pages(), [1, 2, 3])
})

test('switching dates during a page turn rejects the older response even for identical totals', async t => {
  const { vm, calls, pages } = await mount(t)
  const other = iso(vm.selected, -7)
  const move = vm.showDay(vm.selected, 2)
  await vm.showDay(other)
  assert.equal(calls[1].signal.aborted, true)
  calls[1].send()
  await move
  assert.deepEqual(pages(), [1, 2, 1, 2])
  assert.equal(vm.page, 1)
  assert.equal(vm.pageRows[0].rceptNo.slice(0, 8), other.replaceAll('-', ''))
})

test('a speculative failure stays silent, a click retries and leaving cancels the next request', async t => {
  const { vm, calls, active, pages } = await mount(t)
  calls[1].fail()
  await tick()
  assert.equal(vm.listError, 0)
  const move = vm.showDay(vm.selected, 2)
  await tick()
  assert.deepEqual(pages(), [1, 2, 2])
  calls[2].send()
  await move
  assert.equal(vm.page, 2)
  assert.equal(calls[3].page, 3)
  active.value = false
  await nextTick()
  assert.equal(calls[3].signal.aborted, true)
  calls[3].send()
  await tick()
  assert.equal(vm.page, 2)
})
