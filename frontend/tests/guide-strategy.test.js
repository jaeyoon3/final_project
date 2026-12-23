import {test} from 'node:test'
import assert from 'node:assert/strict'
import {createSSRApp} from 'vue'
import {renderToString} from 'vue/server-renderer'
import {vueModule} from './vue-module.js'
import {guideStrategy} from '../src/domain/guide/guideStrategy.js'
import {writingRows} from '../src/domain/guide/writing.js'

const {default:SolGuide}=await import(vueModule(new URL('../src/components/guide/SolGuide.vue',import.meta.url)))
const document={documentId:4,pages:['주문 API 중복 요청을 검증했습니다.']}
const evidence={id:'D2',type:'DOCUMENT',quote:'중복 요청을 검증했습니다.',page:1,documentId:4,validationStatus:'PDF_TEXT_MATCHED'}
const guide={
  applicationInput:{selectedDocumentId:4},
  companyIssues:[
    {id:'I1',title:'다른 과제',summary:'연결되지 않은 이슈입니다.'},
    {id:'I2',title:'주문 처리',summary:'주문량이 늘었습니다. 다음 문장입니다.'},
  ],
  recommendedExperiences:[
    {id:'E1',title:'검색',companyIssueIds:['I1']},
    {id:'E2',title:'주문 API',companyIssueIds:['I2'],evidence:[evidence]},
  ],
  interviewQuestions:[
    {id:'Q1',question:'검색은 어떻게 했나요?',experienceRef:'E1'},
    {id:'Q2',question:'중복 주문을 어떻게 막았나요?',experienceRef:'E2'},
  ],
  writingSuggestions:[{kind:'COVER_LETTER',experienceRef:'E2',documentCitationId:'D2',
    reason:'재시도 조건을 설명하세요.',suggestion:'[가상 사례] 중복 요청을 검증했습니다.'}],
}
test('strategy keeps the company issue, PDF advice and question attached to one experience',()=>{
  const rows=guideStrategy(guide,writingRows(guide,document))
  assert.deepEqual(rows.map(r=>r.text),['주문량이 늘었습니다.','[가상 사례] 주문 API · 재시도 조건을 설명하세요.','중복 주문을 어떻게 막았나요?'])
})
test('missing company links, questions or unverified advice never pull in unrelated details',()=>{
  const partial={...guide,recommendedExperiences:[{...guide.recommendedExperiences[1],companyIssueIds:[]}],interviewQuestions:[]}
  const rows=guideStrategy(partial,writingRows(partial,{documentId:4,pages:[]}))
  assert.equal(rows.length,1)
  assert.match(rows[0].text,/주문 API/)
  assert.doesNotMatch(rows[0].text,/재시도 조건/)
  assert.deepEqual(guideStrategy({}),[])
})
test('a long summary uses the linked title and skips the rest without chopping a sentence',()=>{
  const long={...guide,companyIssues:[{id:'I1',title:'PCIe 6.0 개발',summary:'PCIe 6.0 '+ '신규 서버 '.repeat(14)+'적용을 준비합니다.'}]}
  assert.equal(guideStrategy(long)[0].text,'PCIe 6.0 개발')
})
test('experience citations keep the quote and page verification without rendering the full PDF page',async()=>{
  const html=await renderToString(createSSRApp(SolGuide,{guide,document}))
  assert.match(html,/PDF 1쪽 · 인용 1개 확인됨/)
  assert.ok(html.includes('<blockquote>'+evidence.quote+'</blockquote>'))
  assert.ok(!html.includes('이 페이지 전체 보기') && !html.includes(document.pages[0]))
})
test('company sources render one article with accessible original links and escaped excerpts',async()=>{
  const quote='[공시 접수] 20261116001482 · 2026-11-16 · 분기보고서\n[보고서 발췌] 20261116001482 · AI · 1. 사업의 개요 · 본문 · 사례 <script>'
  const data={...guide,companyIssues:[{...guide.companyIssues[1],evidence:[{id:'C1',quote}]}]}
  const html=await renderToString(createSSRApp(SolGuide,{guide:data,document}))
  assert.equal(html.match(/<article class="source-card"/g)?.length,1)
  assert.match(html,/공시 접수[\s\S]*분기보고서[\s\S]*보고서 발췌[\s\S]*사례 &lt;script&gt;/)
  assert.doesNotMatch(html,/\[공시 접수\]|\[보고서 발췌\]/)
  assert.equal(html.match(/rcpNo=20261116001482" target="_blank" rel="noopener noreferrer"/g)?.length,2)
})
test('a change leads with the topic and summary, with each DART link next to its own excerpt',async()=>{
  const quote=[
    '20260814003699 → 20261116001482 · CHANGED · 서버 SSD PM1763 · 6. 주요계약 및 연구개발활동 · 서버 SSD · 개발 → 양산',
    '이전 발췌: 인터페이스 개발',
    '현재 발췌: 기업용 SSD 양산',
  ].join('\n')
  const data={...guide,companyIssues:[{...guide.companyIssues[1],evidence:[{id:'C1',quote}]}]}
  const html=await renderToString(createSSRApp(SolGuide,{guide:data,document}))
  const card=html.match(/<article class="change-card"[^>]*>([\s\S]+?)<\/article>/)?.[1]
  assert.ok(card)
  assert.match(card,/<h5[^>]*>서버 SSD PM1763<\/h5>[\s\S]*CHANGED[\s\S]*개발 → 양산/)
  assert.ok(card.indexOf('개발 → 양산') < card.indexOf('20260814003699'))
  assert.match(card,/이전 발췌[\s\S]*rcpNo=20260814003699"[\s\S]*인터페이스 개발[\s\S]*현재 발췌[\s\S]*rcpNo=20261116001482"[\s\S]*기업용 SSD 양산[\s\S]*6\. 주요계약 및 연구개발활동 · 서버 SSD/)
})
test('strategy precedes the details and comparison cards preserve ordinary text and safe links',async()=>{
  const pair='20260814003699 → 20261116001482 · '
  const quote=['일반 근거 <script>','CHANGED · 서버 SSD · 개발 → 양산','ADDED · 신규 언급']
    .map((text,i)=>i?pair+text+'\n이전 발췌: 이전 '+i+'\n현재 발췌: 현재 '+i:text).join('\n')
  const data={...guide,companyIssues:[{...guide.companyIssues[1],evidence:[{id:'C1',quote}]}]}
  const html=await renderToString(createSSRApp(SolGuide,{guide:data,document}))
  assert.ok(html.includes('핵심 전략') && html.indexOf('핵심 전략')<html.indexOf('직무와 연결되는 기업 이슈'))
  assert.equal(html.match(/class="change-card"/g)?.length,2)
  assert.match(html,/일반 근거 &lt;script&gt;/)
  assert.match(html,/class="kind CHANGED"/)
  assert.match(html,/class="kind ADDED"/)
  assert.match(html,/https:\/\/dart\.fss\.or\.kr\/dsaf001\/main\.do\?rcpNo=20260814003699/)
  assert.match(html,/이전 1[\s\S]*현재 1[\s\S]*이전 2[\s\S]*현재 2/)
  assert.match(html,/자기소개서·이력서 문장 다듬기/)
})
