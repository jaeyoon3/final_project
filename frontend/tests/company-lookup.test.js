import assert from 'node:assert/strict'
import test from 'node:test'
import { vueModule } from './vue-module.js'
import { readFileSync } from 'node:fs'
import { parse, compileScript } from '@vue/compiler-sfc'
import { createRenderer, nextTick, reactive } from 'vue'
import { companyCache, maySelect, searchDelay } from '../src/domain/company/companyLookup.js'

test('single complete syllables and corporate codes start immediately, incomplete jamo settle',()=>{
  for(const key of ['', '삼', '00126380']) assert.equal(searchDelay(key),0)
  assert.equal(searchDelay('삼성전자'),65)
  assert.equal(searchDelay('ㅅ'),160)
  assert.equal(searchDelay('삼ㅅ'),160)
})

test('the exact first page expires after 30 seconds, with no prefix reuse and a bounded LRU',()=>{
  let now=0
  const cache=companyCache(()=>now)
  cache.save('삼',{items:[1],nextCursor:'A'})
  assert.equal(cache.read('삼성전자'),null)
  for(let i=0;i<23;i++)cache.save(String(i),{items:[]})
  assert.equal(cache.read('삼').nextCursor,'A')
  cache.save('대원',{items:[2]})
  assert.equal(cache.read('0'),null)
  assert.equal(cache.read('삼').nextCursor,'A')
  now=30000
  assert.equal(cache.read('삼'),null)
})
test('IME confirm and key repeats cannot open the first result',()=>{
  assert.equal(maySelect({isComposing:true}),false)
  assert.equal(maySelect({keyCode:229}),false)
  assert.equal(maySelect({repeat:true}),false)
  assert.equal(maySelect({keyCode:13}),true)
})

// Mount the component with an in-memory host. Only network and logo assets are replaced.
async function companyView(filename){
  const file=new URL('../src/'+filename,import.meta.url)
  const {descriptor}=parse(readFileSync(file,'utf8'),{filename})
  const script=compileScript(descriptor,{id:'search',inlineTemplate:true}).content
    .replace(/import CompanyMark from [^\n]+/,'const CompanyMark = {render:()=>null}')
    .replace(/from ['"]([^'"]+)['"]/g,(_,source)=>
      'from "'+(source.endsWith('.vue')?vueModule(new URL(source,file)):source.startsWith('.')?new URL(source,file).href:import.meta.resolve(source))+'"')
  return (await import('data:text/javascript;base64,'+Buffer.from(script).toString('base64'))).default
}
const Dialog=await companyView('components/company/CompanySearch.vue')
const Favorites=await companyView('pages/FavoritesPage.vue')
function node(type) {
  return {type, props:{}, children:[], showModal(){}, close(){}, focus(){}}
}
const renderer=createRenderer({
  createElement:node,createText:node,createComment:node,
  patchProp(el,key,prev,value){el.props[key]=value},
  insert(el,parent,anchor){
    el.parent=parent
    parent.children.splice(anchor?parent.children.indexOf(anchor):parent.children.length,0,el)
  },
  remove(el){el.parent.children.splice(el.parent.children.indexOf(el),1)},
  parentNode:el=>el.parent,
  nextSibling:el=>el.parent?.children[el.parent.children.indexOf(el)+1],
  setElementText(el,text){el.text=text},setText(el,text){el.text=text}
})
const walk=el=>[el,...el.children.flatMap(walk)]
const redraw=async()=>{await new Promise(resolve=>setImmediate(resolve));await nextTick()}

test('favorites render a page and keep duplicate company names distinct without API lookups',async t=>{
  t.mock.method(globalThis,'fetch',()=>assert.fail('the favorites filter should be local'))
  const root=node('root'),opened=[]
  const favorites=[{companyId:10,name:'대원산업',corpCode:'00192365'},{companyId:11,name:'대원산업',corpCode:'00872063'}]
  const app=renderer.createApp(Favorites,{favorites,mode:'api',allowMarket:true,onSelect:(item,mode)=>opened.push([item.companyId,mode])})
  app.mount(root)
  try{
    assert.equal(root.children[0].type,'main')
    assert.ok(!walk(root).some(e=>e.type==='dialog'))
    const entries=()=>walk(root).filter(e=>e.props.class==='entry')
    const input=walk(root).find(e=>e.type==='input')
    input.props.onInput({target:{value:'대원 산업'}})
    await nextTick()
    assert.equal(entries().length,2)
    input.props.onInput({target:{value:'00872063'}})
    await nextTick()
    assert.equal(entries().length,1)
    entries()[0].props.onClick()
    assert.deepEqual(opened,[[11,'api']])
  }finally{app.unmount()}
})

test('removing a filtered favorite only affects that legal entity and never opens the detail',async ()=>{
  const favorites=reactive([{companyId:10,name:'대원산업',corpCode:'00192365'},{companyId:11,name:'대원산업',corpCode:'00872063'}])
  const root=node('root')
  const app=renderer.createApp(Favorites,{favorites,mode:'api',allowMarket:true,
    onSelect:()=>assert.fail('removal should not navigate'),
    onRemove:company=>favorites.splice(favorites.indexOf(company),1)})
  app.mount(root)
  try{
    const input=walk(root).find(e=>e.type==='input')
    input.props.onInput({target:{value:'00872063'}})
    await nextTick()
    const remove=()=>walk(root).find(e=>e.props.class==='remove')
    assert.match(remove().props['aria-label'],/00872063 관심 해제/)
    assert.equal(remove().parent.type,'li')
    await remove().props.onClick()
    assert.deepEqual(favorites.map(c=>c.companyId),[10])
    assert.equal(remove(),undefined)
    input.props.onInput({target:{value:''}})
    await nextTick()
    await remove().props.onClick()
    assert.equal(favorites.length,0)
    assert.ok(walk(root).some(e=>e.text==='아직 관심 기업이 없어요.'))
  }finally{app.unmount()}
})

test('composition input requests 삼 without waiting for blur, ignores the old response, and commits one click',async t=>{
  const pending=new Map()
  t.mock.method(globalThis,'fetch',(url,{signal})=>new Promise(resolve=>{
    const key=new URL(url,'http://localhost').searchParams.get('keyword')
    pending.set(key,{signal,reply:items=>resolve({ok:true,json:async()=>({items,hasNext:false})})})
  }))
  const root=node('root')
  const selected=[]
  const app=renderer.createApp(Dialog,{initialMode:'api',samples:[],onSelect:(c,mode)=>selected.push([c.companyId,mode])})
  app.mount(root)
  try{
    const input=walk(root).find(e=>e.type==='input')
    input.props.onInput({target:{value:'삼'},isComposing:true})
    await nextTick()
    assert.equal(pending.get('').signal.aborted,true)
    const company={companyId:42,name:'삼성전자',corpCode:'00126380'}
    pending.get('삼').reply([company])
    pending.get('').reply([])
    await redraw()
    const button=walk(root).find(e=>e.props.class==='result-row')
    let prevented=false
    button.props.onMousedown({button:0,preventDefault:()=>{prevented=true}})
    assert.equal(prevented,true)
    input.props.onInput({target:{value:'삼'},isComposing:false})
    await nextTick()
    assert.equal(walk(root).find(e=>e.props.class==='result-row'),button)
    button.props.onClick({})
    assert.deepEqual(selected,[[42,'api']])
  }finally{app.unmount()}
})
