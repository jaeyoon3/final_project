<script setup>
import {computed,nextTick,ref,shallowRef,toRaw,useId,watch} from 'vue'
import {ArrowUpRight,ChevronDown,Plus,Search,X} from 'lucide-vue-next'
import {
  addFilings,editEntry,emptyRemovals,filingOptions,limits,markRemoved,matchingFilings,maxFilings,
  refreshText,restoredRemovals,suggestedIds,suggestText,
} from './applicationEvidence.js'

const props=defineProps({
  modelValue:Object, rows:{type:Array,default:()=>[]}, initial:Object, comparison:Object,
  savedInterpretation:{type:Array,default:()=>[]}, year:Number,
})
const emit=defineEmits(['update:modelValue'])
const uid=useId()
const options=computed(()=>filingOptions(props.rows))
const available=computed(()=>new Map(options.value.map(row=>[row.id,row])))
const selected=computed(()=>value.value.ids.map(id=>available.value.get(id)).filter(Boolean))
const defaults=computed(()=>suggestedIds(options.value,props.initial,props.comparison))
const value=shallowRef(props.modelValue || {ids:[],keywords:[],recentIssues:[]})
const choosing=ref(false), query=ref(''), limit=ref(30)
const matches=computed(()=>matchingFilings(options.value,query.value))
const selectedSet=computed(()=>new Set(value.value.ids))
const additional=computed(()=>matches.value.filter(row=>!selectedSet.value.has(row.id))
  .slice(0,Math.max(0,maxFilings-value.value.ids.length)))
const editor=ref(null), draft=ref(''), editing=ref(null), field=ref(''), error=ref('')
let automatic=!props.modelValue, restored=!!props.modelValue, frozen=false
let previous=suggestions(value.value.ids)
let removed=restored?restoredRemovals(value.value,previous):emptyRemovals()

function suggestions(ids) {
  return suggestText(ids.map(id=>available.value.get(id)).filter(Boolean),props.comparison,props.savedInterpretation)
}
function publish(next) {
  // Parent renders may recreate the rows/interpretation array without changing the selection.
  if(props.modelValue && ['ids','keywords','recentIssues'].every(name=>
    next[name].length===value.value[name].length && next[name].every((v,i)=>v===value.value[name][i]))) return
  value.value=next
  emit('update:modelValue',next)
}
function update(ids) {
  const next=suggestions(ids)
  const text=refreshText(value.value,previous,next,removed)
  previous=next
  publish({ids,...text})
}
function select(ids) {
  automatic=restored=false
  update(ids)
}
// Saving and showing the guide must use the same evidence, even if a late response arrives.
function freeze() {
  frozen=true
}
function toggle(id) {
  const ids=value.value.ids
  if(selectedSet.value.has(id)) select(ids.filter(v=>v!==id))
  else if(ids.length<maxFilings) select([...ids,id])
}
watch(()=>props.modelValue,next=>{
  if(toRaw(next)===toRaw(value.value))return
  frozen=false
  cancel()
  if(!next){
    automatic=true
    restored=false
    value.value={ids:[],keywords:[],recentIssues:[]}
    removed=emptyRemovals()
    update(defaults.value)
    return
  }
  value.value=next
  automatic=false
  restored=true
  previous=suggestions(next.ids)
  removed=restoredRemovals(next,previous)
})
watch([options,defaults,()=>props.savedInterpretation,()=>props.comparison],()=>{
  if(restored) {
    previous=suggestions(value.value.ids)
    removed=restoredRemovals(value.value,previous)
  }else if(!frozen) update(automatic?defaults.value:value.value.ids)
},{immediate:true})
watch(query,()=>{limit.value=30})

function start(name,item=null) {
  if(field.value && !commitDraft()) return
  field.value=name
  editing.value=item
  draft.value=item||''
  nextTick(()=>editor.value?.focus())
}
function cancel() {
  draft.value=error.value=field.value=''
  editing.value=null
}
function remove(name,item) {
  if(editing.value===item && field.value===name) cancel()
  markRemoved(removed,name,item)
  publish({...value.value,[name]:value.value[name].filter(s=>s!==item)})
}
function commitDraft() {
  const name=field.value
  if(!name || (!draft.value.trim() && !editing.value)) { cancel(); return true }
  try{
    const list=editEntry(value.value[name],name,draft.value,editing.value)
    if(editing.value && !list.includes(editing.value)) markRemoved(removed,name,editing.value)
    publish({...value.value,[name]:list})
    cancel()
    return true
  }catch(e){
    error.value=e.message
    nextTick(()=>editor.value?.focus())
    return false
  }
}
function editorKey(event) {
  if(event.isComposing||event.keyCode===229) return
  if(event.key==='Enter' && !event.shiftKey){ event.preventDefault();commitDraft() }
  if(event.key==='Escape'){ event.preventDefault();cancel() }
}
defineExpose({commitDraft,freeze})
</script>

<template>
  <div class="evidence">
    <section :aria-labelledby="uid+'-filings'">
      <div class="line">
        <h3 :id="uid+'-filings'">참고 공시 <span aria-live="polite">{{selected.length}}건</span></h3>
        <small v-if="automatic && selected.length">자동 선택</small>
        <button v-if="options.length" type="button" class="action" :aria-expanded="choosing"
          :aria-controls="uid+'-choices'" @click="choosing=!choosing">
          {{choosing?'선택 완료':'공시 선택'}} <ChevronDown :size="15" aria-hidden="true"/>
        </button>
      </div>
      <div v-show="choosing" :id="uid+'-choices'" class="choices">
        <label class="search">
          <Search :size="16" aria-hidden="true"/>
          <input type="search" v-model="query" aria-label="참고 공시 검색"
            placeholder="공시명, 접수일 또는 접수번호 검색" @keydown.enter.prevent>
        </label>
        <div class="bulk">
          <small>{{year?year+'년 · ':''}}{{value.ids.length}} / {{maxFilings}}건 선택</small>
          <button type="button" @click="select(defaults)">최근 공시 담기</button>
          <button type="button" :disabled="!additional.length" @click="select(addFilings(value.ids,additional))">
            {{additional.length?additional.length+'건 더 담기':'추가 선택'}}
          </button>
          <button type="button" :disabled="!selected.length" @click="select([])">전체 해제</button>
        </div>
        <div class="choices-list">
          <label v-for="row in matches.slice(0,limit)" :key="row.id" class="option">
            <input type="checkbox" :checked="selectedSet.has(row.id)"
              :disabled="!selectedSet.has(row.id)&&selected.length>=maxFilings" @change="toggle(row.id)">
            <time>{{row.date}}</time>
            <span :title="row.title">{{row.title || '제목 없는 공시'}}</span>
          </label>
          <small v-if="!matches.length">일치하는 공시가 없어요.</small>
          <button v-if="matches.length>limit" class="more" type="button" @click="limit+=30">
            공시 더 보기 ({{limit}} / {{matches.length}})
          </button>
        </div>
      </div>
      <ul v-if="selected.length&&!choosing" class="references" aria-label="선택한 공시">
        <li v-for="row in selected" :key="row.id">
          <time>{{row.date}}</time>
          <a v-if="row.link" :href="row.link" target="_blank" rel="noopener noreferrer" :title="row.title+' · 원문 보기'">
            <span>{{row.title || '공시 원문'}}</span><ArrowUpRight :size="13" aria-hidden="true"/>
          </a>
          <span v-else>{{row.title}}</span>
          <button type="button" class="remove" :aria-label="row.date+' '+row.title+' 공시 해제'" @click="toggle(row.id)"><X :size="14"/></button>
        </li>
      </ul>
      <small v-if="!selected.length && !choosing">{{options.length?'공시를 선택하면 관련 키워드와 이슈를 채워 드려요.':'선택 가능한 공시가 없습니다. 키워드와 이슈를 직접 적을 수 있어요.'}}</small>
    </section>
    <section v-for="(rule,name) in limits" :key="name" :aria-labelledby="uid+'-'+name">
      <div class="line">
        <h3 :id="uid+'-'+name">{{rule.label}}</h3>
        <small>{{value[name].length}} / {{rule.count}}</small>
        <button v-if="field!==name" type="button" class="action" :disabled="value[name].length>=rule.count" @click="start(name)">
          <Plus :size="14" aria-hidden="true"/> {{rule.label}} 추가
        </button>
      </div>
      <ul v-if="value[name].length" :class="name">
        <li v-for="item in value[name]" :key="item">
          <button type="button" class="edit" :aria-label="rule.label+' 수정 '+item" title="수정하기" @click="start(name,item)">{{item}}</button>
          <button type="button" class="remove" :aria-label="rule.label+' 삭제 '+item" @click="remove(name,item)"><X :size="13"/></button>
        </li>
      </ul>
      <div v-if="field===name" class="editor">
        <div class="input-row">
          <component :is="name==='keywords'?'input':'textarea'" :ref="el=>editor=el"
            :value="draft" @input="draft=$event.target.value;error=''" @keydown="editorKey" rows="2"
            :aria-label="rule.label+' 입력'" :aria-invalid="!!error"
            :placeholder="name==='keywords'?'예) API 설계, 대용량 처리':'자기소개서와 면접에 활용할 구체적인 이슈를 적어 주세요.'"/>
          <button type="button" @click="commitDraft">{{editing?'수정':'추가'}}</button>
          <button type="button" @click="cancel">취소</button>
        </div>
        <small v-if="error" role="alert">{{error}}</small>
      </div>
    </section>
  </div>
</template>

<style scoped>
.evidence{display:grid;gap:12px;grid-template-columns:minmax(0,1fr)}
.line,.action,.search,.bulk,.option,.references li,.references a,.keywords,.keywords li,.recentIssues li,.input-row{display:flex;align-items:center;gap:8px;min-width:0}
.line{margin-bottom:5px;min-height:26px}
.line h3{font-size:14px;font-weight:670}
.line span,.action,.bulk button,.more,.input-row button{color:var(--accent);font-weight:620}
.line span{margin-left:4px}
small,time,.action,.bulk button,.input-row button{font-size:13px}
small,time,.input-row button:last-child{color:var(--muted)}
.action{margin-left:auto;gap:3px;min-height:26px}
.action[aria-expanded=true] svg{transform:rotate(180deg)}
ul{list-style:none;padding:0;margin:0}
.references,.choices{padding:6px 11px;border-radius:10px;background:var(--page)}
.references,.choices-list{max-height:162px;overflow:auto;overscroll-behavior:contain}
.references li{min-height:30px}
.references a{color:var(--ink);text-decoration:none;gap:4px}
.references a svg{color:var(--muted)}
.references span,.option span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
time,svg,.remove{flex:none}
time{font-variant-numeric:tabular-nums}
.remove{display:grid;place-items:center;color:var(--muted);width:25px;height:25px;border-radius:6px;margin-left:auto}
.remove:hover{color:var(--ink);background:var(--l0)}
.choices{padding:10px}
.search,.input-row input,.input-row textarea{padding:7px 10px;flex:1;min-width:0;border:1px solid var(--line);border-radius:8px;background:var(--panel);font:inherit;color:inherit}
.search input{border:0;background:none;flex:1;min-width:0;outline:none}
.search:focus-within{border-color:var(--accent)}
.bulk{flex-wrap:wrap;gap:6px 12px;margin:8px 0}
.bulk small{margin-right:auto}
.option{cursor:pointer;padding:6px 0}
.option input{margin:0;accent-color:var(--accent);width:16px;height:16px;flex:none}
.more{padding:6px 0;width:100%}
.keywords{flex-wrap:wrap;gap:6px}
.keywords li{background:var(--tint);color:var(--accent);border-radius:7px;font-weight:600;gap:1px;max-width:100%;padding-left:9px;font-size:13px}
.keywords .remove{color:inherit}
.edit{text-align:left;line-height:1.5;overflow-wrap:anywhere}
.recentIssues{display:grid;gap:5px}
.recentIssues li{align-items:flex-start}
.recentIssues li::before{content:"";margin-top:10px;width:5px;height:5px;flex:none;border-radius:50%;background:var(--accent)}
.recentIssues .edit{padding:2px 0}
.edit:hover,.references a:hover{color:var(--accent);text-decoration:underline;text-underline-offset:3px}
.editor{margin-top:7px}
.input-row textarea{resize:vertical}
.input-row button{min-height:34px}
button:disabled{cursor:default;opacity:.5}
[role=alert]{display:block;color:var(--danger,#cf5648);margin-top:4px}
@media(max-width:520px){
  .references li,.option{gap:6px;min-height:38px}
  .references span,.option span{white-space:normal;line-height:1.4}
  time{font-size:12px}
  .remove{width:28px;height:28px}
  .bulk small{width:100%}
}
</style>
