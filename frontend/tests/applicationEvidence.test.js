import test from 'node:test'
import assert from 'node:assert/strict'
import {
  addFilings, editEntry, emptyRemovals, filingOptions, markRemoved, matchingFilings, refreshText,
  restoredRemovals, suggestedIds, suggestText,
} from '../src/domain/application/applicationEvidence.js'
import {preparationInput} from '../src/domain/application/preparation.js'

const current={id:'20261116001319',date:'2026-11-16',type:'정기보고서',title:'분기보고서 (2026.09)'}
const previous={id:'20260814002448',date:'2026-08-14',type:'정기보고서',title:'반기보고서 (2026.06)'}
const event={id:'20261122011001',date:'2026-11-22',type:'기타공시',title:'공급계약 체결'}
const correction={...event,id:'20261203011001',date:'2026-12-03'}
const rows=filingOptions([current,previous,event,correction,event])
const first={kind:'CHANGED',topic:'클라우드 · GPUaaS',description:'GPU·NPU·DPU 통합 제공 문구가 추가됐습니다.',
  previousQuote:'클라우드 학습',currentQuote:'단일 플랫폼에서 GPU·NPU·DPU 제공',tags:['GPUaaS','백엔드']}
const second={kind:'ADDED',topic:'AI 연구 활동',description:'사이버 보안 특화 파운데이션 모델 개발',
  previousQuote:'앞 문맥',currentQuote:'사이버 보안 특화 파운데이션 모델 개발',tags:['AI','보안']}
const priorOnly={kind:'REMOVED',topic:'과거 활동',description:'사업 종료로 단정 금지'}
const comparison={current:{rceptNo:current.id},previous:{rceptNo:previous.id},highlights:[first,second,priorOnly],
  interests:[{topic:'로보틱스',quote:'자율주행 로봇 연구'}]}

test('keeps distinct receipts, prefills a selected filing and both periodic reports',()=>{
  assert.equal(rows.length,4)
  assert.deepEqual(suggestedIds(rows,event,comparison),[event.id,current.id,previous.id])
  assert.deepEqual(suggestedIds(rows,current,comparison),[current.id,previous.id,correction.id])
  assert.deepEqual(suggestedIds(rows,null,null),[current.id,previous.id,correction.id])
  assert.deepEqual(suggestedIds([event],null,comparison),[event.id])
  assert.deepEqual(suggestedIds([],current,comparison),[])
})

test('3, 5 and 10 filing presets keep the opening receipt, comparison pair and latest reports ahead of other filings',()=>{
  const amended={...current,id:'20261124001319',date:'2026-11-24'}
  const updated={...previous,id:'20261123002448',date:'2026-11-23'}
  const extra=Array.from({length:6},(_,i)=>({
    ...event,id:'2026121000000'+i,date:'2026-12-10',
  }))
  const options=filingOptions([...rows,...extra,updated,amended,extra[0]])
  const original=options.map(r=>r.id)
  const expected=[event,current,previous,amended,updated,...extra.toReversed()].map(r=>r.id)
  for(const count of [3,5,10,3]){
    assert.deepEqual(suggestedIds(options,event,comparison,count),expected.slice(0,count))
  }
  assert.deepEqual(options.map(r=>r.id),original)
})

test('presets use only available receipts when fewer than requested exist',()=>{
  for(const count of [5,10]){
    assert.deepEqual(suggestedIds(rows,current,comparison,count),[current.id,previous.id,correction.id,event.id])
    assert.deepEqual(suggestedIds([event],current,comparison,count),[event.id])
    assert.deepEqual(suggestedIds([],event,comparison,count),[])
  }
})

test('changing presets keeps edited suggestions and saves ordered disclosures separately from the posting',()=>{
  const older={...event,id:'20260612000123',date:'2026-06-12'}
  const options=filingOptions([...rows,older])
  const before=suggestText([event,current,previous],comparison)
  const removed=emptyRemovals()
  markRemoved(removed,'keywords','GPUaaS')
  const edited={keywords:['장애 대응',...before.keywords.filter(t=>t!=='GPUaaS')],
    recentIssues:['서비스 복구 경험',...before.recentIssues]}
  const ids=suggestedIds(options,event,comparison,5)
  const next=suggestText(ids.map(id=>options.find(r=>r.id===id)),comparison)
  const evidence={ids,...refreshText(edited,before,next,removed)}
  const saved=preparationInput(1,'백엔드','채용 본문',[{documentId:7}],evidence,options)
  assert.deepEqual(saved.disclosures.map(r=>r.rceptNo),[event.id,current.id,previous.id,correction.id,older.id])
  assert.deepEqual(saved.keywords,edited.keywords)
  assert.deepEqual(saved.recentIssues,edited.recentIssues)
  assert.equal(saved.postingText,'채용 본문')
})

test('search matches normalized names and receipts, bulk add is distinct and bounded',()=>{
  assert.equal(matchingFilings(rows,'공 급 계약').length,2)
  assert.deepEqual(matchingFilings(rows,previous.id),[previous])
  assert.deepEqual(matchingFilings(rows,'2026-08'),[previous])
  const selected=addFilings([event.id], [...rows,...Array.from({length:50},(_,i)=>({id:String(i)}))])
  assert.equal(selected.length,20)
  assert.equal(new Set(selected).size,20)
  assert.equal(selected[0],event.id)
})

test('recent issues use both selected receipts and concrete change descriptions',()=>{
  const result=suggestText([current,previous,event],comparison)
  assert.ok(result.keywords.includes('GPUaaS'))
  assert.ok(result.keywords.includes('사이버 보안'))
  assert.match(result.recentIssues[0],/통합 제공/)
  assert.ok(result.recentIssues.some(t=>t.includes('문구 추가') && t.includes('파운데이션')))
  assert.ok(!result.recentIssues.some(t=>t.includes('사업 종료')))
  assert.ok(!result.keywords.includes('백엔드'))
})

test('a stored AI item only prioritizes exact evidence, never injects model text',()=>{
  const ai={...second,interpretation:'외부 모델의 임의 주장'}
  const result=suggestText([current,previous],comparison,[ai])
  assert.match(result.recentIssues[0],/사이버 보안/)
  assert.ok(!JSON.stringify(result).includes('외부 모델'))
  assert.match(suggestText([current,previous],comparison,[{...ai,currentQuote:'다른 원문'}]).recentIssues[0],/GPU/)
})

test('multiword technology names remain a single keyword',()=>{
  const topics={...comparison,interests:[{topic:'금융',quote:'Programmable   Money 기반 결제 플랫폼'}]}
  const {keywords}=suggestText([current],topics)
  assert.ok(keywords.includes('Programmable Money'))
  assert.ok(!keywords.includes('Programmable') && !keywords.includes('Money'))
})

test('sentence transitions and suffixes of measurements are not subjects',()=>{
  const topics={current:comparison.current,interests:[
    {topic:'임베디드 금융',quote:'또한 임베디드 금융을 제공합니다.'},
    {topic:'통신',quote:'특히, 100GHz 이상의 대역을 사용합니다.'}
  ]}
  assert.deepEqual(suggestText([current],topics).keywords,['임베디드 금융','통신'])
})

test('nontechnical keywords come from subjects and quotes, never unrelated role tags',()=>{
  const row={...first,topic:'조리 관리',description:'검수 범위 확대',currentQuote:'식자재 검수 절차를 추가했습니다.',tags:['개발자','백엔드']}
  const evidence=suggestText([current,previous],{...comparison,highlights:[row],interests:[]})
  assert.deepEqual(evidence.keywords,['조리 관리','식자재 검수'])
})

test('late comparison after restoring a record lets deselection clear only the generated entries',()=>{
  const suggestions=suggestText([current,previous],comparison)
  const restored={keywords:['개인 관심사',suggestions.keywords[0]],recentIssues:[suggestions.recentIssues[0]]}
  const removed=restoredRemovals(restored,suggestions)
  assert.deepEqual(refreshText(restored,suggestions,suggestions,removed),restored)
  const cleared=refreshText(restored,suggestions,suggestText([],comparison),removed)
  assert.deepEqual(cleared,{keywords:['개인 관심사'],recentIssues:[]})
})

test('unselecting a filing removes ungrounded comparisons and empty selection clears auto fields',()=>{
  assert.deepEqual(suggestText([current],comparison).recentIssues,['로보틱스 · 자율주행 로봇 연구'])
  const older=suggestText([previous],comparison)
  assert.ok(!JSON.stringify(older).includes('로보틱스'))
  assert.match(older.recentIssues[0],/공시 제목 · 반기보고서/)
  assert.deepEqual(suggestText([],comparison),{keywords:[],recentIssues:[]})
  assert.deepEqual(suggestText([event],comparison).keywords,['공급계약'])
})

test('late responses and changes to the selected reports preserve edits and removals',()=>{
  const previousText=suggestText([current],null)
  const userText={keywords:['재시도',...previousText.keywords],recentIssues:['개인 관심사']}
  const next=suggestText([current,previous],comparison)
  const removed=emptyRemovals()
  markRemoved(removed,'keywords','gpuaas')
  markRemoved(removed,'recentIssues',next.recentIssues[0])
  const merged=refreshText(userText,previousText,next,removed)
  assert.ok(merged.keywords.includes('재시도'))
  assert.ok(!merged.keywords.includes('GPUaaS'))
  assert.ok(!merged.recentIssues.includes(next.recentIssues[0]))
  assert.ok(merged.recentIssues.includes('개인 관심사'))
  assert.deepEqual(refreshText(merged,next,suggestText([],comparison),removed),{keywords:['재시도'],recentIssues:['개인 관심사']})
  const restored=restoredRemovals(merged,next)
  assert.deepEqual(refreshText(merged,next,next,restored),merged)
})

test('keyword entry supports multiple terms and issue entry retains commas',()=>{
  assert.deepEqual(editEntry(['API'],'keywords','인프라,  동시성  제어 '),['API','인프라','동시성 제어'])
  assert.deepEqual(editEntry(['API','이전'],'keywords','새 항목','이전'),['API','새 항목'])
  assert.deepEqual(editEntry([],'recentIssues','GPU, NPU 제공'),['GPU, NPU 제공'])
  assert.throws(()=>editEntry(['API'],'keywords','ＡＰＩ'),/이미/)
  assert.throws(()=>editEntry([],'keywords','AI, ai'),/이미/)
  assert.throws(()=>editEntry([],'recentIssues','   '),/입력/)
})

test('limits apply to individual and bulk edits and long automatic excerpts',()=>{
  assert.throws(()=>editEntry([],'keywords','A'.repeat(51)),/50자/)
  assert.throws(()=>editEntry([],'recentIssues','이'.repeat(451)),/450자/)
  assert.throws(()=>editEntry([],'keywords',Array.from({length:13},(_,i)=>'색인'+i).join(',')),/12개/)
  const issues=Array.from({length:6},(_,i)=>'이슈'+i)
  assert.throws(()=>editEntry(issues,'recentIssues','추가'),/6개/)
  assert.equal(editEntry(issues,'recentIssues','수정',issues[0]).length,6)
  assert.ok(suggestText([{...event,body:'활동 '.repeat(300)}],null).recentIssues[0].length<=450)
})
