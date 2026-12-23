import assert from 'node:assert/strict'
import test from 'node:test'
import { setImmediate as settle } from 'node:timers/promises'
import { createSSRApp, effectScope } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'
import { useReportChanges } from '../src/composables/useReportChanges.js'
import { useGuideDraft } from '../src/composables/useGuideDraft.js'
import { fromApi } from '../src/domain/company/filings.js'
import { periodicReports, topicReportLabel, verifiedPair } from '../src/domain/company/reportPeriods.js'
import { earlierHighlights, verifiedWider } from '../src/domain/company/updates.js'
import { suggestedIds, suggestText } from '../src/domain/application/applicationEvidence.js'

function report(rceptNo, title) {
  const publishedOn = rceptNo.slice(0,8).replace(/^(\d{4})(\d\d)(\d\d)$/, '$1-$2-$3')
  return { rceptNo, publishedOn, title, sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+rceptNo }
}
const q3 = report('20261113001567','분기보고서 (2026.09)')
const half = report('20260814004191','반기보고서 (2026.06)')
const final = report('20260814002787','[기재정정]사업보고서 (2025.12)')
const q1 = report('20260515002912','분기보고서 (2026.03)')
const revised = report('20260515002626','[기재정정]사업보고서 (2025.12)')
const original = report('20260313001051','사업보고서 (2025.12)')
const six = [q3, half, final, q1, revised, original]
const rows = fromApi({disclosures:six})
const calendar = periodicReports(rows)
const change = {topic:'모바일 뱅킹',description:'채널 확대',kind:'CHANGED',section:'영업의 현황',
  tags:['금융'],previousQuote:'모바일 뱅킹 제공',currentQuote:'모바일 뱅킹 채널 확대'}
const primary = {current:q3, previous:half, highlights:[], issues:[], status:'NO_MATCH'}
const wider = {current:q3, previous:q1, highlights:[change], issues:[]}

test('topic labels change at Seoul New Year without guessing legacy report months',t=>{
  const now=t.mock.method(Date,'now',()=>Date.parse('2025-12-31T14:59:59Z'))
  assert.equal(topicReportLabel(2025,'분기보고서'),'최신 보고서')
  now.mock.mockImplementation(()=>Date.parse('2025-12-31T15:00:00Z'))
  assert.equal(topicReportLabel(2025,'분기보고서'),'2025년 접수 분기보고서')
  assert.equal(topicReportLabel(2025,'[기재정정]사업보고서'),'2025년 접수 보고서')
  assert.equal(topicReportLabel(2025,'반기보고서 (2025.06)'),'2025년 6월 반기보고서')
})

test('a collapsed new application shows the past year, never during saved-guide restoration',async t=>{
  t.mock.method(Date,'now',()=>Date.parse('2026-12-22T00:00:00Z'))
  const {default:Guide}=await import(vueModule(new URL('../src/components/application/Guide.vue',import.meta.url)))
  const rows=fromApi({disclosures:[report('20251113000123','분기보고서 (2025.09)')]})
  const render=(year,opening)=>renderToString(createSSRApp(Guide,{year,opening,companyId:1,rows}))
  const html=await render(2025)
  assert.match(html,/aria-expanded="false">자세히 보기/)
  assert.match(html,/>2025년 공시 기준</)
  assert.doesNotMatch(await render(2026),/년 공시 기준/)
  assert.doesNotMatch(await render(2025,{applicationId:2,guideId:5}),/년 공시 기준/)
})

test('late annual amendments count once and do not hide earlier quarterly reports',()=>{
  const extras = ['[첨부정정] 분기보고서 (2026.09)','[기재정정] 분기보고서','분기보고서 (2027.03)','분기보고서 미제출 안내']
    .map((name,i)=>report('2026121400100'+i,name))
  const ordered = periodicReports(fromApi({disclosures:[...six.toReversed(),...extras]}))
  assert.deepEqual(ordered.map(row=>row.id),[q3,half,q1,final].map(row=>row.rceptNo))
  assert.equal(rows.length,6)
  assert.deepEqual(verifiedWider({...primary,wider},ordered),wider)
  assert.deepEqual(earlierHighlights({...primary,earlier:{...wider,current:half}},ordered),[change])
  assert.equal(verifiedWider({...primary,wider:{...wider,previous:revised}},ordered),null)
})

test('an older corrected period can be published later but must match the company calendar',()=>{
  const correction = report('20261214001001','[기재정정] 반기보고서 (2026.06)')
  const ordered = periodicReports(fromApi({disclosures:[...six,correction]}))
  assert.equal(verifiedPair(primary,ordered),false)
  assert.equal(verifiedPair({...primary,previous:correction},ordered),true)
  assert.equal(verifiedWider({...primary,wider:{...wider,previous:final}},calendar).previous.rceptNo,final.rceptNo)
  for (const previous of [{...final,title:half.title},{...final,sourceUrl:q1.sourceUrl},
    {...final,publishedOn:'2026-08-12'},report('20260701005000','분기보고서 (2026.03)')]) {
    assert.equal(verifiedWider({...primary,wider:{...wider,previous}},calendar),null)
  }
})

test('previous-year pairs reach the application without adding dates to the current calendar',t=>{
  const scope = effectScope()
  t.after(()=>scope.stop())
  const previous = report('20251114000123','분기보고서 (2025.09)')
  const comparison = {...primary,current:original,previous,highlights:[change]}
  const one = periodicReports(fromApi({disclosures:[original]}))
  assert.equal(verifiedPair(comparison,one),true)
  const draft = scope.run(()=>useGuideDraft({comparison,rows:one,library:{}}))
  assert.deepEqual(suggestedIds(draft.options.value,null,comparison),[original.rceptNo,previous.rceptNo])
  assert.deepEqual(suggestText(draft.options.value,comparison).recentIssues,['모바일 뱅킹 · 채널 확대'])
  assert.equal(one.length,1)
  for (const earlier of [{...previous,sourceUrl:original.sourceUrl},{...previous,title:'[첨부정정]분기보고서 (2025.09)'},
    {...previous,publishedOn:'2025-01-01'},report('20241114000123','분기보고서 (2024.09)')]) {
    assert.equal(verifiedPair({...comparison,previous:earlier},one),false)
  }
})

async function inspect(t,response,filings=six) {
  const scope=effectScope()
  t.after(()=>scope.stop())
  const props={companyId:96680,year:2026,calendar:{},rows:fromApi({disclosures:filings})}
  t.mock.method(globalThis,'fetch',async url=>{
    assert.equal(url,'/api/v1/companies/96680/disclosures/changes?year=2026')
    return Response.json(response)
  })
  const state=scope.run(()=>useReportChanges(props))
  await settle()
  return state
}

test('a wider match and both cited receipts are suggested in the application',async t=>{
  const state=await inspect(t,{...primary,wider})
  const selection=state.comparison.value
  assert.equal(state.heading.value.previous.rceptNo,q1.rceptNo)
  assert.deepEqual(suggestedIds(rows,null,selection),[q3.rceptNo,q1.rceptNo,half.rceptNo])
  assert.match(suggestText(rows,selection).recentIssues[0],/채널 확대/)
  assert.doesNotMatch(suggestText(rows.filter(row=>row.id!==q1.rceptNo),selection).recentIssues.join(),/채널 확대/)
})

test('the preceding year can fill a gap ahead of a late amendment without allowing a superseded prior source',()=>{
  const amendment = report('20260515002626','[기재정정]사업보고서 (2024.12)')
  const previous = report('20251114000123','분기보고서 (2025.09)')
  const reports = periodicReports(fromApi({disclosures:[original,amendment]}))
  const pair = {current:original,previous,wider:{current:original,previous:amendment,issues:[],highlights:[change]}}
  assert.equal(verifiedPair(pair,reports),true)
  assert.equal(verifiedWider(pair,reports).previous.rceptNo,amendment.rceptNo)
  const superseded = report('20250313000001','사업보고서 (2024.12)')
  assert.equal(verifiedWider({...pair,wider:{...pair.wider,previous:superseded}},reports),null)
})

test('numbers are tied to their own receipt pair and an earlier update never becomes a current issue',async t=>{
  const metric={topic:'사업장',description:'2개 → 3개',previousQuote:'2개 사업장',currentQuote:'3개 사업장'}
  const state=await inspect(t,{...primary,status:'CHANGED',issues:[metric],earlier:{...wider,current:half}})
  assert.equal(state.older.value.length,1)
  state.active.value='EARLIER'
  assert.equal(state.heading.value.current.rceptNo,half.rceptNo)
  assert.equal(state.comparison.value.current.rceptNo,q3.rceptNo)
  assert.deepEqual(suggestText(rows,state.comparison.value).recentIssues,['사업장 · 2개 → 3개'])
})

test('a single verified report keeps its topics while its comparison is unavailable',async t=>{
  const interests = [{topic:'비대면 금융',section:'영업의 현황',quote:'모바일뱅킹 이용 현황'}]
  const state = await inspect(t,{status:'INSUFFICIENT',current:q3,previous:null,interests},[q3])
  assert.deepEqual(state.interests.value,interests)
  assert.equal(state.primary.value,null)
  assert.equal(state.comparison.value.previous,null)
  assert.deepEqual(suggestText(rows,state.comparison.value).recentIssues,['비대면 금융 · 모바일뱅킹 이용 현황'])
})

test('unverified previous reporting metadata is not forwarded alongside a verified latest topic',async t=>{
  const interests = [{topic:'전자금융',section:'영업의 현황',quote:'전자금융 서비스 이용 현황'}]
  const state = await inspect(t,{...primary,previous:revised,highlights:[change],interests})
  assert.equal(state.primary.value,null)
  assert.equal(state.comparison.value.previous,null)
  assert.deepEqual(suggestText(rows,state.comparison.value).recentIssues,['전자금융 · 전자금융 서비스 이용 현황'])
})

test('without reports the real component links to other filings without a comparison call',async t=>{
  t.mock.method(Date,'now',()=>Date.parse('2026-12-22T00:00:00Z'))
  const {default:Changes}=await import(vueModule(new URL('../src/components/company/Changes.vue',import.meta.url)))
  const fetch=t.mock.method(globalThis,'fetch',async()=>{throw new Error('unexpected request')})
  const item=report('20261216005000','신규시설투자')
  const app=createSSRApp(Changes,{year:2026,companyId:1,calendar:{},rows:fromApi({disclosures:[item]})})
  const html=await renderToString(app)
  assert.match(html,/최근에 접수된 다른 공시/)
  assert.match(html,/기업 공시와 내 경험을 연결해 보세요/)
  assert.ok(html.includes(item.sourceUrl))
  assert.equal(fetch.mock.callCount(),0)
})

test('only selected sources and actual user inputs can justify a preparation match',t=>{
  const scope=effectScope()
  t.after(()=>scope.stop())
  const interests=[{topic:'식품 보관',section:'주요 사업',quote:'냉장 운송을 도입했습니다.'}]
  const comparison={current:q3,previous:half,highlights:[change],interests}
  const draft=scope.run(()=>useGuideDraft({comparison,rows,library:{}}))
  draft.role.value='품질 관리'
  draft.evidence.value={ids:[q3.rceptNo,half.rceptNo],keywords:['모바일','냉장']}
  assert.equal(draft.focus.value.matched,false)
  draft.posting.value='모바일 상담'
  assert.equal(draft.focus.value.previous.rceptNo,half.rceptNo)
  draft.evidence.value.ids=[q3.rceptNo]
  assert.equal(draft.focus.value.previous,null)
  assert.equal(draft.focus.value.matched,false)
  draft.documents.value=[{documentId:1,pages:['냉장 창고의 온도를 점검했습니다.']}]
  assert.equal(draft.focus.value.item.topic,'식품 보관')
  assert.match(draft.focus.value.idea,/PDF.*냉장/)
  draft.evidence.value.ids=[half.rceptNo]
  assert.equal(draft.focus.value,null)
})
