import test from 'node:test'
import assert from 'node:assert/strict'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'
import { careerFocus, writingPoint } from '../src/domain/application/careerFocus.js'
import { verifiedHighlights } from '../src/domain/company/updates.js'

const { default:FocusPanel } = await import(vueModule(new URL('../src/components/application/FocusPanel.vue', import.meta.url)))
const render = focus => renderToString(createSSRApp(FocusPanel, { focus }))
const filing = (rceptNo, title) => ({
  rceptNo, title, sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + rceptNo,
})
const current = filing('20251114001482', '분기보고서 (2025.09)')
const previous = filing('20250814003699', '반기보고서 (2025.06)')
const reports = [{id:current.rceptNo}, {id:previous.rceptNo}]
const transfer = {
  topic:'금융 서비스', description:'메뉴 변경', section:'영업 현황', tags:['디지털 금융'],
  previousQuote:'이체를 지원합니다.', currentQuote:'송금과 잔액조회를 제공합니다.',
}
const shipping = {
  topic:'해상운송', description:'검사 절차 변경', section:'판매 경로', tags:[],
  previousQuote:'국내 출고', currentQuote:'수출 화물의 통관 검사를 진행합니다.',
}
const change = { current, previous, highlights:[transfer,shipping] }
const topic = { topic:'배터리', quote:'리튬 이온 배터리 전극 코팅 공정을 제어합니다.', section:'사업의 개요' }
const choose = (view, role, posting='', pages=[]) => careerFocus(view, current.rceptNo, role, posting, pages)

test('business changes are independent of numeric issues and require a cited pair', () => {
  const pair = {...change, highlights:[transfer]}
  assert.equal(verifiedHighlights(pair,reports).length,1)
  assert.deepEqual(verifiedHighlights(pair,reports.toReversed()),[])
  assert.deepEqual(verifiedHighlights({...pair,previous:current},reports),[])
  assert.deepEqual(verifiedHighlights({...pair,current:{...current,sourceUrl:'https://example.org/'}},reports),[])
  assert.deepEqual(verifiedHighlights({...pair,highlights:[{...transfer,section:''},{...transfer,currentQuote:transfer.previousQuote}]},reports),[])
})

test('the same rule ranks current excerpts by role, posting and PDF regardless of industry', () => {
  const direct = choose(change,'수출 관리','송금 API 설계',['송금 기록을 검증했습니다.'])
  assert.equal(direct.item, shipping)
  assert.match(direct.idea, /지원 직무명.*수출/)
  assert.match(direct.question, /수출/)
  const posted = choose(change, '기획', '통관 검사 담당', ['송금 경험이 있습니다.'])
  assert.equal(posted.item, shipping)
  assert.match(posted.idea, /채용 공고.*통관/)
  const pdf = choose(change, '기획', '', ['화물 검사를 진행했습니다.'])
  assert.equal(pdf.item, shipping)
  assert.match(pdf.idea, /PDF.*화물/)
  const all = choose(change,'송금 개발','송금 업무',['송금 기능을 구현했습니다.'])
  assert.equal(all.item, transfer)
  assert.match(all.idea, /직무명·채용 공고·PDF.*송금/)
})

test('a topic with matching evidence can outrank a change without implying that the topic is new', async () => {
  for (const view of [{current},change]) {
    const focus = choose({...view, interests:[topic]}, '배터리 품질')
    assert.equal(focus.previous, null)
    assert.equal(focus.item.currentQuote, topic.quote)
    const html = await render(focus)
    assert.match(html, /정기보고서 주제/)
    assert.ok(html.includes(topic.quote) && html.includes(current.sourceUrl))
    assert.ok(!html.includes(previous.sourceUrl))
    assert.doesNotMatch(html,/변화|추가|신규|undefined/)
  }
})

test('numeric changes show both sources and keep the quoted counts separate from PDF advice', async () => {
  const count = {topic:'특허 등록', description:'6건 → 7건', previousQuote:'특허 6건', currentQuote:'특허 7건'}
  const focus = choose({current,previous,issues:[count]}, '특허 관리')
  const html = await render(focus)
  assert.match(html,/정기보고서 변화/)
  for (const text of [count.previousQuote, count.currentQuote, previous.sourceUrl, current.sourceUrl]) {
    assert.ok(html.includes(text))
  }
  assert.doesNotMatch(html, /undefined|공시 근거 ·/)
  const advice = writingPoint(focus, '특허 등록을 관리했습니다.')
  assert.match(advice, /특허/)
  assert.doesNotMatch(advice, /6건|7건/)
})

test('no overlap shows a neutral comparison prompt, never a match inferred from a tag, label or earlier text', () => {
  const focus = choose(change, '디지털 금융', '이체', ['지원 직무 경험, 직무 관련 기술'])
  assert.equal(focus.matched, false)
  assert.equal(focus.words,'')
  assert.match(focus.idea,/겹치는 표현을 찾지 못했어요/)
  assert.match(focus.question,/금융 서비스/)
  assert.equal(writingPoint(focus, '이체를 구현했습니다.'), null)
  assert.equal(choose(change, 'IT 백엔드').matched, false)
})

test('the practice writing point checks the chosen quote instead of reusing another page', () => {
  const focus = choose(change, '기획', '', ['통관 서류를 검증했습니다.', '창고에서 재고를 관리했습니다.'])
  assert.match(writingPoint(focus, '통관 서류를 검증했습니다.'), /통관/)
  assert.equal(writingPoint(focus, '창고에서 재고를 관리했습니다.'), null)
  assert.equal(writingPoint(focus, ''), null)
})

test('do not invent evidence from an old receipt, a removal or a broken pair', () => {
  assert.equal(choose(null, '기획'), null)
  assert.equal(choose(change,'  '),null)
  assert.equal(careerFocus(change,previous.rceptNo,'기획'),null)
  assert.equal(choose({...change,previous:null}, '기획'),null)
  assert.equal(choose({...change,previous:current}, '기획'),null)
  assert.equal(choose({current,interests:[{...topic,quote:' '}]}, '배터리'),null)
  for (const item of [{...transfer,kind:'REMOVED'}, {...transfer,currentQuote:transfer.previousQuote}, {...transfer,previousQuote:''}]) {
    assert.equal(choose({...change,highlights:[item]},'송금'),null)
  }
})
