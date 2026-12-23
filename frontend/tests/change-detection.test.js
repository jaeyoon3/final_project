import test from 'node:test'
import assert from 'node:assert/strict'
import { effectScope, nextTick, reactive } from 'vue'
import { useInterpretation } from '../src/composables/useInterpretation.js'
import { verifyDetection } from '../src/domain/company/changeDetection.js'

const previousRceptNo='20260814002448', currentRceptNo='20261116001319'
const primary={previous:{rceptNo:previousRceptNo},current:{rceptNo:currentRceptNo}}
const item={
  section:'영업의 개황',topic:'물류',kind:'CHANGED',
  previousQuote:'공동 물류망을 검토 중입니다.',currentQuote:'공동 물류망을 운영하고 있습니다.',
  interpretation:'물류망을 검토하던 단계에서 운영 단계로 넘어갔어요.',question:'운영 효율은 어떻게 측정할 수 있을까요?',
}
const result={status:'DETECTED',model:'test',reused:true,previousRceptNo,currentRceptNo,items:[item]}

test('deep detection accepts only original text and display fields, never model-supplied links',()=>{
  const checked=verifyDetection({...result,items:[{...item,sourceUrl:'https://example.invalid'}]},primary)
  assert.deepEqual(checked,{status:'DETECTED',model:'test',reused:true,items:[item]})
  assert.deepEqual(verifyDetection({...result,status:'NO_MATERIAL_CHANGE',items:[]},primary),
    {status:'NO_MATERIAL_CHANGE',model:'test',reused:true,items:[]})
})

test('wrong pair, malformed, unchanged or repeated excerpts cannot appear as newly detected changes',()=>{
  for(const invalid of [
    {previousRceptNo:'20260511002220'},{currentRceptNo:previousRceptNo},{model:' '},{reused:1},
    {status:'INTERPRETED'},{status:'NO_MATERIAL_CHANGE'},{items:[]},{items:null},
    {items:[null]},{items:[item,{...item,topic:'다른 주제'}]},
    {items:Array.from({length:4},(_,i)=>({...item,currentQuote:item.currentQuote+i}))},
    ...[{kind:'ADDED'},{currentQuote:'공동  물류망을 검토 중입니다.'},
      ...Object.keys(item).map(key=>({[key]:' '}))].map(change=>({items:[{...item,...change}]})),
  ]) assert.equal(verifyDetection({...result,...invalid},primary),null)
})

function detection(t,handler){
  t.mock.method(globalThis,'fetch',async()=>new Response(null,{status:204}))
  const accountMenu={detectChanges:t.mock.fn(handler)}
  const props=reactive({companyId:7,accountId:1,year:2026,primary,accountMenu})
  const scope=effectScope()
  const state=scope.run(()=>useInterpretation(props,t.mock.fn(),'deep'))
  t.after(()=>scope.stop())
  return {props,state,accountMenu}
}

test('generation failures keep the primary comparison available and do not retry automatically',async t=>{
  const {state,accountMenu}=detection(t)
  for(const [status,message] of [
    [422,/대조할 원문/],[429,/요청이 많/],[502,/근거를 확인/],[503,/이용할 수 없/],[504,/시간이 오래/],
  ]){
    accountMenu.detectChanges.mock.mockImplementationOnce(async()=>{throw {status}})
    await state.interpret()
    assert.match(state.error.value,message)
    assert.equal(state.result.value,null)
    assert.equal(state.busy.value,false)
  }
  assert.equal(accountMenu.detectChanges.mock.callCount(),5)
  assert.equal(fetch.mock.callCount(),1)
})

test('leaving the year or account cancels the active detection and drops late responses',async t=>{
  const {props,state,accountMenu}=detection(t)
  for(const key of ['year','companyId','accountId']){
    const pending=Promise.withResolvers()
    accountMenu.detectChanges.mock.mockImplementationOnce(()=>pending.promise)
    const request=state.interpret()
    const signal=accountMenu.detectChanges.mock.calls.at(-1).arguments[1]
    assert.equal(state.busy.value,true)
    props[key]++
    await nextTick()
    assert.equal(signal.aborted,true)
    pending.resolve(result)
    await request
    assert.equal(state.busy.value,false)
    assert.equal(state.result.value,null)
    assert.equal(state.error.value,'')
  }
})
