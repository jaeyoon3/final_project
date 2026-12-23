import assert from 'node:assert/strict'
import test from 'node:test'
import { extractPages, recommend } from '../src/domain/documents/portfolio.js'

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
  assert.match(guide.questions[0], /중복 승인/)
})

test('changing the posting changes the recommendation and preserves the original page and quote', () => {
  const guide = recommend(['', ...pages], '백엔드 개발자', 'mysql 커서 페이지네이션으로 기업 검색 성능 개선', '결제')
  assert.equal(guide.page, 3)
  assert.ok(pages[1].includes(guide.quote))
  assert.match(guide.quote, /커서 페이지네이션/)
  assert.match(guide.questions[0], /검색/)
  assert.equal(guide.questions.length, 3)
})

test('role-only matching distinguishes inferred technical skills from exact job words', () => {
  const direct = recommend(pages, '기업 검색 개발자')
  assert.equal(direct.page, 2)
  assert.match(direct.reason, /직무명/)
  const related = recommend(['Spring Boot API를 구현하고 두 요청의 처리 순서를 검증했습니다.'], '백엔드 개발자')
  assert.match(related.reason, /직무별 기술 목록/)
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
