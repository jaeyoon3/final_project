<script setup>
import {computed, ref, watch} from 'vue'
import {ArrowUpRight, ChevronDown} from 'lucide-vue-next'
import {getChanges} from '../../api/api.js'
import ReportTopics from './ReportTopics.vue'
import ReportInterpretation from './ReportInterpretation.vue'
import {interpretationPair} from '../../domain/company/interpretation.js'
import {verifiedChanges, verifiedHighlights, earlierHighlights, reportGroups, verifiedWider, recentInterests} from '../../domain/company/updates.js'

const emit=defineEmits(['comparison','prepare','refresh','interpreted'])
const props=defineProps({companyId:Number,year:Number,calendar:Object,rows:Array,accountId:Number,accountMenu:Object})
const reports=computed(()=>props.rows.filter(r=>r.type==='정기보고서').sort((a,b)=>b.date.localeCompare(a.date)||b.id.localeCompare(a.id)))
const view=ref(null),busy=ref(false),failed=ref(false),repeat=ref(0)
const issues=computed(()=>view.value?verifiedChanges(view.value,reports.value):[])
const highlights=computed(()=>verifiedHighlights(view.value,reports.value))
const wider=computed(()=>!highlights.value.length?verifiedWider(view.value,reports.value):null)
const older=computed(()=>wider.value ? [] : earlierHighlights(view.value,reports.value))
const interests=computed(()=>recentInterests(view.value,reports.value))
const usable=computed(()=>wider.value?.highlights.length?wider.value.highlights:highlights.value)
const gpu=computed(()=>usable.value.find(item=>item.kind==='CHANGED' && item.tags.includes('GPUaaS') &&
  item.currentQuote.includes('단일 플랫폼') && item.currentQuote.includes('통합 제공')))
const expanded=computed(()=>wider.value?[...wider.value.highlights,...wider.value.issues]:[])
const active=ref('ALL')
const pair=computed(()=>interpretationPair(view.value,highlights.value,issues.value,wider.value,active.value))
const labels={ALL:'전체',ADDED:'새로 추가',REMOVED:'언급 빠짐',CHANGED:'내용 변경',NUMBER:'수치 변화',WIDER:'전전 보고서와 비교',EARLIER:'이전 업데이트'}
const groups=computed(()=>reportGroups(highlights.value,issues.value,older.value))
const windows=computed(()=>[
  {source:view.value,items:active.value==='ALL'?groups.value.ALL:active.value==='EARLIER'?[]:(groups.value[active.value]||[])},
  {source:wider.value,items:['ALL','WIDER'].includes(active.value)?expanded.value:[],wider:true},
  {source:view.value?.earlier,items:['ALL','EARLIER'].includes(active.value)?older.value:[],earlier:true},
].filter(w=>w.items.length))
function groupCount(key){
  if(key==='WIDER')return expanded.value.length
  return groups.value[key].length+(key==='ALL'?older.value.length+expanded.value.length:0)
}
watch(view,response=>emit('comparison',response?.current && (usable.value.length||interests.value.length||issues.value.length)?{
  current:response.current, previous:wider.value?.previous||response.previous, highlights:usable.value, interests:interests.value,
}:null),{flush:'sync'})
watch([()=>props.calendar,()=>props.companyId,()=>props.year,repeat],async (_,__,cleanup)=>{
  const task=new AbortController()
  cleanup(()=>task.abort())
  active.value='ALL'
  view.value=null
  failed.value=false
  busy.value=false
  if(!reports.value.length) return
  busy.value=true
  try{
    const next=await getChanges(props.companyId,props.year,task.signal)
    if(!task.signal.aborted) view.value=next
  }catch{if(!task.signal.aborted)failed.value=true}
  finally{if(!task.signal.aborted)busy.value=false}
},{immediate:true})
</script>

<template>
  <section class="panel changes" aria-labelledby="changes-title">
    <div class="change-head">
      <h2 id="changes-title">최근 정기보고서의 변화</h2>
      <span v-if="active==='EARLIER' && view?.earlier">{{view.earlier.previous.title}} → {{view.earlier.current.title}}</span>
      <span v-else-if="wider && (active==='WIDER' || active==='ALL')">{{wider.previous.title}} → {{wider.current.title}}</span>
      <span v-else-if="view?.previous">{{view.previous.title}} → {{view.current.title}}</span>
    </div>
    <p v-if="busy" role="status">두 보고서의 사업 내용을 대조하고 있습니다.</p>
    <p v-else-if="failed" role="status">보고서 비교 자료를 불러오지 못했습니다. <button @click="repeat++">다시 확인</button></p>
    <p v-else-if="!reports.length">{{year}}년에 비교할 정기보고서가 없습니다.</p>
    <p v-else-if="view?.status==='INSUFFICIENT' && !windows.length">비교에 필요한 두 보고서의 원문이 모두 준비되지 않았습니다.</p>
    <template v-else>
      <ReportTopics v-if="interests.length" :key="view.current.rceptNo" :items="interests" :report="view.current" :open-first="!windows.length"/>
      <p v-if="wider" class="scope-note">직전 보고서와 비교해 뚜렷한 문구 변화가 없어 최신 보고서를 전전 보고서와 다시 대조했어요.</p>
      <p v-else-if="!windows.length && interests.length">뚜렷한 변화를 찾지 못해 최신 보고서에 적힌 사업·연구 내용을 모았어요.</p>
      <p v-else-if="!windows.length">자동으로 확인한 변화가 없어요. <a v-if="reports[0]?.link" :href="reports[0].link" target="_blank" rel="noopener noreferrer">최신 보고서에서 직접 확인하기</a></p>
      <ReportInterpretation v-if="pair && accountMenu" :pair="pair" :company-id="companyId" :year="year"
        :account-id="accountId" :account-menu="accountMenu" @interpreted="emit('interpreted',$event)" @refresh="emit('refresh')" />
      <div v-if="windows.length" class="kinds" role="group" aria-label="보고서 변화 유형">
        <template v-for="(label,key) in labels" :key="key">
          <button v-if="groupCount(key)" :aria-pressed="key===active" @click="active=key">{{label}} <b>{{groupCount(key)}}</b></button>
        </template>
      </div>
      <p class="scope-note" v-if="older.length">최신 보고서의 주요 문구 변화가 {{highlights.length}}건이라 직전 비교에서 {{older.length}}건을 더 찾았어요.</p>
      <p class="scope-note" v-if="active==='REMOVED'">이전 보고서에 있었고 이번 보고서의 같은 절에서 빠진 표현입니다. 사업 중단을 뜻하지는 않습니다.</p>
      <div class="career-row" v-if="usable.length && !['EARLIER','NUMBER','REMOVED'].includes(active)">
        <span v-if="gpu && active!=='ADDED'"><strong>백엔드 면접 질문</strong>　가속기 할당 요청이 시간 초과로 두 번 들어오면 중복 배정을 어떻게 막을까요?</span>
        <span v-else>지원 직무와 PDF를 넣으면 어떤 변화에 주목할지 추천해 드려요.</span>
        <button class="btn" @click="emit('prepare',reports[0])">내 직무와 연결하기</button>
      </div>
      <div v-for="w of windows" :key="w.source.previous.rceptNo+w.source.current.rceptNo" class="topics">
        <h3 v-if="w.wider">전전 보고서와 비교 · {{w.source.previous.publishedOn}} → {{w.source.current.publishedOn}}</h3>
        <h3 v-if="w.earlier">이전 업데이트 · {{w.source.previous.publishedOn}} → {{w.source.current.publishedOn}}</h3>
        <details v-for="issue of w.items" :key="issue.topic+issue.description" :class="{metric:highlights.length && !issue.section}">
          <summary><em :class="issue.kind||'NUMBER'">{{labels[issue.kind]||'수치 변화'}}</em><strong>{{issue.topic}}</strong><b>{{issue.description}}</b><span>근거 보기 <ChevronDown :size="16"/></span></summary>
          <p v-if="issue.section">{{issue.section}}<template v-if="issue.kind==='REMOVED' && active!=='REMOVED'"> · 이 부분에서 빠진 표현입니다. 사업 중단 여부는 별도 확인이 필요합니다.</template></p>
          <div class="quotes">
            <div v-for="side of ['previous','current']" :key="side">
              <a :href="w.source[side].sourceUrl" target="_blank" rel="noopener noreferrer">{{w.source[side].publishedOn}} · {{w.source[side].title}} <ArrowUpRight :size="15"/></a>
              <p><small v-if="(side==='previous' && issue.kind==='ADDED') || (side==='current' && issue.kind==='REMOVED')">같은 항목의 문맥 · </small>{{side==='previous'?issue.previousQuote:issue.currentQuote}}</p>
            </div>
          </div>
        </details>
      </div>
    </template>
  </section>
</template>
<style scoped>
.changes{margin-top:20px;padding:22px 27px}
.change-head,.topics summary,.topics summary span,.quotes a{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
.change-head span,.changes p,.topics summary span{font-size:14px;color:var(--muted)}
.changes p{margin-top:10px;line-height:1.65;word-break:keep-all}
.changes button,.quotes a{color:var(--accent);font-weight:600}
.changes p a{display:inline-flex;align-items:center;gap:4px;color:var(--accent);font-size:13px;margin:7px 0}
.career-row span{flex:1 1 250px;line-height:1.65;word-break:keep-all}
.kinds{display:flex;gap:6px;flex-wrap:wrap;margin-top:15px}
.changes .kinds button{display:inline-flex;align-items:center;gap:7px;border:1px solid var(--line);border-radius:9px;min-height:34px;padding:5px 11px;color:var(--muted);font-size:13px}
.changes .kinds button:is(:hover,[aria-pressed=true]){background:var(--tint);color:var(--accent)}
.kinds button b{font-variant-numeric:tabular-nums}
.scope-note{font-size:13px}
.topics{margin-top:10px}
.topics h3{font-size:15px;padding:13px 0 6px;color:var(--muted);border-top:1px solid var(--line)}
.topics em{font-style:normal;font-size:12px;padding:4px 9px;background:var(--tint);color:var(--accent);border-radius:7px;font-weight:700}
.topics em.REMOVED{background:var(--page);color:var(--muted)}
.topics em.CHANGED{color:var(--ink);background:var(--l0)}
.topics summary{word-break:keep-all;overflow-wrap:anywhere}
.topics summary strong{max-width:min(100%,450px)}
.topics summary{list-style:none;padding:10px 0;cursor:pointer}
.topics summary::-webkit-details-marker{display:none}
.topics summary strong{font-size:22px;color:var(--accent)}
.topics summary b{font-size:19px;letter-spacing:-.03em;flex:1;min-width:min(100%,180px);word-break:keep-all}
.career-row{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:8px;margin-top:14px;padding:10px 14px;border-radius:10px;background:color-mix(in srgb,var(--tint) 52%,var(--panel));font-size:14px}
.career-row button{border-color:transparent}
.topics .metric summary strong,.topics .metric summary b{font-size:15px;color:var(--muted)}
.topics .metric summary b{color:var(--ink)}
.topics summary span{font-size:13px}
.topics summary strong{font-size:19px}
.topics summary span{margin-left:auto;gap:4px}
details[open] summary svg{transform:rotate(180deg)}
details+details{border-top:1px solid var(--line)}
.quotes{display:grid;grid-template-columns:1fr 1fr;gap:22px;padding:16px 0;border-top:1px solid var(--line)}
.quotes a{gap:4px;font-size:14px}
.quotes p{color:var(--ink);overflow-wrap:anywhere}
@media(max-width:760px){
.changes{margin-top:15px;padding:16px}.quotes{grid-template-columns:1fr}
.topics summary b,.topics summary strong{font-size:19px}
}
</style>
