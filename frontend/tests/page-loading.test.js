import assert from 'node:assert/strict'
import { test } from 'node:test'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'

const component = async path => (await import(vueModule(
  new URL(`../src/components/${path}.vue`, import.meta.url),
))).default
const render = (view, props) => renderToString(createSSRApp(view, props))

test('the guide list and profile history show loading rows before the first response', async () => {
  const MyApplications = await component('application/MyApplications')
  for (const embedded of [false, true]) {
    const html = await render(MyApplications, { library: {}, embedded })
    assert.match(html, /aria-busy="true"/)
    assert.match(html, /role="status" aria-label="저장한 지원을 불러오고 있어요\."/)
    assert.match(html, /skeleton-rows/)
    assert.doesNotMatch(html, /class="empty"/)
  }
})

test('the document library waits for the first response before showing its empty state', async () => {
  const MyDocuments = await component('documents/MyDocuments')
  const html = await render(MyDocuments, { library: { listDocuments: async () => [] } })
  assert.match(html, /role="status"[^>]*>문서 목록을 불러오고 있어요\./)
  assert.match(html, /skeleton-rows/)
  assert.doesNotMatch(html, /아직 저장한 문서가 없어요/)
})

test('only opening a saved guide shows the analysis restoration skeleton', async () => {
  const Guide = await component('application/Guide')
  const props = { companyId: 1, year: 2026 }
  const html = await render(Guide, { ...props, opening: { applicationId: 1, guideId: 5 } })
  assert.match(html, /role="status"[^>]*>저장한 분석을 불러오고 있어요\./)
  assert.match(html, /skeleton-text/)
  assert.doesNotMatch(await render(Guide, props), /skeleton-text/)
})
