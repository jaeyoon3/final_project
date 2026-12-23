import assert from 'node:assert/strict'
import test from 'node:test'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'
import { calendar } from '../src/domain/company/calendar.js'
import { jobYear } from '../src/domain/market/jobcho.js'

const { default: LoadingSkeleton } = await import(vueModule(
  new URL('../src/components/common/LoadingSkeleton.vue', import.meta.url),
))
const render = props => renderToString(createSSRApp(LoadingSkeleton, props))
const marks = html => (html.match(/<i>/g) ?? []).length

const { default: JobGrass } = await import(vueModule(
  new URL('../src/components/common/JobGrass.vue', import.meta.url),
))

async function checkGrid(year, company) {
  const view = skeleton => renderToString(createSSRApp(JobGrass, { year, counts:{}, company, skeleton }))
  const [pending, ready] = await Promise.all([view(true), view(false)])
  const widths = html => Array.from(html.matchAll(/--weeks:\s*(\d+)/g), m => Number(m[1]))
  const columns = widths(ready)
  assert.ok(columns.length)
  assert.deepEqual(widths(pending), columns)
  assert.equal(pending.match(/<span><\/span>/g)?.length, columns.reduce((n,w) => n + w * 5, 0))
  assert.equal((pending.match(/class="grid-wrap"/g) || []).length, columns.length)
  assert.equal(pending.includes('pending-caption'), !company)
  assert.match(pending, /skeleton-grass/)
  assert.doesNotMatch(pending, /<button|data-day|tabindex|0건/)
  assert.doesNotMatch(ready, /skeleton-grass/)
  return columns
}

test('loading and ready JOB초 share the actual year grid, including 52 and 53 week years', async () => {
  assert.deepEqual(await checkGrid(calendar(2022, []), true), [52])
  assert.deepEqual(await checkGrid(calendar(2026, []), true), [53])
  await checkGrid(jobYear('2026-12-22'), false)
})

test('mobile JOB초 uses the same half-year boundaries before and after the API response', async t => {
  const media = globalThis.matchMedia
  globalThis.matchMedia = () => ({ matches:true })
  t.after(() => {
    if (media === undefined) delete globalThis.matchMedia
    else globalThis.matchMedia = media
  })
  for (const year of [2024, 2025, 2026])
    assert.equal((await checkGrid(calendar(year, []), true)).length, 2)
})

test('monthly, filing and text placeholders track their intended content sizes', async () => {
  const slots = (html, name) => html.split('class="' + name + '-slot"').length - 1
  assert.equal(slots(await render({ kind: 'monthly' }), 'bar'), 12)
  assert.equal(slots(await render({ kind: 'rows' }), 'filing'), 10)
  assert.equal(slots(await render({ kind: 'rows', rows: 7 }), 'filing'), 7)
  assert.equal(marks(await render({ kind: 'text', rows: 2 })), 2)
  assert.equal(marks(await render({ kind: 'text', rows: 0 })), 0)
})

test('placeholders leave focus, status announcements and actual data to the loading region', async () => {
  for (const kind of ['monthly', 'rows', 'text']) {
    const html = await render({ kind })
    assert.match(html, /^<div [^>]*aria-hidden="true"/)
    assert.doesNotMatch(html, /tabindex|data-day|aria-live|role="status"|<button|<input|<a\b/)
  }
})
