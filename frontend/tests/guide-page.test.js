import assert from 'node:assert/strict'
import test from 'node:test'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'

const { default: GuidePage } = await import(vueModule(new URL('../src/pages/GuidePage.vue', import.meta.url)))

const document = { documentId: 2, fileName: '프로젝트 경험.pdf', pages: ['API 개발'] }
const record = {
  applicationId: 7, revision: 3, roleName: '서비스 개발자', documents: [document],
  postingText: '플랫폼 개발자 채용\r\n지원 자격은 Java 개발 경험입니다.',
}

async function render(input, targetRole = record.roleName, analyzed = document) {
  const ai = {
    applicationId: record.applicationId, guideId: 10, targetRole,
    applicationInput: { selectedDocumentId: analyzed.documentId, ...input },
    generation: { modelId: 'gpt-6.1-sol' }, companyIssues: [], recommendedExperiences: [],
    interviewQuestions: [], writingSuggestions: [],
  }
  const html = await renderToString(createSSRApp(GuidePage, {
    company: '커리어테크', role: record.roleName, record, document, result: { ai, document: analyzed },
    library: { readDocument: () => assert.fail('PDFs should only load on request') },
  }))
  const sources = html.match(/<aside\b[^>]*>[\s\S]*?<\/aside>/g)?.find(section => section.includes('분석 자료'))
  assert.ok(sources, 'missing analysis sources')
  return { html, sources }
}

const text = html => html.replace(/<[^>]*>/g, '').trim()
const actions = html => [...html.matchAll(/<(button|a)\b[^>]*>([\s\S]*?)<\/\1>/g)].map(m => text(m[2]))
const postingDialog = html => html.match(/<dialog\b[^>]*>[\s\S]*?<\/dialog>/g)?.find(d => d.includes('채용 공고 본문'))

test('guide separates company and role, with the analyzed PDF only in the sources', async () => {
  const { html, sources } = await render({ applicationRevision: 3, postingText: record.postingText })
  assert.match(html, /<h1\b[^>]*>\s*내 지원 가이드\s*<\/h1>/)
  assert.match(html, /커리어테크\s*<\/[^>]+>[\s\S]*?기업 정보[\s\S]*?>\s*서비스 개발자\s*</)
  assert.ok(actions(html).includes('기업 정보'))
  assert.doesNotMatch(text(html), /저장된 분석|공고 반영|gpt[-‑ ]?6\.1/i)
  assert.equal(text(html).match(/프로젝트 경험\.pdf/g)?.length, 1)
  assert.ok(actions(sources).includes(document.fileName))
})

test('the posting preview has one line and a full-text action for the selected revision', async () => {
  const current = await render({ applicationRevision: 3, postingText: record.postingText })
  assert.match(text(current.sources), /플랫폼 개발자 채용/)
  assert.doesNotMatch(text(current.sources), /지원 자격/)
  assert.ok(actions(current.sources).includes('자세히 보기'))
  const dialog = postingDialog(current.html)
  assert.ok(dialog && text(dialog).includes(record.postingText))
  assert.doesNotMatch(dialog, /<dialog\b[^>]*\bopen\b/)

  const past = await render({ applicationRevision: 2, postingText: '데이터 채용\n필수 요건은 SQL입니다.' }, '데이터 엔지니어')
  assert.match(text(past.html), /데이터 엔지니어/)
  assert.match(text(past.sources), /데이터 채용/)
  assert.doesNotMatch(text(past.sources), /필수 요건/)
  assert.match(text(postingDialog(past.html) ?? ''), /데이터 채용\n필수 요건은 SQL입니다\./)
  assert.doesNotMatch(text(past.html), /플랫폼 개발자 채용|서비스 개발자/)
})

test('a past revision without a posting never borrows the latest job description', async () => {
  const { html, sources } = await render({ applicationRevision: 1 })
  assert.doesNotMatch(text(html), /플랫폼 개발자 채용|지원 자격/)
  assert.doesNotMatch(text(sources), /채용 공고 본문/)
  assert.ok(!actions(sources).includes('자세히 보기'))
})

test('an archived PDF opens by its snapshot ID and stays plain text when only its name is known', async () => {
  const archived = { fileName: '이전 이력서.pdf', pages: [] }
  const snapshot = await render({ applicationRevision: 1, selectedDocumentId: 1 }, '서버 개발자', archived)
  assert.ok(actions(snapshot.sources).includes(archived.fileName))
  const { sources } = await render({ applicationRevision: 1 }, '서버 개발자', archived)
  assert.ok(text(sources).includes(archived.fileName))
  assert.ok(!actions(sources).includes(archived.fileName))
  assert.ok(!text(sources).includes(document.fileName))
})
