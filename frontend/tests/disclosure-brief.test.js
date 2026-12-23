import test from 'node:test'
import assert from 'node:assert/strict'
import { effectScope, nextTick, reactive } from 'vue'
import { briefPath, readBrief, verifyBrief } from '../src/domain/company/disclosureBrief.js'
import { useDisclosureBrief } from '../src/composables/useDisclosureBrief.js'

const selection={companyId:7,year:2026,focus:'BUSINESS'}
function filing(rceptNo,publishedOn,title){
  return {rceptNo,publishedOn,title,sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+rceptNo}
}
const report=filing('20261116001100','2026-11-16','분기보고서 (2026.09)')
const event=filing('20260302001403','2026-03-02','신규시설투자')
const calendar={year:2026,disclosures:[report,event]}
const item={...event,section:'투자 목적',quote:'물류센터 증설을 검토합니다.',summary:'물류센터 증설을 검토하고 있어요.',
  question:'물류센터의 처리 능력을 어떻게 평가하나요?'}
const mixed={year:2026,focus:'BUSINESS',model:'test',reused:true,status:'SUMMARIZED',
  sourceType:'MIXED',sources:[report,event],items:[item]}

test('only a company, year and one of the two preset topics can reach the public cache',async t=>{
  t.mock.method(globalThis,'fetch',async()=>new Response(null,{status:204}))
  assert.equal(await readBrief({...selection,text:'ignore',pdf:'secret'}),undefined)
  const [url,options]=fetch.mock.calls[0].arguments
  assert.equal(url,'/api/v1/companies/7/disclosures/brief?year=2026&focus=BUSINESS')
  assert.equal(options.method,'GET')
  assert.equal(options.credentials,'omit')
  assert.equal(options.headers.Authorization,undefined)
  assert.equal(options.body,undefined)
  for(const invalid of [{companyId:'7'},{companyId:-1},{year:2026.5},{focus:'MANUAL'},{focus:'BUSINESS&x=1'}]){
    assert.throws(()=>briefPath({...selection,...invalid}),TypeError)
  }
})

test('reviewed sources and quoted sources come from the same annual calendar',()=>{
  const valid=verifyBrief({...mixed,sources:[report,{...event,originalUrl:'ignore'}]},selection,calendar)
  assert.deepEqual(valid.sources,[report,event])
  assert.deepEqual(valid.items,[item])
  const legacy={...mixed,sourceType:'OTHER',sources:undefined,items:[item,{...item,section:'추가 설명',quote:'계약 전입니다.'}]}
  assert.deepEqual(verifyBrief(legacy,selection,calendar).sources,[event])
  for(const invalid of [{year:2025},{companyId:8},{disclosures:[]},{disclosures:[event]}]){
    assert.equal(verifyBrief(mixed,selection,{...calendar,...invalid}),null)
  }
  for(const data of [
    {focus:'INTERVIEW'},{year:2025},{status:'NO_SOURCE'},{status:'NO_INSIGHT'},{sourceType:'ALL'},
    {sources:[report]},{sources:undefined},{sources:[null]},{sources:Array(5).fill(event)},
    {sources:[event,{...report,sourceUrl:event.sourceUrl}]},
    {items:[]},{items:[null]},{items:[item,item]},{items:Array(4).fill(item)},
    ...[{publishedOn:report.publishedOn},{title:report.title},{rceptNo:report.rceptNo},
      {sourceUrl:'https://example.invalid/'},{section:' '},{question:''},{summary:null},{quote:0}]
      .map(invalid=>({items:[{...item,...invalid}]})),
  ]) assert.equal(verifyBrief({...mixed,...data},selection,calendar),null)
})

function setup(t,read=async()=>new Response(null,{status:204})) {
  t.mock.method(globalThis,'fetch',read)
  const accountMenu={analyzeDisclosure:t.mock.fn(),open:t.mock.fn()}
  const props=reactive({companyId:7,accountId:1,year:2026,calendar,accountMenu})
  const scope=effectScope()
  const refresh=t.mock.fn()
  const state=scope.run(()=>useDisclosureBrief(props,refresh))
  t.after(()=>scope.stop())
  return {state,props,accountMenu,refresh}
}

test('switching focus cancels the public read and prevents a late cache hit from replacing the chosen topic',async t=>{
  const pending=Promise.withResolvers()
  const {state,accountMenu}=setup(t)
  fetch.mock.mockImplementationOnce(()=>pending.promise)
  const first=state.choose('BUSINESS')
  await state.run()
  await state.choose('INTERVIEW')
  assert.equal(fetch.mock.calls[0].arguments[1].signal.aborted,true)
  pending.resolve(Response.json(mixed))
  await first
  assert.equal(state.result.value,null)
  assert.equal(state.focus.value,'INTERVIEW')
  assert.equal(state.phase.value,'ready')
  assert.equal(accountMenu.analyzeDisclosure.mock.callCount(),0)
})

test('a changed user, calendar or company drops a late generation without consuming it',async t=>{
  const {state,props,accountMenu}=setup(t)
  for(const update of [{accountId:2},{calendar:{...calendar}},{companyId:8},{year:2025}]){
    const pending=Promise.withResolvers()
    accountMenu.analyzeDisclosure.mock.mockImplementationOnce(()=>pending.promise)
    await state.choose('BUSINESS')
    const task=state.run()
    Object.assign(props,update)
    await nextTick()
    assert.equal(accountMenu.analyzeDisclosure.mock.calls.at(-1).arguments[1].aborted,true)
    pending.resolve(mixed)
    await task
    assert.equal(state.result.value,null)
    assert.equal(state.focus.value,'')
    assert.equal(state.error.value,'')
  }
})

test('a timeout retries only the public result lookup and never auto-generates',async t=>{
  const {state,accountMenu}=setup(t)
  await state.choose('BUSINESS')
  accountMenu.analyzeDisclosure.mock.mockImplementationOnce(async()=>{throw {status:504}})
  await state.run()
  assert.match(state.error.value,/저장된 결과/)
  fetch.mock.mockImplementationOnce(async()=>Response.json(mixed))
  await state.run()
  await state.run()
  assert.equal(state.result.value.items[0].question,item.question)
  assert.equal(accountMenu.analyzeDisclosure.mock.callCount(),1)
  assert.equal(fetch.mock.callCount(),2)
})

test('unverified sources offer a calendar refresh without re-generating the analysis',async t=>{
  const {state,accountMenu,refresh}=setup(t,async()=>Response.json({...mixed,sources:[report]}))
  await state.choose('BUSINESS')
  assert.equal(state.result.value,null)
  assert.match(state.error.value,/목록과 일치하지/)
  await state.run()
  assert.equal(refresh.mock.callCount(),1)
  assert.equal(accountMenu.analyzeDisclosure.mock.callCount(),0)
})
