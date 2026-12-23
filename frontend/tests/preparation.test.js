import test from 'node:test'
import assert from 'node:assert/strict'
import {preparationInput,savedReferences,practiceGuide} from '../src/domain/application/preparation.js'
import {matchingGuide,existingGuide,unchangedApplication,verifyPage} from '../src/domain/guide/savedGuide.js'

const disclosures=[
  {rceptNo:'20260811000001',publishedOn:'2026-08-11',title:'반기보고서'},
  {rceptNo:'20261112000001',publishedOn:'2026-11-12',title:'분기보고서'},
]
const documents=[{documentId:2,fileName:'a.pdf'},{documentId:9,fileName:'b.pdf'}]
const evidence={ids:disclosures.map(d=>d.rceptNo),keywords:['GPUaaS','멱등성'],recentIssues:['중복 할당 방지']}
const payload=preparationInput(3,' 개발 ',' API 개발 ',documents,evidence,savedReferences(disclosures))
const record={...payload,documents,revision:5,applicationId:7,guides:[{guideId:10,changeReasons:[]}]}
const guide={schemaVersion:'guide-response-v4',applicationId:7,guideId:10,changeReasons:[],
  companyIssues:[],recommendedExperiences:[],interviewQuestions:[],generation:{modelId:'gpt-6.1-sol',savedToDatabase:true},
  applicationInput:{selectedDocumentId:2,applicationRevision:5}}
test('save selection order independent of the sorted calendar, with separate posting and issues',()=>{
  assert.deepEqual(payload.disclosures,disclosures)
  assert.deepEqual(payload.documentIds,[2,9])
  assert.equal(payload.postingText,'API 개발')
  assert.equal(payload.roleName,'개발')
  assert.deepEqual(payload.recentIssues,evidence.recentIssues)
  assert.deepEqual(payload.keywords,evidence.keywords)
  assert.throws(()=>preparationInput(3,'개발','',documents,evidence,[]),/선택한 공시/)
})
test('a changed posting, filing order or keyword requires a new revision',()=>{
  assert.ok(unchangedApplication(record,payload))
  for(const delta of [{postingText:null},{keywords:[]},{disclosures:disclosures.slice().reverse()},{documentIds:[2]}])
    assert.equal(unchangedApplication(record,{...payload,...delta}),false)
})
test('a saved SOL result may only be reopened for the exact revision, document and application',async()=>{
  const calls=[]
  const api={async readGuide(id){calls.push(id);return guide}}
  assert.equal(await existingGuide(api,record,2),guide)
  assert.deepEqual(calls,[10])
  assert.equal(await existingGuide(api,record,9),null)
  assert.equal(matchingGuide(guide,{...record,revision:6},2),false)
  assert.equal(matchingGuide({...guide,changeReasons:['COMPANY_DATA_CHANGED']},record,2),false)
  assert.equal(matchingGuide(guide,{...record,applicationId:12},2),false)
  assert.equal(await existingGuide({readGuide:async()=>({...guide,generation:{savedToDatabase:true,modelId:'other'}})},record,2),null)
})
test('PDF citations only match on the indicated page after whitespace normalization',()=>{
  const pages=['설계 문서','중복 요청\n방지']
  assert.ok(verifyPage(pages,{page:2,quote:'중복 요청 방지'}))
  assert.equal(verifyPage(pages,{page:1,quote:'중복 요청 방지'}),false)
  assert.equal(verifyPage(pages,{page:3,quote:'방지'}),false)
})
test('offline guide cites the page within the recommended file',()=>{
  const input=[{pages:['인사'],fileName:'one'},{pages:['메모','Java Spring Boot API 요청의 중복 처리를 방지하고 테스트 코드를 구현했습니다.'],fileName:'two'}]
  const recommendation=practiceGuide(input,'Java Spring Boot API 개발','API 테스트',[],evidence,null)
  assert.equal(recommendation.fileName,'two')
  assert.equal(recommendation.page,2)
})
