import test from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as settle } from 'node:timers/promises'
import { createRenderer, nextTick } from 'vue'
import { vueModule } from './vue-module.js'
import { fromApi } from '../src/domain/company/filings.js'

const { default: Changes } = await import(vueModule(new URL('../src/components/company/Changes.vue',import.meta.url)))
const node = (type, text='') => ({type, text, props:{}, style:{display:''}, children:[]})
const renderer = createRenderer({
  createElement: type => node(type), createComment: () => node('#comment'), createText: text => node('#text',text),
  patchProp(el,key,prev,value){ el.props[key]=value },
  insert(el,parent,anchor){
    el.parent=parent
    parent.children.splice(anchor ? parent.children.indexOf(anchor) : parent.children.length,0,el)
  },
  remove(el){ el.parent.children.splice(el.parent.children.indexOf(el),1) },
  parentNode: el => el.parent,
  nextSibling: el => el.parent?.children[el.parent.children.indexOf(el)+1],
  setElementText(el,text){ el.text=text },setText(el,text){ el.text=text },
})
const walk = el => [el,...el.children.flatMap(walk)]
const text = el => walk(el).map(e=>e.text).join('').trim()

const filing = (rceptNo,publishedOn,title) => ({
  rceptNo,publishedOn,title,sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+rceptNo,
})
const current = filing('20261113001567','2026-11-13','분기보고서 (2026.09)')
const previous = filing('20260814004191','2026-08-14','반기보고서 (2026.06)')
const older = filing('20260515002912','2026-05-15','분기보고서 (2026.03)')
const change = {kind:'CHANGED',topic:'전자금융',description:'채널 확대',section:'영업의 현황',
  previousQuote:'모바일 뱅킹 제공',currentQuote:'모바일 뱅킹 채널 확대',tags:['금융']}
const item = {...change,interpretation:'채널 설명이 달라졌습니다.',question:'접속이 몰릴 때 어떻게 대응하나요?'}
const shared = {currentRceptNo:current.rceptNo,previousRceptNo:previous.rceptNo,items:[item],model:'test',reused:true}
const reviewed = {...shared,status:'NO_MATERIAL_CHANGE',items:[]}
const deepItem = {...item,topic:'상담 절차',previousQuote:'전화 접수',currentQuote:'전화 및 모바일 접수',
  interpretation:'접수 경로에 모바일이 명시됐어요.',question:'접수 경로별로 문의를 어떻게 분류할까요?'}
const detected = {...shared,status:'DETECTED',items:[deepItem]}

async function mount(t,{signedIn=false,saved=false,savedResult=shared,savedDeep=null,savedBrief=null,hasEvidence=true,updates={},year=2026,extraReports=[]}={}) {
  t.mock.method(Date,'now',()=>Date.parse('2026-12-22T00:00:00Z'))
  const data={current,previous,status:hasEvidence?'CHANGED':'NO_MATCH',issues:[],highlights:hasEvidence?[change]:[],...updates}
  const request=t.mock.method(globalThis,'fetch',async url=>{
    if (url.includes('/disclosures/brief?')) return savedBrief?Response.json(savedBrief):new Response(null,{status:204})
    if (url.includes('/changes/deep?')) return savedDeep?Response.json(savedDeep):new Response(null,{status:204})
    if (url.includes('/changes/interpret?')) return saved?Response.json(savedResult):new Response(null,{status:204})
    return Response.json(data)
  })
  const accountMenu={open:t.mock.fn(),interpretChanges:t.mock.fn(),detectChanges:t.mock.fn(),analyzeDisclosure:t.mock.fn()}
  const prepare=t.mock.fn(), comparison=t.mock.fn(), interpreted=t.mock.fn(), refresh=t.mock.fn()
  const root=node('#root')
  const disclosures=[data.current,data.previous,data.earlier?.previous,data.wider?.previous,...extraReports].filter(Boolean)
  const app=renderer.createApp(Changes,{companyId:96680,year,calendar:{year,disclosures},
    rows:fromApi({disclosures}),accountId:signedIn?7:null,accountMenu,
    onPrepare:prepare,onComparison:comparison,onInterpreted:interpreted,onRefresh:refresh})
  app.mount(root)
  t.after(()=>app.unmount())
  await settle()
  await nextTick()
  const header=walk(root).find(el=>el.props.class?.split(' ').includes('change-head'))
  assert.ok(header)
  assert.equal(text(walk(header).find(el=>el.type==='h2')),year===2026?'최근 정기보고서의 변화':year+'년 정기보고서 변화')
  const baseline=updates.wider?.previous??data.previous
  assert.deepEqual(walk(header).filter(el=>el.type==='a').map(el=>el.props.href),[baseline,data.current].filter(Boolean).map(r=>r.sourceUrl))
  assert.doesNotMatch(text(root),/두 보고서에서 찾은 주요 변화로|공시 발췌문만 사용|개인 PDF 미전송|GMS 크레딧/)
  return {root,header,request,accountMenu,prepare,comparison,interpreted,refresh,
    button:()=>walk(header).find(el=>el.type==='button'),
    detect:()=>walk(header).findLast(el=>el.type==='button')}
}

function assertPreparation({root,prepare,comparison}) {
  const nodes=walk(root)
  assert.equal(nodes.filter(el=>el.type==='span' && text(el)==='기업 공시와 내 경험을 연결해 보세요.').length,1)
  const lastReport=nodes.findLast(el=>el.type==='details')
  const buttons=nodes.filter(el=>el.type==='button' && text(el)==='내 직무와 연결하기')
  assert.equal(buttons.length,1)
  const [cta]=buttons
  assert.ok(lastReport && cta && nodes.indexOf(lastReport)<nodes.indexOf(cta))
  cta.props.onClick()
  assert.equal(prepare.mock.calls.at(-1).arguments[0].id,current.rceptNo)
  assert.doesNotMatch(JSON.stringify(comparison.mock.calls.at(-1).arguments[0]),/과거 항목/)
  assert.doesNotMatch(text(root),/건은 직전 보고서까지의 변화예요/)
}

const issues=[{topic:'사업장',description:'2개 → 3개',previousQuote:'사업장 2개',currentQuote:'사업장 3개'}]
const earlier={previous:older,current:previous,highlights:[{...change,topic:'과거 항목'}]}
const interests=[{topic:'전자금융',section:'영업의 현황',quote:'모바일 뱅킹 이용 현황'}]

test('a named technology cannot inject a special question into the common action',async t=>{
  const example={...change, tags:['GPUaaS'],currentQuote:'단일 플랫폼에서 통합 제공'}
  const view=await mount(t,{updates:{highlights:[example]}})
  assertPreparation(view)
  assert.doesNotMatch(text(view.root),/백엔드 면접 질문|가속기 할당|어떤 변화에 주목/)
})

test('a single report has the same preparation action and explains the missing baseline',async t=>{
  const {root,prepare,header,request}=await mount(t,{hasEvidence:false,updates:{status:'INSUFFICIENT',previous:null,interests}})
  assert.equal(walk(header).filter(el=>el.type==='button').length,0)
  assert.equal(request.mock.callCount(),1)
  assert.match(text(root),/비교할 이전 정기보고서를 찾지 못했어요/)
  assert.match(text(root),/기업 공시와 내 경험을 연결해 보세요/)
  assert.doesNotMatch(text(root),/뚜렷한 변화|최근 이슈에 담아/)
  walk(root).find(el=>el.type==='button' && text(el)==='내 직무와 연결하기').props.onClick()
  assert.equal(prepare.mock.calls[0].arguments[0].id,current.rceptNo)
})

test('two receipt IDs without sufficient source material do not offer the unavailable AI analysis',async t=>{
  const {root,detect,request}=await mount(t,{hasEvidence:false,updates:{status:'INSUFFICIENT',interests}})
  assert.equal(detect(),undefined)
  assert.equal(request.mock.callCount(),1)
  assert.match(text(root),/원문을 모두 확보하지 못했어요/)
})

test('a completed comparison with no change distinguishes an empty result from missing data',async t=>{
  const {root}=await mount(t,{hasEvidence:false,updates:{interests}})
  assert.match(text(root),/뚜렷한 변화를 찾지 못해/)
  assert.match(text(root),/기업 공시와 내 경험을 연결해 보세요/)
  assert.doesNotMatch(text(root),/비교할 이전 정기보고서|최근 이슈에 담아/)
})

test('this year keeps the latest-report heading and topic wording',async t=>{
  const {root}=await mount(t,{updates:{interests}})
  assert.match(text(root),/최신 보고서의 주요 주제/)
})

test('historical topics stay tied to the selected year’s last report when the comparison shifts',async t=>{
  const q3=filing('20251113001567','2025-11-13','분기보고서 (2025.09)')
  const half=filing('20250814004191','2025-08-14','반기보고서 (2025.06)')
  const q1=filing('20250515002912','2025-05-15','분기보고서 (2025.03)')
  const {root,header,prepare}=await mount(t,{year:2025,updates:{current:q3,previous:half,interests,
    earlier:{...earlier,current:half,previous:q1}}})
  walk(root).find(el=>el.type==='button' && text(el).startsWith('이전 업데이트')).props.onClick()
  await nextTick()
  assert.deepEqual(walk(header).filter(el=>el.type==='a').map(el=>el.props.href),[q1.sourceUrl,half.sourceUrl])
  const topics=walk(root).find(el=>el.props.class==='interests')
  assert.match(text(topics),/2025년 9월 분기보고서의 주요 주제/)
  assert.match(text(topics),/접수 2025-11-13/)
  assert.equal(walk(topics).find(el=>el.type==='a').props.href,q3.sourceUrl)
  walk(root).find(el=>el.type==='button' && text(el)==='내 직무와 연결하기').props.onClick()
  assert.equal(prepare.mock.calls[0].arguments[0].id,q3.rceptNo)
})

test('historical corrections use their report month across years, even for a single filing',async t=>{
  const current=filing('20250313001567','2025-03-13','[기재정정] 사업보고서 (2024.12)')
  const {root}=await mount(t,{year:2025,hasEvidence:false,updates:{current,previous:null,status:'INSUFFICIENT',interests}})
  assert.match(text(root),/2024년 12월 사업보고서\(기재정정\)의 주요 주제/)
  assert.doesNotMatch(text(root),/최신 보고서|2025년 3월/)
})

test('switching periods and kinds keeps one latest-filing action below all visible changes',async t=>{
  const highlights=[change,{...change,kind:'REMOVED',topic:'이전 문구'},{...change,kind:'ADDED',topic:'새 문구'}]
  const view=await mount(t,{signedIn:true,updates:{issues,earlier,highlights}})
  assertPreparation(view)
  assert.doesNotMatch(text(view.root), /이번 업데이트/)
  for(const label of ['이전 업데이트','내용 변경','수치 변화','언급 빠짐','새로 추가','전체']){
    const tab=walk(view.root).find(el=>el.type==='button' && text(el).startsWith(label))
    tab.props.onClick()
    await nextTick()
    const pair=label==='이전 업데이트'?[older,previous]:[previous,current]
    assert.deepEqual(walk(view.header).filter(el=>el.type==='a').map(el=>el.props.href),pair.map(r=>r.sourceUrl))
    assertPreparation(view)
  }
})

test('the same top-level change types remain visible when previous updates are present',async t=>{
  const {root,button,request,accountMenu}=await mount(t,{updates:{earlier,highlights:[change,{...change,topic:'대출'}]}})
  const buttons=()=>walk(root).filter(el=>el.type==='button')
  const select=async prefix=>{
    buttons().find(el=>text(el).startsWith(prefix)).props.onClick()
    await nextTick()
  }
  const action=button()
  assert.deepEqual(buttons().filter(el=>el.props['aria-pressed']!==undefined).map(text),['전체 3','내용 변경 2','이전 업데이트 1'])
  await select('내용 변경')
  assert.deepEqual(walk(root).filter(el=>el.type==='em').map(text),['내용 변경','내용 변경'])
  assert.doesNotMatch(text(root),/과거 항목/)
  await select('이전 업데이트')
  assert.equal(button(),action)
  assert.equal(button().props['aria-disabled'],true)
  assert.match(button().props.title,/전체/)
  assert.equal(button().props['aria-haspopup'],undefined)
  button().props.onClick()
  assert.equal(accountMenu.open.mock.callCount(),0)
  assert.equal(accountMenu.interpretChanges.mock.callCount(),0)
  assert.equal(walk(root).filter(el=>el.type==='details').length,1)
  await select('내용 변경')
  assert.equal(button(),action)
  assert.equal(button().props['aria-disabled'],undefined)
  assert.equal(request.mock.callCount(),3)
})

test('an earlier pair never shows or generates the saved current interpretation and retains its collapsed state',async t=>{
  const {root,button,request,accountMenu}=await mount(t,{signedIn:true,saved:true,updates:{earlier}})
  const select=async prefix=>{
    walk(root).find(el=>el.type==='button' && text(el).startsWith(prefix)).props.onClick()
    await nextTick()
  }
  button().props.onClick()
  await nextTick()
  await select('이전 업데이트')
  assert.equal(button().props['aria-expanded'],undefined)
  assert.ok(!text(root).includes(item.interpretation))
  button().props.onClick()
  await select('내용 변경')
  assert.equal(button().props['aria-expanded'],false)
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/펼치기/)
  assert.equal(request.mock.callCount(),3)
  assert.equal(accountMenu.interpretChanges.mock.callCount(),0)
})

test('numbers alone keep the preparation action',async t=>{
  assertPreparation(await mount(t,{updates:{issues,highlights:[]}}))
})

test('the extended period stays anchored to the latest filing when selected',async t=>{
  const wider={previous:older,current,highlights:[change],issues:[]}
  const view=await mount(t,{hasEvidence:false,updates:{wider}})
  const tab=walk(view.root).find(el=>el.type==='button' && text(el).startsWith('기간 확대'))
  tab.props.onClick()
  await nextTick()
  assertPreparation(view)
  const pair=view.comparison.mock.calls.at(-1).arguments[0]
  assert.deepEqual([pair.previous.rceptNo,pair.current.rceptNo],[older.rceptNo,current.rceptNo])
})

test('an earlier-only update retains its comparison dates but prepares the latest filing',async t=>{
  const view=await mount(t,{hasEvidence:false,updates:{earlier}})
  const details=walk(view.root).find(el=>el.type==='details')
  assert.deepEqual(walk(details).filter(el=>el.type==='a').map(el=>el.props.href),[older.sourceUrl,previous.sourceUrl])
  assertPreparation(view)
})

test('signed-in visitors see the AI action in the change heading without an introductory box',async t=>{
  const {button,accountMenu}=await mount(t,{signedIn:true})
  assert.equal(text(button()),'AI로 변화 해석')
  assert.equal(accountMenu.interpretChanges.mock.callCount(),0)
})

test('the guest header action opens login without generating an interpretation',async t=>{
  const {button,accountMenu}=await mount(t)
  assert.equal(text(button()),'AI로 변화 해석')
  assert.equal(button().props['aria-label'],'로그인 후 AI로 변화 해석')
  assert.equal(button().props['aria-haspopup'],'dialog')
  button().props.onClick()
  assert.equal(accountMenu.open.mock.callCount(),1)
  assert.equal(accountMenu.interpretChanges.mock.callCount(),0)
})

test('a public interpretation collapses and reopens in place without a second request',async t=>{
  const {root,button,request,accountMenu}=await mount(t,{saved:true})
  const panel=walk(root).find(el=>el.type==='section' && el.props.id===button().props['aria-controls'])
  assert.ok(panel?.props.id)
  assert.ok(text(panel).includes(item.interpretation))
  assert.ok(text(panel).includes(item.question))
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/접기/)
  assert.equal(button().props['aria-expanded'],true)
  button().props.onClick()
  await nextTick()
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/펼치기/)
  assert.equal(panel.style.display,'none')
  assert.equal(button().props['aria-expanded'],false)
  button().props.onClick()
  await nextTick()
  assert.notEqual(panel.style.display,'none')
  assert.equal(button().props['aria-expanded'],true)
  assert.equal(request.mock.calls.filter(c=>c.arguments[0].includes('/changes/interpret?')).length,1)
  assert.equal(accountMenu.interpretChanges.mock.callCount(),0)
})

test('a review with no material change keeps the original evidence and toggles without another paid call',async t=>{
  const {root,button,request,accountMenu}=await mount(t,{signedIn:true})
  accountMenu.interpretChanges.mock.mockImplementationOnce(async()=>({...reviewed,reused:false}))
  await button().props.onClick()
  await nextTick()
  const panel=walk(root).find(el=>el.type==='section' && el.props.id===button().props['aria-controls'])
  assert.match(text(panel),/검토한 발췌문만으로는 의미 있는 사업 변화를 확인하기 어려워요/)
  assert.match(text(panel),/근거 보기.*원문/)
  assert.doesNotMatch(text(panel),/면접 질문|근거를 충분히|다시 요청/)
  assert.ok(text(root).includes(change.previousQuote) && text(root).includes(change.currentQuote))
  assert.equal(button().props['aria-expanded'],true)
  button().props.onClick()
  await nextTick()
  assert.equal(panel.style.display,'none')
  button().props.onClick()
  await nextTick()
  assert.notEqual(panel.style.display,'none')
  assert.equal(accountMenu.interpretChanges.mock.callCount(),1)
  assert.equal(request.mock.callCount(),3)
})

test('a guest can read a saved review with no material change without login or generation',async t=>{
  const {button,root,accountMenu}=await mount(t,{saved:true,savedResult:reviewed})
  assert.match(text(root),/검토한 발췌문만으로는/)
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/접기/)
  button().props.onClick()
  await nextTick()
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/펼치기/)
  assert.equal(accountMenu.open.mock.callCount(),0)
  assert.equal(accountMenu.interpretChanges.mock.callCount(),0)
})

test('missing evidence still displays an error instead of a completed review',async t=>{
  const {button,root,accountMenu}=await mount(t,{signedIn:true})
  accountMenu.interpretChanges.mock.mockImplementationOnce(async()=>{throw Object.assign(new Error(),{status:422})})
  await button().props.onClick()
  await nextTick()
  assert.match(text(root),/해석할 근거를 충분히 찾지 못했어요/)
  assert.doesNotMatch(text(root),/검토한 발췌문만으로는/)
  assert.equal(text(button()),'AI로 변화 해석')
})

test('a verified pair without basic changes offers detection but never interpretation or automatic generation',async t=>{
  const {button,request,root}=await mount(t,{hasEvidence:false})
  assert.equal(text(button()),'AI로 변화 감지')
  assert.doesNotMatch(text(root),/AI로 변화 해석/)
  assert.equal(request.mock.callCount(),2)
  const [url,options]=request.mock.calls[1].arguments
  assert.match(url,/\/changes\/deep\?/)
  assert.equal(options.method,'GET')
  assert.equal(options.credentials,'omit')
  assert.equal(options.headers.Authorization,undefined)
  assert.doesNotMatch(text(root),/비교한 보고서/)
})

test('no matches still expose the verified comparison dates while checking the cache only for the direct pair',async t=>{
  const annual=filing('20260316000001','2026-03-16','사업보고서 (2025.12)')
  const same=filing('20250814000005','2025-08-14','반기보고서 (2025.06)')
  const {root,request,button}=await mount(t,{hasEvidence:false,extraReports:[annual],
    updates:{current:previous,previous:older,checkedAgainst:[older,annual,same]}})
  const coverage=walk(root).find(el=>el.props.class==='coverage')
  assert.equal(coverage.props.open,true)
  assert.match(text(coverage),/비교한 보고서 3건/)
  const list=walk(coverage).filter(el=>el.type==='li')
  assert.deepEqual(list.map(el=>el.children[0].text),['기준','직전','두 기간 전','같은 유형'])
  const links=walk(coverage).filter(el=>el.type==='a')
  assert.deepEqual(links.map(el=>el.props.href),[previous,older,annual,same].map(r=>r.sourceUrl))
  assert.ok(links.every(el=>el.props.target==='_blank' && text(el).includes('접수 ')))
  assert.equal(request.mock.callCount(),2)
  assert.equal(text(button()),'AI로 변화 감지')
  assert.equal(request.mock.calls[1].arguments[0],
    '/api/v1/companies/96680/disclosures/changes/deep?year=2026&previousRceptNo='+older.rceptNo+'&currentRceptNo='+previous.rceptNo)
})

test('comparison scope starts collapsed for changes and rejects duplicate or mismatched sources',async t=>{
  const {root,button,comparison}=await mount(t,{extraReports:[older],
    updates:{checkedAgainst:[previous,previous,current,{...older,sourceUrl:current.sourceUrl},older]}})
  const coverage=walk(root).find(el=>el.props.class==='coverage')
  assert.equal(coverage.props.open,false)
  assert.match(text(coverage),/비교한 보고서 2건/)
  assert.deepEqual(walk(coverage).filter(el=>el.type==='a').map(el=>el.props.href),
    [current.sourceUrl, previous.sourceUrl, older.sourceUrl])
  assert.equal(text(button()),'AI로 변화 해석')
  assert.equal(comparison.mock.calls.at(-1).arguments[0].checkedAgainst,undefined)
})

test('pending generation disables the header action and failure keeps the report comparison visible',async t=>{
  const {root,button,accountMenu}=await mount(t,{signedIn:true})
  const pending=Promise.withResolvers()
  accountMenu.interpretChanges.mock.mockImplementationOnce(()=>pending.promise)
  button().props.onClick()
  await nextTick()
  assert.equal(button().props.disabled,true)
  pending.reject({status:429})
  await settle()
  assert.match(text(root),/요청이 많습니다|요청이 많아요/)
  assert.ok(text(root).includes(change.description))
  assert.equal(text(button()),'AI로 변화 해석')
  assert.equal(accountMenu.interpretChanges.mock.callCount(),1)
})

test('a guest is prompted to log in on a cache miss without generating', async t=>{
  const {detect,accountMenu}=await mount(t,{hasEvidence:false})
  assert.equal(detect().props['aria-label'],'로그인 후 AI로 변화 감지')
  assert.equal(detect().props['aria-haspopup'],'dialog')
  detect().props.onClick()
  assert.equal(accountMenu.open.mock.callCount(),1)
  assert.equal(accountMenu.detectChanges.mock.callCount(),0)
})

test('saved detection exposes only the primary DART links and does not change application suggestions',async t=>{
  const {root,detect,accountMenu,interpreted,comparison}=await mount(t,{hasEvidence:false,savedDeep:detected})
  assert.equal(text(detect()),'AI 감지 결과')
  assert.match(detect().props.title,/접기/)
  const panel=walk(root).find(el=>el.type==='section' && el.props.id===detect().props['aria-controls'])
  assert.ok(panel?.props.id)
  for(const key of ['topic','section','previousQuote','currentQuote','interpretation','question'])
    assert.ok(text(panel).includes(deepItem[key]))
  assert.deepEqual(walk(panel).filter(el=>el.type==='a').map(el=>el.props.href),[previous.sourceUrl,current.sourceUrl])
  for(const expanded of [false,true]){
    detect().props.onClick()
    await nextTick()
    assert.equal(text(detect()),'AI 감지 결과')
    assert.equal(detect().props['aria-expanded'],expanded)
    assert.match(detect().props.title,expanded?/접기/:/펼치기/)
  }
  assert.equal(accountMenu.open.mock.callCount()+accountMenu.detectChanges.mock.callCount(),0)
  assert.equal(interpreted.mock.callCount(),0)
  assert.ok(!JSON.stringify(comparison.mock.calls.at(-1).arguments[0]).includes(deepItem.topic))
})

test('detection uses the direct pair while interpretation uses the extended period',async t=>{
  const wider={previous:older,current,highlights:[change],issues:[]}
  const {root,button,detect,request,accountMenu}=await mount(t,{signedIn:true,hasEvidence:false,updates:{wider}})
  assert.ok(request.mock.calls.some(({arguments:[url]})=>url.includes('/interpret?year=2026&previousRceptNo='+older.rceptNo)))
  assert.ok(request.mock.calls.some(({arguments:[url]})=>url.includes('/deep?year=2026&previousRceptNo='+previous.rceptNo)))
  assert.ok(detect().props.title.includes(previous.title))
  assert.ok(button().props.title.includes(older.title))
  const pending=Promise.withResolvers()
  accountMenu.detectChanges.mock.mockImplementationOnce(()=>pending.promise)
  const task=detect().props.onClick()
  await nextTick()
  assert.equal(detect().props.disabled,true)
  assert.match(text(root),/같은 절을 대조/)
  detect().props.onClick()
  assert.equal(accountMenu.detectChanges.mock.callCount(),1)
  assert.deepEqual(accountMenu.detectChanges.mock.calls[0].arguments[0],{
    companyId:96680,year:2026,previousRceptNo:previous.rceptNo,currentRceptNo:current.rceptNo,
  })
  pending.resolve({...detected,reused:false})
  await task
  await nextTick()
  assert.equal(text(detect()),'AI 감지 결과')
  assert.match(detect().props.title,/접기/)
  assert.equal(text(button()),'AI로 변화 해석')
  assert.ok(text(root).includes(deepItem.interpretation))
})

test('previous updates keep both actions in place while hiding the primary result',async t=>{
  const {root,button,detect,request,accountMenu}=await mount(t,{saved:true,savedDeep:detected,updates:{earlier}})
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/접기/)
  assert.equal(text(detect()),'AI 감지 결과')
  assert.match(detect().props.title,/펼치기/)
  const original=detect()
  detect().props.onClick()
  await nextTick()
  const select=async prefix=>{
    walk(root).find(el=>el.type==='button' && text(el).startsWith(prefix)).props.onClick()
    await nextTick()
  }
  await select('이전 업데이트')
  assert.ok(detect()===original)
  assert.equal(detect().props['aria-disabled'],true)
  assert.ok(!text(root).includes(deepItem.interpretation))
  detect().props.onClick()
  await select('전체')
  assert.equal(text(detect()),'AI 감지 결과')
  assert.match(detect().props.title,/접기/)
  assert.equal(text(button()),'AI 해석 결과')
  assert.match(button().props.title,/접기/)
  assert.equal(request.mock.callCount(),3)
  assert.equal(accountMenu.open.mock.callCount()+accountMenu.detectChanges.mock.callCount(),0)
})

test('empty deep review is reusable without generating an interview question', async t=>{
  const {root,detect,accountMenu,refresh}=await mount(t,{signedIn:true,hasEvidence:false})
  accountMenu.detectChanges.mock.mockImplementationOnce(async()=>({...reviewed,reused:false}))
  await detect().props.onClick()
  await nextTick()
  assert.match(text(root),/검토한 발췌문만으로는/)
  assert.doesNotMatch(text(root),/면접 질문/)
  detect().props.onClick()
  await nextTick()
  assert.equal(text(detect()),'AI 감지 결과')
  assert.match(detect().props.title,/펼치기/)
  assert.equal(accountMenu.detectChanges.mock.callCount(),1)
  assert.equal(refresh.mock.callCount(),0)
})

test('a stale deep pair cannot trigger a second paid call', async t=>{
  const {root,detect,accountMenu,refresh}=await mount(t,{signedIn:true,hasEvidence:false})
  accountMenu.detectChanges.mock.mockImplementationOnce(async()=>{ throw {status:409} })
  await detect().props.onClick()
  await nextTick()
  assert.match(text(root),/비교 대상이 바뀌었어요/)
  assert.equal(text(detect()),'보고서 다시 확인')
  detect().props.onClick()
  assert.equal(refresh.mock.callCount(),1)
  assert.equal(accountMenu.detectChanges.mock.callCount(),1)
})

const event = filing('20260312001990','2026-03-12','단일판매ㆍ공급계약체결')
const eventItem = {...event,section:'계약 내용',quote:'부품 공급계약을 체결했습니다.',summary:'계약 대상은 부품 공급입니다.',
  question:'공급 일정을 조율하며 어떤 지표를 우선 확인하겠습니까?'}
const savedBrief = {status:'SUMMARIZED',sourceType:'OTHER',year:2026,focus:'BUSINESS',model:'test',reused:true,
  sources:[event],items:[eventItem]}

function briefSection(root) {
  const section=walk(root).find(el=>el.props.class==='brief')
  const toggle=walk(section).find(el=>el.props.class==='toggle')
  const button=label=>walk(section).find(el=>el.type==='button' && text(el)===label)
  async function click(control){
    const target=typeof control==='string'?button(control):control
    target.props.onClick()
    await settle()
    await nextTick()
  }
  return {section,toggle,button,click}
}

test('an empty annual calendar disables manual analysis without issuing any request',async t=>{
  const {root,request}=await mount(t,{updates:{current:null,previous:null}})
  const {toggle}=briefSection(root)
  assert.equal(toggle.props.disabled,true)
  assert.equal(request.mock.callCount(),0)
})

test('without periodic reports, an explicit topic can reveal a saved event analysis to a guest',async t=>{
  const {root,request,accountMenu}=await mount(t,{updates:{current:null,previous:null},extraReports:[event],savedBrief})
  const {section,toggle,click,button}=briefSection(root)
  assert.equal(toggle.props['aria-expanded'],false)
  await click(toggle)
  assert.match(text(section),/자산양도 등 주요 공시 최대 3건/)
  assert.doesNotMatch(text(section),/최신 정기보고서 1건/)
  assert.equal(button('분석 실행').props.disabled,true)
  assert.equal(request.mock.callCount(),0)
  await click('사업 내용')
  assert.equal(request.mock.callCount(),1)
  assert.match(text(section),/분석한 공시 1건/)
  assert.ok(text(section).indexOf(eventItem.summary)<text(section).indexOf(eventItem.question))
  assert.ok(text(section).includes(eventItem.quote))
  assert.ok(text(section).includes('더 확인할 점'))
  assert.equal(button('분석 실행'),undefined)
  await click(toggle)
  await click(toggle)
  assert.equal(request.mock.callCount(),1)
  assert.equal(accountMenu.open.mock.callCount()+accountMenu.analyzeDisclosure.mock.callCount(),0)
})

test('the single-report brief prompts a guest to log in only after a cache miss and explicit action',async t=>{
  const {root,request,accountMenu}=await mount(t,{hasEvidence:false,updates:{status:'INSUFFICIENT',previous:null}})
  const {toggle,click,button}=briefSection(root)
  await click(toggle)
  await click('면접 준비')
  assert.equal(accountMenu.open.mock.callCount(),0)
  assert.equal(button('로그인 후 분석').props['aria-haspopup'],'dialog')
  await click('로그인 후 분석')
  assert.equal(accountMenu.open.mock.callCount(),1)
  assert.equal(accountMenu.analyzeDisclosure.mock.callCount(),0)
  assert.equal(request.mock.callCount(),2)
})

test('interview analysis stays independent of previous-update filtering and permits one paid action at a time',async t=>{
  const {root,accountMenu,request,interpreted}=await mount(t,{signedIn:true,updates:{earlier},extraReports:[event]})
  const {section,toggle,click,button}=briefSection(root)
  await click(toggle)
  await click('면접 준비')
  const pending=Promise.withResolvers()
  accountMenu.analyzeDisclosure.mock.mockImplementationOnce(()=>pending.promise)
  const action=button('분석 실행')
  action.props.onClick()
  action.props.onClick()
  await nextTick()
  assert.equal(button('사업 내용').props.disabled,true)
  assert.equal(accountMenu.analyzeDisclosure.mock.callCount(),1)
  assert.deepEqual(accountMenu.analyzeDisclosure.mock.calls[0].arguments[0],{companyId:96680,year:2026,focus:'INTERVIEW'})
  pending.resolve({...savedBrief,sourceType:'MIXED',reused:false,focus:'INTERVIEW',sources:[current,event]})
  await settle()
  await nextTick()
  const reviewed=walk(section).find(el=>el.props.class==='sources')
  assert.match(text(reviewed),/분석한 공시 2건/)
  assert.deepEqual(walk(reviewed).filter(el=>el.type==='a').map(el=>el.props.href),[current.sourceUrl,event.sourceUrl])
  assert.ok(text(section).indexOf(eventItem.question)<text(section).indexOf(eventItem.summary))
  await click(walk(root).find(el=>el.type==='button' && text(el).startsWith('이전 업데이트')))
  assert.ok(text(section).includes(eventItem.summary))
  assert.equal(request.mock.calls.filter(call=>call.arguments[0].includes('/brief?')).length,1)
  assert.equal(interpreted.mock.callCount(),0)
})

for(const [status,expected] of [['NO_SOURCE',/분석할 수 있는 공시 원문이 없어요/],['NO_INSIGHT',/뒷받침할 내용을 찾지 못했어요/]]) {
  test('a saved '+status+' is a completed review and cannot trigger another generation',async t=>{
    const brief={...savedBrief,status,sourceType:'PERIODIC',sources:status==='NO_SOURCE'?[]:[current],items:[]}
    const {root,accountMenu}=await mount(t,{signedIn:true,savedBrief:brief,hasEvidence:false,savedDeep:reviewed})
    const {section,toggle,button,click}=briefSection(root)
    await click(toggle)
    await click('사업 내용')
    assert.match(text(section),expected)
    assert.equal(button('분석 실행'),undefined)
    assert.equal(accountMenu.analyzeDisclosure.mock.callCount(),0)
  })
}
