import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { compileScript, compileTemplate, parse } from '@vue/compiler-sfc'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'

// Render the real template in Node without a running dev server or an extra DOM dependency.
function vueModule(file) {
  const filename = file.pathname.split('/').at(-1)
  const { descriptor } = parse(readFileSync(file, 'utf8'), { filename })
  const content = descriptor.scriptSetup || descriptor.script
    ? compileScript(descriptor, { id: filename, inlineTemplate: true }).content
    : compileTemplate({ source: descriptor.template.content, filename, id: filename }).code + '\nexport default {render}'
  const source = content.replace(/from ['"]([^'"]+)['"]/g, (_, path) => {
    const resolved = path.endsWith('.vue') ? vueModule(new URL(path, file))
      : path.startsWith('.') ? new URL(path, file).href : import.meta.resolve(path)
    return 'from "' + resolved + '"'
  })
  return 'data:text/javascript;base64,' + Buffer.from(source).toString('base64')
}
const { default: Activity } = await import(vueModule(new URL('../src/components/company/Activity.vue', import.meta.url)))

function render(rows, period, kind = '') {
  return renderToString(createSSRApp(Activity, { year: 2026, years: [2026], companyName: '기업', rows, period, kind }))
}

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
