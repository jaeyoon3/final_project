import test from 'node:test'
import assert from 'node:assert/strict'
import {createSSRApp} from 'vue'
import {renderToString} from 'vue/server-renderer'
import {vueModule} from './vue-module.js'
import {guideStrategy} from '../src/domain/guide/guideStrategy.js'
import {guideContext} from '../src/domain/guide/guideContext.js'
import {writingRows} from '../src/domain/guide/writing.js'
import {useGuideDraft} from '../src/composables/useGuideDraft.js'
import {useGuideSubmission} from '../src/composables/useGuideSubmission.js'

const {default:GuidePage}=await import(vueModule(new URL('../src/pages/GuidePage.vue',import.meta.url)))
const document={documentId:4,fileName:'포트폴리오.pdf',pages:['결제 재시도 시 중복 승인을 차단했습니다.']}
const evidence={id:'D1',type:'DOCUMENT',documentId:4,quote:document.pages[0],page:1,validationStatus:'PDF_TEXT_MATCHED'}
const record={applicationId:7,revision:3,companyId:8,roleName:'서버 개발',documents:[document],
  guides:[{guideId:10,changeReasons:[],createdAt:'2026-12-12'}],disclosures:[]}
const issue={id:'I2',title:'모바일 결제 안정성',summary:'간편 결제 채널을 확대합니다.',
  sourcePhrase:'간편 결제 채널 확대',roleRelevance:'재시도 때 거래 정합성이 중요합니다.',
  evidence:[{id:'C1',quote:'[보고서 발췌] 20261116001482 · 결제 · 영업의 현황 · 간편 결제 채널 확대'}]}
const experience={id:'E1',title:'결제 API 개발',reason:'오류를 처리했습니다.',companyIssueIds:['I1','I2'],evidence:[evidence]}
const question={id:'Q1',experienceRef:'E1',companyIssueRef:'I2',question:'간편 결제 채널 확대 시 중복 승인을 어떻게 막을까요?',
  intent:'재시도 정책을 확인합니다.',answerGuide:'승인 응답이 지연된 경우를 예로 들어 보세요.',evidence:[evidence]}
const advice={kind:'RESUME',experienceRef:'E1',companyIssueRef:'I2',documentCitationId:'D1',
  focus:'결제 재시도 시 직접 설계한 승인 중복 검사 조건을 강조하세요.',
  reason:'간편 결제 채널 확대에 필요한 거래 안정성을 보여 줍니다.',
  nextStep:'실제로 확인한 추가 예외 조건이 있다면 보충하세요.',suggestion:document.pages[0]}
const guide={schemaVersion:'guide-response-v4',applicationId:7,guideId:10,changeReasons:[],
  generation:{modelId:'gpt-6.1-sol',savedToDatabase:true,promptVersion:'guide-prompt-v5-disclosures'},
  applicationInput:{applicationRevision:3,selectedDocumentId:4},recommendedExperiences:[experience],
  companyIssues:[{id:'I1',title:'해외 진출',summary:'해외 시장에 진출합니다.'},issue],
  interviewQuestions:[question],writingSuggestions:[advice]}
const legacy={...guide,generation:{...guide.generation,promptVersion:'guide-prompt-v4-writing-1'},
  interviewQuestions:[{...question,companyIssueRef:undefined,answerGuide:undefined}],
  writingSuggestions:[{...advice,companyIssueRef:undefined,focus:undefined,nextStep:undefined}]}
const render=(ai,doc=document,props={})=>renderToString(createSSRApp(GuidePage,{
  company:'예시 은행',role:record.roleName,result:{ai,document:doc},record,library:{},allowRetry:true,...props,
}))
const strategy=(ai,doc=document)=>guideStrategy(ai,writingRows(ai,doc))

test('strategy matches a question to verified advice on the same issue, even for multi-issue experiences',()=>{
  const other={...advice,kind:'COVER_LETTER',companyIssueRef:'I1',focus:'해외 사례를 추가하세요.'}
  const result={...guide,writingSuggestions:[other,advice]}
  assert.deepEqual(strategy(result).map(row=>row.text),[
    issue.summary,experience.title+' · '+advice.focus,question.question,
  ])
  const mismatch=strategy({...guide,writingSuggestions:[other]})
  assert.equal(mismatch[1].text,experience.title+' · '+issue.roleRelevance)
  const earlier={...question,id:'Q0',companyIssueRef:'I1',question:'해외 경험이 있나요?'}
  assert.deepEqual(strategy({...guide,interviewQuestions:[earlier,question]}),strategy(guide))
})

test('an issue ID must exist in both the company list and this experience',()=>{
  assert.equal(guideContext(guide,question).issue,issue)
  for(const changes of [{experienceRef:'E3'},{companyIssueRef:'I3'},{companyIssueRef:''},{companyIssueRef:undefined}])
    assert.equal(guideContext(guide,{...question,...changes}).issue,undefined)
  const unrelated={...guide,recommendedExperiences:[{...experience,companyIssueIds:['I1']}]}
  assert.equal(guideContext(unrelated,question).issue,undefined)
  assert.equal(writingRows(unrelated,document)[0].context.issue,undefined)
  assert.ok(!strategy(unrelated).some(row=>row.label==='기업 동향'))
})

test('the guide keeps PDF wording, feedback, issue context and interview preparation distinct',async()=>{
  const html=await render(guide)
  const [intro,rest]=html.split('자기소개서·이력서 문장 다듬기')
  const [writing,questions]=rest.split('면접 연습 질문')
  assert.match(intro,/기업 자료 인용[\s\S]*간편 결제 채널 확대[\s\S]*rcpNo=20261116001482/)
  for(const section of [writing,questions]){
    assert.match(section,/기업 이슈[\s\S]*모바일 결제 안정성[\s\S]*연결 경험[\s\S]*결제 API 개발/)
    assert.doesNotMatch(section,/해외 진출/)
  }
  assert.match(writing,/PDF 1쪽 · 원문 확인됨[\s\S]*강조할 점[\s\S]*수정 이유[\s\S]*보완할 점[\s\S]*추천 문장[\s\S]*문장 복사/)
  for(const field of ['focus','reason','nextStep','suggestion'])assert.ok(writing.includes(advice[field]))
  assert.match(questions,/간편 결제 채널 확대 시[\s\S]*질문 의도[\s\S]*답변 방향[\s\S]*승인 응답이 지연된 경우[\s\S]*PDF 1쪽/)
  assert.doesNotMatch(html,/추가하기 전의 분석|직무 중심 연습/)
})

test('an unmatched PDF prevents copying and keeps writing feedback out of the strategy',async()=>{
  const missing={...document,pages:[]}
  const html=await render(guide,missing)
  assert.match(html,/원문 대조 필요/)
  assert.doesNotMatch(html,/문장 복사/)
  assert.ok(!strategy(guide,missing).some(row=>row.text.includes(advice.focus)))
})

test('role-only questions and writing are identified without using a company trend',async()=>{
  const result={...guide,companyIssues:[],verifiedDisclosures:[{rceptNo:'20261116001482'}],
    recommendedExperiences:[{...experience,companyIssueIds:[]}],
    interviewQuestions:[{...question,companyIssueRef:'',question:'재시도 처리 기준은 무엇인가요?'}],
    writingSuggestions:[{...advice,companyIssueRef:'',reason:'설계 기준을 보여 줍니다.'}]}
  const html=await render(result)
  assert.deepEqual(strategy(result).map(row=>row.label),['지원서','직무 질문'])
  assert.equal(html.match(/직무 중심 연습/g)?.length,2)
  assert.match(html,/서버에서 확인한 공시 1건/)
  assert.doesNotMatch(html,/기업 이슈|기업 동향|기업 자료 인용|보고서 발췌문을 바탕으로|추가하기 전의 분석/)
})

test('legacy questions and suggestions gain no inferred links and can be read without a new request',async()=>{
  const html=await render(legacy)
  assert.match(html,/추가하기 전의 분석[\s\S]*‘다시 분석’[\s\S]*크레딧/)
  const text=html.split('자기소개서·이력서 문장 다듬기')[1].split('<aside')[0]
  assert.match(text,/수정 이유[\s\S]*문장 복사[\s\S]*면접 연습 질문/)
  assert.doesNotMatch(text,/기업 이슈|강조할 점|보완할 점|답변 방향|직무 중심 연습/)
  assert.deepEqual(strategy(legacy).map(row=>row.label),['지원서','예상 질문'])
  assert.doesNotMatch(await render(legacy,document,{readOnly:true}),/‘다시 분석’을 선택/)
})

test('opening a matching legacy SOL result reuses it until an explicit retry',async t=>{
  const analyzeApplication=t.mock.fn(async()=>({...guide,guideId:11}))
  const props={companyId:8,rows:[],library:{readApplication:async()=>structuredClone(record),
    readGuide:async()=>legacy,analyzeApplication}}
  const draft=useGuideDraft(props)
  draft.documents.value=[document]
  draft.applyRecord(record)
  draft.savedAnalysis.value=legacy
  assert.equal(draft.readyAnalysis.value,true)
  const opened=[]
  const {submit}=useGuideSubmission(props,draft,{signal:new AbortController().signal,
    picker:{value:{commitDraft:()=>true,freeze(){}}},changeView:result=>opened.push(result.ai.guideId),loadHistory(){}})
  await submit(true)
  assert.deepEqual(opened,[10])
  assert.equal(analyzeApplication.mock.callCount(),0)
  await submit(true,true)
  assert.equal(analyzeApplication.mock.callCount(),1)
  assert.equal(analyzeApplication.mock.calls[0].arguments[3],true)
  assert.deepEqual(opened,[10,11])
})
