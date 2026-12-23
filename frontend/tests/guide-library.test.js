import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { vueModule } from './vue-module.js'

const { default: MyApplications } = await import(vueModule(new URL('../src/components/application/MyApplications.vue', import.meta.url)))
const { default: GuidePage } = await import(vueModule(new URL('../src/pages/GuidePage.vue', import.meta.url)))
const render = (component, props) => renderToString(createSSRApp(component,{library:{},...props}))

test('the guide library has its own page, search, status filters and no open modal', async () => {
  const html=await render(MyApplications,{state:{query:'삼성 백엔드',status:'changed',sort:'guides'}})
  assert.match(html,/^<main\b/)
  assert.match(html,/<h1[^>]*>내 지원 가이드<\/h1>/)
  assert.match(html,/<input(?=[^>]*aria-label="내 지원 검색")(?=[^>]*value="삼성 백엔드")/)
  assert.match(html,/aria-pressed="true"[^>]*>분석 후 변경/)
  assert.match(html,/<select aria-label="지원 기록 정렬">.*분석 많은 순/)
  assert.doesNotMatch(html,/<dialog[^>]*\bopen\b/)
})

test('profile uses the same management controls without nesting a second main',async()=>{
  const html=await render(MyApplications,{embedded:true})
  assert.match(html,/^<section\b/)
  assert.match(html,/aria-label="지원 이력"/)
  assert.match(html,/내 지원 검색/)
  assert.doesNotMatch(html,/<main|<h1|새 지원 준비/)
})

test('analysis deletion is only offered for a saved guide in this application',async()=>{
  const ai={guideId:9,applicationId:7,applicationInput:{applicationRevision:1},companyIssues:[],
    recommendedExperiences:[],interviewQuestions:[],writingSuggestions:[]}
  const props={company:'기업',role:'직무',result:{ai,document:{pages:[]}},allowRetry:true}
  const record={applicationId:7,revision:1,guides:[{guideId:9}]}
  const normal=await render(GuidePage,{...props,record})
  assert.match(normal,/이 분석 삭제/)
  assert.match(normal,/지원 목록/)
  assert.match(normal,/지원 수정/)
  assert.doesNotMatch(await render(GuidePage,{...props,record:{...record,guides:[]}}),/이 분석 삭제/)
  const readOnly=await render(GuidePage,{...props,record,readOnly:true})
  assert.match(readOnly,/이 분석 삭제/)
  assert.doesNotMatch(readOnly,/>지원 수정<|>다시 분석</)
})
