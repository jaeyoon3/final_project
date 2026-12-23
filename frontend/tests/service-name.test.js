import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'

async function render(path, props) {
  const component = await import(vueModule(new URL('../src/components/' + path, import.meta.url)))
  return renderToString(createSSRApp(component.default, props))
}

test('the page title, accessible home button and example downloads share the service name', async t => {
  const html = readFileSync(new URL('../index.html', import.meta.url), 'utf8')
  assert.match(html, /<title>JOB초투성이 · /)
  globalThis.document = { documentElement: { classList: { toggle() {} } } }
  t.after(() => { delete globalThis.document })
  const header = await render('common/AppHeader.vue', { showGuides:true })
  assert.match(header, /aria-label="JOB초투성이 홈"/)
  assert.match(header, /<span class="jobcho-accent">JOB초<\/span>투성이/)
  const files = await render('application/ApplicationFiles.vue', { modelValue:[] })
  assert.match(files, /download="JOB초투성이_모의자기소개서\.pdf"/)
  assert.match(files, /download="JOB초투성이_모의포트폴리오\.pdf"/)
})
