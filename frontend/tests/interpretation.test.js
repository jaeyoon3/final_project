import assert from 'node:assert/strict'
import {test} from 'node:test'
import {setImmediate as settle} from 'node:timers/promises'
import {effectScope, reactive} from 'vue'
import {interpretationPair,verifyInterpretation} from '../src/domain/company/interpretation.js'
import {useInterpretation} from '../src/composables/useInterpretation.js'

const view={previous:{rceptNo:'20260814002448'},current:{rceptNo:'20261116001319'}}
const row={topic:'GPUaaS',kind:'CHANGED',section:'연구개발',previousQuote:'학습 환경',currentQuote:'통합 플랫폼'}
const pair={...view,evidence:[row]}
const item={...row,interpretation:'설명 범위가 바뀌었어요.',question:'중복 요청을 어떻게 처리할까요?'}
const shared={previousRceptNo:view.previous.rceptNo,currentRceptNo:view.current.rceptNo,model:'test',reused:true,items:[item]}
const miss=()=>new Response(null,{status:204})

test('period selection keeps primary, wider and older update evidence apart',()=>{
  const number={topic:'생산법인',previousQuote:'10개',currentQuote:'11개'}
  const wider={current:view.current,previous:{rceptNo:'20260515001191'},highlights:[row],issues:[]}
  assert.deepEqual(interpretationPair(view,[row],[],null,'ALL'),pair)
  assert.equal(interpretationPair(view,[],[],null,'ALL'),null)
  assert.equal(interpretationPair(view,[row],[],null,'EARLIER'),null)
  for(const active of ['ALL','WIDER']){
    assert.deepEqual(interpretationPair(view,[],[number],wider,active),{...pair,previous:wider.previous})
  }
  const metrics=interpretationPair(view,[],[number],wider,'NUMBER')
  assert.deepEqual(metrics,{...view,evidence:[number]})
  assert.ok(verifyInterpretation({...shared,items:[{...item,...number,kind:'NUMBER',section:'사업의 개요'}]},metrics))
})

test('both public and generated explanations require exact receipt, topic, kind, section and original quote pairs',()=>{
  const legacy=verifyInterpretation(shared,pair)
  assert.equal(legacy.items[0].question,item.question)
  assert.deepEqual(verifyInterpretation({...shared,status:'INTERPRETED'},pair),legacy)
  for(const bad of [
    null, {...shared,previousRceptNo:'20260515001191'}, {...shared,currentRceptNo:shared.previousRceptNo},
    {...shared,items:[]}, {...shared,items:[item,item]},
    ...Object.keys(item).map(k=>({...shared,items:[{...item,[k]:' '}]})),
  ]) assert.equal(verifyInterpretation(bad,pair),null)
})

test('only an explicit no-material-change status accepts empty items for the selected evidence pair',()=>{
  const reviewed={...shared,status:'NO_MATERIAL_CHANGE',items:[]}
  assert.deepEqual(verifyInterpretation(reviewed,pair),{
    status:'NO_MATERIAL_CHANGE',model:'test',reused:true,items:[],
  })
  assert.equal(verifyInterpretation(reviewed,{...pair,evidence:[]}),null)
  for(const bad of [
    {...reviewed,previousRceptNo:'20260515001191'}, {...reviewed,currentRceptNo:shared.previousRceptNo},
    {...reviewed,reused:'true'}, {...reviewed,model:''}, {...reviewed,items:null},
    {...reviewed,items:[item]}, {...reviewed,status:'INTERPRETED'}, {...reviewed,status:'INSUFFICIENT'},
    {...shared,status:'UNKNOWN'}, {...shared,status:null},
  ]) assert.equal(verifyInterpretation(bad,pair),null)
})

function mount(t,read,generate,accountId=null){
  const scope=effectScope()
  t.after(()=>scope.stop())
  const props=reactive({companyId:7,year:2026,accountId,pair,
    accountMenu:{open:t.mock.fn(),interpretChanges:t.mock.fn(generate)}})
  const refresh=t.mock.fn()
  const get=t.mock.method(globalThis,'fetch',read)
  const state=scope.run(()=>useInterpretation(props,refresh))
  return {...state,props,get,refresh}
}

test('a public hit displays immediately and expands or collapses without login or generation',async t=>{
  const s=mount(t,async()=>Response.json(shared))
  await settle()
  const [url,config]=s.get.mock.calls[0].arguments
  assert.equal(url,'/api/v1/companies/7/disclosures/changes/interpret?year=2026&previousRceptNo=20260814002448&currentRceptNo=20261116001319')
  assert.equal(config.method,'GET')
  assert.equal(config.credentials,'omit')
  assert.equal(config.headers.Authorization,undefined)
  assert.equal(s.result.value.reused,true)
  assert.equal(s.expanded.value,true)
  s.interpret()
  assert.equal(s.expanded.value,false)
  s.interpret()
  assert.equal(s.props.accountMenu.open.mock.callCount(),0)
  assert.equal(s.props.accountMenu.interpretChanges.mock.callCount(),0)
})

test('public cache miss or network failure does not trigger generation, even on login',async t=>{
  const s=mount(t,miss)
  await settle()
  assert.equal(s.result.value,null)
  s.interpret()
  assert.equal(s.props.accountMenu.open.mock.callCount(),1)
  s.get.mock.mockImplementationOnce(async()=>{throw Error('offline')})
  s.props.accountId=10
  await settle()
  assert.equal(s.error.value,'')
  assert.equal(s.props.accountMenu.interpretChanges.mock.callCount(),0)
})

test('a delayed cache read cannot block a click, cause duplicate billing, or overwrite a generated answer',async t=>{
  const read=Promise.withResolvers(),post=Promise.withResolvers()
  const s=mount(t,()=>read.promise,()=>post.promise,10)
  const request=s.interpret()
  s.interpret()
  assert.equal(s.get.mock.calls[0].arguments[1].signal.aborted,true)
  assert.equal(s.props.accountMenu.interpretChanges.mock.callCount(),1)
  post.resolve({...shared,reused:false})
  await request
  read.resolve(Response.json(shared))
  await settle()
  assert.equal(s.result.value.reused,false)
  assert.equal(s.busy.value,false)
})

test('changing company cancels in-flight generation without inserting a stale answer',async t=>{
  const late=Promise.withResolvers()
  const s=mount(t,miss,()=>late.promise,10)
  const request=s.interpret()
  s.props.companyId=8
  await settle()
  assert.equal(s.props.accountMenu.interpretChanges.mock.calls[0].arguments[1].aborted,true)
  late.resolve(shared)
  await request
  assert.equal(s.result.value,null)
  assert.equal(s.busy.value,false)
})

test('a stale comparison requires explicit reload and does not repeat generation', async t=>{
  const s=mount(t,miss,async()=>{throw Object.assign(new Error(),{status:409})},10)
  await s.interpret()
  assert.match(s.error.value,/바뀌/)
  s.interpret()
  assert.equal(s.refresh.mock.callCount(),1)
  assert.equal(s.props.accountMenu.interpretChanges.mock.callCount(),1)
})
