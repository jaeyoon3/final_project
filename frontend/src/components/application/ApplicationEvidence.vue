<script setup>
import {computed,nextTick,ref,shallowRef,toRaw,useId,watch} from 'vue'
import {ArrowUpRight,ChevronDown,Plus,Search,X} from 'lucide-vue-next'
import {
  addFilings,editEntry,emptyRemovals,filingOptions,filingPresets,limits,markRemoved,matchingFilings,maxFilings,
  refreshText,restoredRemovals,suggestedIds,suggestText,
} from '../../domain/application/applicationEvidence.js'

const props=defineProps({
  modelValue:Object, rows:{type:Array,default:()=>[]}, initial:Object, comparison:Object,
  savedInterpretation:{type:Array,default:()=>[]}, year:Number,loading:Boolean,
})
const emit=defineEmits(['update:modelValue'])
const uid=useId()
const options=computed(()=>filingOptions(props.rows))
const available=computed(()=>new Map(options.value.map(row=>[row.id,row])))
const selected=computed(()=>value.value.ids.map(id=>available.value.get(id)).filter(Boolean))
const value=shallowRef(props.modelValue || {ids:[],keywords:[],recentIssues:[]})
// A restored or hand-picked list must not be replaced by a late calendar response.
const preset=ref(props.modelValue ? null : filingPresets[0])
const header=ref(null), expanded=ref(false), query=ref(''), limit=ref(30), list=ref(null)
const selectedSet=computed(()=>new Set(value.value.ids))
const activePreset=computed(()=>{
  if(preset.value!==null)return preset.value
  const count=selectedSet.value.size
  if(!filingPresets.includes(count))return null
  const ranked=suggestedIds(options.value,props.initial,props.comparison,count)
  return ranked.length===count && ranked.every(id=>selectedSet.value.has(id)) ? count : null
})
// Pin at open/preset time only. A checkbox should not jump away from the pointer.
const pinned=shallowRef([])
const ordered=computed(()=>{
  const ids=new Set(pinned.value)
  return [...pinned.value.map(id=>available.value.get(id)).filter(Boolean),...options.value.filter(r=>!ids.has(r.id))]
})
const matches=computed(()=>matchingFilings(ordered.value,query.value))
const additional=computed(()=>matches.value.filter(row=>!selectedSet.value.has(row.id))
  .slice(0,Math.max(0,maxFilings-value.value.ids.length)))
const editor=ref(null), draft=ref(''), editing=ref(null), field=ref(''), error=ref('')
let restored=!!props.modelValue, frozen=false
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
function refreshSelection(){
  const ids=preset.value===null ? value.value.ids
    : suggestedIds(options.value,props.initial,props.comparison,preset.value)
  update(ids)
  if(expanded.value && preset.value!==null) pinned.value=ids
}
function usePreset(count){
  if(!commitDraft())return
  restored=frozen=false
  preset.value=count
  query.value=''
  resetList()
  refreshSelection()
}
function select(ids) {
  if(!commitDraft())return
  preset.value=null
  restored=false
  update(ids)
}
function resetList(){
  limit.value=30
  if(list.value)list.value.scrollTop=0
}
function toggleDetails(){
  if(expanded.value && !commitDraft())return
  expanded.value=!expanded.value
  query.value=''
  resetList()
  if(expanded.value)pinned.value=value.value.ids
  else nextTick(()=>header.value?.scrollIntoView({block:'nearest'}))
}
// Saving and showing the guide must use the same evidence, even if a late response arrives.
function freeze() {
  frozen=true
}
function toggle(id,event) {
  // Invalid edits keep the selection and the checkbox unchanged.
  event.target.checked=selectedSet.value.has(id)
  const ids=value.value.ids
  if(selectedSet.value.has(id)) select(ids.filter(v=>v!==id))
  else if(ids.length<maxFilings) select([...ids,id])
}
watch(()=>props.modelValue,next=>{
  if(toRaw(next)===toRaw(value.value))return
  frozen=false
  cancel()
  expanded.value=false
  preset.value=next ? null : filingPresets[0]
  if(!next){
    restored=false
    value.value={ids:[],keywords:[],recentIssues:[]}
    removed=emptyRemovals()
    refreshSelection()
    return
  }
  value.value=next
  restored=true
  previous=suggestions(next.ids)
  removed=restoredRemovals(next,previous)
})
watch([options,()=>props.initial,()=>props.savedInterpretation,()=>props.comparison],()=>{
  if(restored) {
    previous=suggestions(value.value.ids)
    removed=restoredRemovals(value.value,previous)
  }else if(!frozen) refreshSelection()
},{immediate:true})
watch(query,resetList)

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
  <section class="evidence" :aria-labelledby="uid+'-filings'">
    <div class="summary" ref="header" :class="{open:expanded}">
      <h3 :id="uid+'-filings'">참고 공시</h3>
      <div class="presets" role="group" aria-label="자동으로 담을 공시 수">
        <button v-for="count in filingPresets" :key="count" type="button"
          :aria-pressed="activePreset===count" :disabled="!loading && !options.length"
          @click="usePreset(count)">{{count}}개</button>
      </div>
      <button type="button" class="action details-toggle" :aria-expanded="expanded"
        :aria-controls="expanded ? uid+'-details' : undefined" @click="toggleDetails">
        {{expanded?'접기':'자세히 보기'}} <ChevronDown :size="16" aria-hidden="true"/>
      </button>
    </div>
    <small class="summary-note" role="status" v-if="loading">공시 목록을 확인하고 있어요.</small>
    <small class="summary-note" role="status" v-else-if="!options.length">선택 가능한 공시가 없어요.</small>
    <small class="summary-note" role="status" v-else-if="activePreset===null && !expanded">{{selected.length}}건 선택됨</small>
    <small class="summary-note" role="status" v-else-if="selected.length<preset">
      선택 가능한 공시 {{selected.length}}건을 모두 담았어요.
    </small>

    <div :id="uid+'-details'" v-if="expanded" class="details">
      <div class="choices" v-if="options.length">
        <label class="search">
          <Search :size="16" aria-hidden="true"/>
          <input type="search" v-model="query" aria-label="참고 공시 검색"
            placeholder="공시명, 접수일 또는 접수번호 검색" @keydown.enter.prevent>
        </label>
        <div class="bulk">
          <small aria-live="polite">{{year?year+'년 · ':''}}{{value.ids.length}} / {{maxFilings}}건 선택</small>
          <button v-if="query.trim() && additional.length" type="button"
            @click="select(addFilings(value.ids,additional))">검색 결과 {{additional.length}}건 추가</button>
          <button type="button" :disabled="!selected.length" @click="select([])">전체 해제</button>
        </div>
        <div class="choices-list" ref="list">
          <div v-for="row in matches.slice(0,limit)" :key="row.id" class="filing">
            <label class="option">
              <input type="checkbox" :checked="selectedSet.has(row.id)"
                :disabled="!selectedSet.has(row.id)&&selected.length>=maxFilings"
                @change="toggle(row.id,$event)">
              <time>{{row.date}}</time>
              <span :title="row.title">{{row.title || '제목 없는 공시'}}</span>
            </label>
            <a v-if="row.link" :href="row.link" target="_blank" rel="noopener noreferrer"
              :aria-label="row.title+' 원문 보기'" title="원문 보기"><ArrowUpRight :size="15"/></a>
          </div>
          <small v-if="!matches.length">일치하는 공시가 없어요.</small>
          <button v-if="matches.length>limit" class="more" type="button" @click="limit+=30">
            공시 더 보기 ({{limit}} / {{matches.length}})
          </button>
        </div>
      </div>
      <small v-if="!selected.length">공시를 선택하거나 키워드와 최근 이슈를 직접 적어 주세요.</small>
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
      <slot/>
    </div>
  </section>
</template>

<style scoped>
.evidence{min-width:0}
.summary,.presets,.line,.action,.search,.bulk,.option,.filing,.filing a,.keywords,.keywords li,.recentIssues li,.input-row{display:flex;align-items:center;gap:8px;min-width:0}
.summary{gap:16px}
.summary.open{position:sticky;top:calc(-1 * var(--content-inset, 0px));z-index:1;background:var(--panel);padding-block:8px;margin-block:-8px}
.details :is(button,input,textarea,summary,a){scroll-margin-top:90px}
.summary h3,.line h3{font-size:14px;font-weight:670}
.presets{padding:3px;gap:2px;border-radius:10px;background:var(--page);border:1px solid var(--line)}
.presets button{border-radius:7px;min-width:56px;min-height:30px;font-size:14px;font-weight:600;color:var(--muted)}
.presets button:hover:not(:disabled){color:var(--accent);background:var(--tint)}
.presets button[aria-pressed=true]:not(:disabled){color:var(--accent);background:var(--panel);box-shadow:0 1px 4px #162f2530,0 0 0 1px var(--line)}
.summary-note{display:block;margin-top:5px}
.details{display:grid;grid-template-columns:minmax(0,1fr);gap:14px;margin-top:12px}
.line{margin-bottom:5px;min-height:26px}
.action,.bulk button,.more,.input-row button{color:var(--accent);font-weight:620}
small,time,.action,.bulk button,.input-row button{font-size:13px}
small,time,.input-row button:last-child{color:var(--muted)}
.action{margin-left:auto;gap:3px;min-height:30px}
.action[aria-expanded=true] svg{transform:rotate(180deg)}
ul{list-style:none;padding:0;margin:0}
time,svg,.remove,.filing a{flex:none}
time{font-variant-numeric:tabular-nums}
.remove{display:grid;place-items:center;color:var(--muted);width:25px;height:25px;border-radius:6px;margin-left:auto}
.remove:hover{color:var(--ink);background:var(--l0)}
.choices{padding:12px;border-radius:10px;background:var(--page)}
.choices-list{max-height:184px;overflow:auto;overscroll-behavior:contain}
.filing a{justify-content:center;height:30px;width:30px;color:var(--muted);border-radius:6px}
.filing a:hover{color:var(--accent);background:var(--tint)}
.option{flex:1;min-height:36px;cursor:pointer}
.option span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.option:has(:checked) span{color:var(--accent);font-weight:610}
.search,.input-row input,.input-row textarea{padding:7px 10px;flex:1;min-width:0;border:1px solid var(--line);border-radius:8px;background:var(--panel);font:inherit;color:inherit}
.search input{border:0;background:none;flex:1;min-width:0;outline:none}
.search:focus-within{border-color:var(--accent)}
.bulk{flex-wrap:wrap;gap:6px 12px;margin:8px 0}
.bulk small{margin-right:auto}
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
.edit:hover{color:var(--accent);text-decoration:underline;text-underline-offset:3px}
.editor{margin-top:7px}
.input-row textarea{resize:vertical}
.input-row button{min-height:34px}
button:disabled{cursor:default;opacity:.5}
[role=alert]{display:block;color:var(--danger,#cf5648);margin-top:4px}
@media(prefers-reduced-motion:no-preference){
  .action svg,.presets button{transition:transform .16s ease,background-color .16s,color .16s,box-shadow .16s}
}
@media(max-width:520px){
  .summary{display:grid;grid-template-columns:1fr auto;gap:5px}
  .presets{grid-row:2;grid-column:1/-1}
  .presets button{flex:1;min-height:34px}
  .option{gap:6px;min-height:40px}
  .option span{white-space:normal;line-height:1.4}
  time{font-size:12px}
  .remove{width:28px;height:28px}
  .bulk{row-gap:3px}
  .search input,.input-row input,.input-row textarea{font-size:16px}
}
</style>
