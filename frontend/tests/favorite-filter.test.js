import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { compileScript, parse } from '@vue/compiler-sfc'
import { shallowReactive } from 'vue'

const file = new URL('../src/components/market/FavoriteFilter.vue', import.meta.url)
const {descriptor} = parse(readFileSync(file,'utf8'), {filename:'FavoriteFilter.vue'})
const script = compileScript(descriptor, {id:'favorite-filter',inlineTemplate:true})
const source = script.content.replace(/from ['"]vue['"]/g, 'from "' + import.meta.resolve('vue') + '"')
const {default:Filter} = await import('data:text/javascript;base64,'+Buffer.from(source).toString('base64'))

const companies = [
  {companyId:12, name:'푸른산업', corpCode:'00123456'},
  {companyId:25, name:'푸른산업', corpCode:'00123457'},
  {companyId:37, name:'우리전자', corpCode:'00888888'}
]

function filter(initial) {
  const props = shallowReactive({companies, modelValue:Object.freeze(initial)})
  const render = Filter.setup(props, {expose(){}, emit(event, ids) {
    assert.equal(event,'update:modelValue')
    props.modelValue = Object.freeze(ids)
  }})
  function buttons(node) {
    if (node.type==='button') return [node.props]
    return Array.isArray(node.children) ? node.children.flatMap(buttons) : []
  }
  return {props, buttons:()=>buttons(render({},[]))}
}

test('company buttons distinguish matching names and can build a nonconsecutive subset',()=>{
  const {props,buttons} = filter([])
  assert.deepEqual(buttons().map(b=>b['aria-pressed']),[true,false,false,false])
  assert.deepEqual(buttons().slice(1).map(b=>b['aria-label']),companies.map(c=>c.name+' · '+c.corpCode))
  buttons()[1].onClick()
  buttons()[3].onClick()
  assert.deepEqual(props.modelValue,[12,37])
  assert.deepEqual(buttons().map(b=>b['aria-pressed']),[false,true,false,true])
  buttons()[1].onClick()
  assert.deepEqual(props.modelValue,[37])
  buttons()[3].onClick()
  assert.deepEqual(props.modelValue,[])
  assert.equal(buttons()[0]['aria-pressed'],true)
})

test('explicitly selecting every company still allows deselecting one or resetting all',()=>{
  const {props,buttons} = filter([12,25])
  buttons()[3].onClick()
  buttons()[2].onClick()
  assert.deepEqual(props.modelValue,[12,37])
  buttons()[0].onClick()
  assert.deepEqual(props.modelValue,[])
  assert.deepEqual(buttons().map(b=>b['aria-pressed']),[true,false,false,false])
})
