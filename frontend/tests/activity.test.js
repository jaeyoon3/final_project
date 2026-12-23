import assert from 'node:assert/strict'
import test from 'node:test'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'
import { jobYear } from '../src/domain/market/jobcho.js'

const { default: Activity } = await import(vueModule(new URL('../src/components/company/Activity.vue', import.meta.url)))
const { default: JobGrass } = await import(vueModule(new URL('../src/components/common/JobGrass.vue', import.meta.url)))

function render(rows, period, kind = '') {
  return renderToString(createSSRApp(Activity, { year: 2026, years: [2026], companyName: '기업', rows, period, kind }))
}

test('switching year preserves the selector and chart slots without stale numbers or fake zeroes', async () => {
  for (const kind of ['', '정기보고서']) {
    const html = await renderToString(createSSRApp(Activity, {
      year: 2025, years: [2026, 2025, 2024], companyName: '국민은행',
      rows: [{date:'2025-11-14'}], period: '', kind, loading: true,
    }))
    assert.match(html, /aria-busy="true"/)
    assert.match(html, /<select aria-label="연도 선택"[^>]*>/)
    assert.match(html, /2025년/)
    assert.match(html, /skeleton-grass/)
    assert.match(html, /skeleton-monthly/)
    assert.doesNotMatch(html, /data-day=|연간 <strong>|최다 공시|표시할 공시가 없어요|공시 [01]건/)
  }
  const empty = await render([], '')
  assert.doesNotMatch(empty, /loading-skeleton/)
  assert.match(empty, /표시할 공시가 없어요/)
})

test('the annual total, selected day and peak month show separate formatted counts', async () => {
  const rows = Array.from({ length: 1795 }, (_, i) => ({ date: i < 933 ? '2026-02-06' : '2026-02-02' }))
  rows.push({ date: '2026-03-10' })
  const html = await render(rows, '2026-02-06')
  assert.ok(html.includes('JOB초(草)'))
  assert.match(html, /<svg class="blades"[^>]*aria-hidden="true"/)
  assert.match(html, /연간 <strong>1,796건<\/strong> · 접수일 <strong>3일/)
  assert.match(html, /2월 6일 · 933건/)
  assert.match(html, /2월 · 1,795건/)
  assert.ok(html.includes('aria-label="2월 6일 공시 933건" aria-pressed="true" tabindex="0"'))
  assert.ok(html.includes('chart-view histogram" aria-hidden="true" inert'))
  assert.equal(html.match(/tabindex="0"/g)?.length, 1)
})

test('periodic filings default to monthly while preserving a selected day', async () => {
  const html = await render([{ date: '2026-05-15' }, { date: '2026-05-21' }], '2026-05-15', '정기보고서')
  assert.match(html, /5월 15일 · 1건/)
  assert.ok(html.includes('chart-view contributions" aria-hidden="true" inert'))
  assert.ok(html.includes('chart-view histogram" aria-hidden="false"'))
  assert.ok(html.includes('aria-pressed="false" aria-label="5월 공시 2건"'))
})

test('a selected month can have zero filings while the year has activity', async () => {
  const html = await render([{ date: '2026-05-15' }], '2026-06')
  assert.match(html, /6월 · 0건/)
  assert.ok(html.includes('aria-label="6월 1일 공시 0건" aria-pressed="false" tabindex="0"'))
  assert.ok(html.includes('aria-pressed="true" aria-label="6월 공시 0건"'))
})

test('company weekly grid omits weekends, retains totals, and caps the level at four', async () => {
  const rows = Array.from({ length: 6 }, () => ({ date: '2022-01-03' }))
  rows.push({ date: '2022-01-01' }, { date: '2022-01-02' })
  const html = await renderToString(createSSRApp(Activity, {
    year: 2022, years: [2022], companyName: '기업', rows, period: '', kind: '',
  }))
  const days = [...html.matchAll(/data-day="([^"]+)"/g)].map(match => match[1])
  assert.equal(days.length, 260)
  assert.ok(days.every(date => ![0, 6].includes(new Date(date).getUTCDay())))
  assert.match(html, /연간 <strong>8건<\/strong> · 접수일 <strong>3일/)
  assert.match(html, /aria-label="1월 공시 8건"/)
  assert.match(html, /data-day="2022-01-03" class="day lv4" aria-label="1월 3일 공시 6건" aria-pressed="false" tabindex="0"/)
  assert.equal(html.match(/tabindex="0"/g)?.length, 1)
})

test('mobile weekly grid has two panels and a single tab stop after a weekend month start', async t => {
  const media = globalThis.matchMedia
  globalThis.matchMedia = () => ({ matches: true })
  t.after(() => {
    if (media === undefined) delete globalThis.matchMedia
    else globalThis.matchMedia = media
  })
  const html = await render([], '2026-08')
  assert.equal(html.match(/class="grid-wrap"/g)?.length, 2)
  assert.equal(html.match(/data-day="/g)?.length, 261)
  assert.equal(html.match(/tabindex="0"/g)?.length, 1)
  assert.match(html, /aria-label="8월 3일 공시 0건" aria-pressed="false" tabindex="0"/)
})

test('the rolling grid distinguishes unknown dates and scales colors to the visible peak', async () => {
  const year = jobYear('2026-12-22')
  const counts = { '2026-12-18': 0, '2026-12-19': 999, '2026-12-21': 6, '2026-12-22': 24 }
  const html = await renderToString(createSSRApp(JobGrass, { year, counts, selected: '2026-12-21' }))
  assert.ok(!html.includes('data-day="2026-12-19"'))
  assert.ok(html.includes('data-day="2026-12-17" class="day unknown"'))
  assert.ok(html.includes('data-day="2026-12-18" class="day lv0"'))
  assert.ok(html.includes('data-day="2026-12-21" class="day lv1 picked"'))
  assert.match(html, /aria-label="12월 21일 · 6건" aria-pressed="true" tabindex="0"/)
  assert.equal(html.match(/tabindex="0"/g)?.length, 1)
  assert.ok(html.includes('data-day="2026-12-22" class="day lv4"'))
  assert.ok(html.includes('12월 21일 · 6건'))
})
