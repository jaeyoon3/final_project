import assert from 'node:assert/strict'
import test from 'node:test'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'
import { extractPages, matches, recommend, terms } from '../src/domain/documents/portfolio.js'
import { careerFocus } from '../src/domain/application/careerFocus.js'

const pages = [
  '백엔드 개발자 포트폴리오\nSpring Boot 결제 API에 멱등성 키를 적용했습니다.\n동시 재시도 테스트에서 중복 승인이 없는지 확인했습니다.',
  'MySQL에서 기업 이름과 ID를 묶은 복합 인덱스를 만들었습니다.\n커서 페이지네이션으로 기업 검색 응답 시간 p95를 180ms에서 72ms로 줄였습니다.',
]

test('posting terms select the payment example even if the role and filing discuss search', () => {
  const guide = recommend(pages, 'MySQL 기업 검색 개발자', '결제 API 중복 승인 방지', '커서 페이지네이션')
  assert.equal(guide.page, 1)
  assert.ok(pages[0].includes(guide.quote))
  assert.match(guide.quote, /결제 API/)
  assert.match(guide.reason, /키워드/)
  assert.match(guide.reason, /채용 공고/)
  assert.match(guide.essay, /결제/)
  assert.match(guide.questions[0], /결제 · API/)
})

test('changing the posting changes the recommendation and preserves the original page and quote', () => {
  const guide = recommend(['', ...pages], '백엔드 개발자', 'mysql 커서 페이지네이션으로 기업 검색 성능 개선', '결제')
  assert.equal(guide.page, 3)
  assert.ok(pages[1].includes(guide.quote))
  assert.match(guide.quote, /커서 페이지네이션/)
  assert.match(guide.questions[0], /커서 · 페이지네이션/)
  assert.equal(guide.questions.length, 3)
})

test('role-only matching requires evidence of an actual title word instead of a technology list', () => {
  const direct = recommend(pages, '기업 검색 개발자')
  assert.equal(direct.page, 2)
  assert.match(direct.reason, /직무명/)
  const example = ['Spring Boot API를 구현하고 두 요청의 처리 순서를 검증했습니다.']
  assert.equal(recommend(example, '백엔드 개발자'), null)
  assert.match(recommend(example, '백엔드 개발자', 'API 구현').reason, /채용 공고/)
})

test('questions use the selected evidence for non-technical roles even if the passage also mentions payment', () => {
  const page = '전시회 참가자의 결제 내역을 확인하고 기획전의 관람객 동선을 조정했습니다.'
  const guide = recommend([page], '전시 기획', '관람객 동선 관리')
  assert.equal(guide.quote, page)
  assert.match(guide.questions[0], /관람객 · 동선/)
  assert.doesNotMatch(guide.questions.join(' '), /결제|승인/)
  assert.match(guide.essay, /관람객 · 동선/)
})

test('practice guide keeps a single-report topic separate from the cited experience without claiming a match', async () => {
  const { default:PracticeGuide } = await import(vueModule(new URL('../src/components/application/PracticeGuide.vue', import.meta.url)))
  const role = '물류 관리'
  const original = '공동 물류 센터의 출고 순서를 조정하고 직원 교육을 진행했습니다.'
  const current = { rceptNo:'20251230000001', title:'반기보고서 (2025.10)', publishedOn:'2025-12-30' }
  const interests = [{ topic:'전시회', quote:'전시회 현장에서 올해의 수상작을 선보였습니다.' }]
  const focus = careerFocus({ current, interests }, current.rceptNo, role, '', [original])
  const result = { ...recommend([original], role), original, focus, fileName:'사례.pdf' }
  const html = await renderToString(createSSRApp(PracticeGuide, {
    role, result, references:[], evidence:{ keywords:[], recentIssues:[] },
  }))
  assert.match(html, /정기보고서 주제/)
  assert.match(html, /근거가 부족/)
  assert.ok(html.includes(result.questions[0]))
  assert.ok(html.includes(focus.question))
  assert.doesNotMatch(html, /공시 변화|키워드를 연결한/)
})

test('common wording is ignored, particles and letter case normalized, and English terms use token boundaries', () => {
  assert.equal(terms('개발 경험 지원 직무 회사 기업 공시 주요 대표 사업 개요 설명 있으며 있습니다').size, 0)
  const keys = terms('물류를 관리했습니다. API와 ERP, 리튬이온 전지를 활용합니다.')
  assert.deepEqual(matches('리튬이온과 물류 관리, api 연동 SUPERPOWER', keys), ['물류', '관리', 'API', '리튬이온'])
})

test('a filing breaks a tie but cannot establish relevance by itself', () => {
  const examples = ['주문 API를 구현하고 결제 요청을 검증했습니다.', '기업 API를 구현하고 검색 결과를 검증했습니다.']
  const selected = recommend(examples, 'API 개발자', '', '기업 검색')
  assert.equal(selected.page, 2)
  assert.match(selected.reason, /공시/)
  assert.equal(recommend(examples, '반도체 장비 설계', '', '기업 검색'), null)
})

test('blank pages, isolated keywords and a role printed on a cover do not invent experience', () => {
  assert.equal(recommend(['', 'API', '백엔드 개발자 포트폴리오 BACKEND PORTFOLIO', 'Spring Boot, API, MySQL, Docker'], '백엔드 개발자'), null)
  assert.equal(recommend([], '백엔드 개발자'), null)
})

test('invalid uploads fail with readable Korean messages before starting the PDF worker', async () => {
  await assert.rejects(extractPages(null), /PDF/)
  await assert.rejects(extractPages({ name: 'large.pdf', size: 10 * 1024 * 1024 + 1 }), /10MB/)
  await assert.rejects(extractPages(new File([], 'empty.pdf')), /내용/)
  await assert.rejects(extractPages(new File(['test'], 'note.txt')), /PDF/)
  await assert.rejects(extractPages(new File(['not a PDF'], 'note.PDF')), /형식/)
})
