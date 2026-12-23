<script setup>
import BaseCard from '../common/BaseCard.vue'
import {computed, watch} from 'vue'
import {ArrowUpRight, ChevronDown} from 'lucide-vue-next'
import ReportTopics from './ReportTopics.vue'
import ReportCoverage from './ReportCoverage.vue'
import ReportLoading from './ReportLoading.vue'
import ReportInterpretation from './ReportInterpretation.vue'
import DisclosureBrief from './DisclosureBrief.vue'
import {useReportChanges} from '../../composables/useReportChanges.js'
import {interpretationPair} from '../../domain/company/interpretation.js'
import {isPastReportYear,topicReportLabel} from '../../domain/company/reportPeriods.js'
import {reportGroups} from '../../domain/company/updates.js'

const emit=defineEmits(['comparison','prepare','refresh','interpreted'])
const props=defineProps({companyId:Number,year:Number,calendar:Object,rows:Array,accountId:Number,accountMenu:Object})
const {reports,view,current,primary,active,busy,failed,repeat,heading,comparison,
  issues,highlights,wider,older,interests}=useReportChanges(props)
const past=computed(()=>isPastReportYear(props.year))
const topicReport=computed(()=>topicReportLabel(props.year,current.value?.title))
const otherFilings=computed(()=>props.rows.filter(row=>row.type!=='정기보고서' && row.link).slice(0,3))
const sources=computed(()=>heading.value?[heading.value.previous,heading.value.current]:current.value?[current.value]:[])
const expanded=computed(()=>wider.value?[...wider.value.highlights,...wider.value.issues]:[])
const previousOnly=computed(()=>active.value==='EARLIER')
// Keep the current interpretation mounted while browsing the previous period.
// The previous pair is only for reading evidence, never for AI requests.
const pair=computed(()=>interpretationPair(primary.value,highlights.value,issues.value,wider.value,
  previousOnly.value?'ALL':active.value))
const detectionPair=computed(()=>primary.value?.status==='INSUFFICIENT'?null:primary.value)
const labels={ALL:'전체',EARLIER:'이전 업데이트',ADDED:'새로 추가',REMOVED:'언급 빠짐',CHANGED:'내용 변경',NUMBER:'수치 변화',WIDER:'기간 확대'}
const groups=computed(()=>reportGroups(highlights.value,issues.value,older.value))
const filters=['ALL','ADDED','REMOVED','CHANGED','NUMBER','WIDER','EARLIER']
const windows=computed(()=>[
  {source:view.value,items:previousOnly.value?[]:(groups.value[active.value]||[])},
  {source:wider.value,items:['ALL','WIDER'].includes(active.value)?expanded.value:[],wider:true},
  {source:view.value?.earlier,items:['ALL','EARLIER'].includes(active.value)?older.value:[],earlier:true},
].filter(w=>w.items.length))
function groupCount(key){
  if(key==='WIDER')return expanded.value.length
  return groups.value[key].length+(key==='ALL'?older.value.length+expanded.value.length:0)
}
watch(comparison,value=>emit('comparison',value),{flush:'sync'})
</script>

<template>
  <BaseCard class="changes" aria-labelledby="changes-title">
    <ReportInterpretation :pair="pair" :primary="detectionPair" :previous-only="previousOnly" :company-id="companyId" :year="year"
      :account-id="accountId" :account-menu="accountMenu" @interpreted="emit('interpreted',$event)" @refresh="emit('refresh')">
      <h2 id="changes-title">{{past?year+'년 정기보고서 변화':'최근 정기보고서의 변화'}}</h2>
      <div v-if="sources.length" class="report-links">
        <template v-for="(source,i) in sources" :key="source.rceptNo">
          <span v-if="i" aria-hidden="true">→</span>
          <a :href="source.sourceUrl" target="_blank" rel="noopener noreferrer">
            {{source.title}} <small>접수 {{source.publishedOn}}</small> <ArrowUpRight :size="13" aria-hidden="true"/>
          </a>
        </template>
      </div>
    </ReportInterpretation>
    <div v-if="busy" role="status">
      <span class="loading-status">정기보고서의 사업 내용을 확인하고 있어요.</span>
      <ReportLoading/>
    </div>
    <p v-else-if="failed" role="status">보고서 비교 자료를 불러오지 못했습니다. <button @click="repeat++">다시 확인</button></p>
    <template v-else-if="!reports.length">
      <p>{{year}}년에 비교할 정기보고서가 없습니다.{{otherFilings.length ? (past ? ' 해당 연도에' : ' 최근에') + ' 접수된 다른 공시를 확인해 보세요.' : ''}}</p>
      <ul v-if="otherFilings.length" class="other-filings">
        <li v-for="item in otherFilings" :key="item.id">
          <a :href="item.link" target="_blank" rel="noopener noreferrer">
            <small>{{item.date}}</small> {{item.title}} <ArrowUpRight :size="14" aria-hidden="true"/>
          </a>
        </li>
      </ul>
    </template>
    <template v-else>
      <ReportCoverage v-if="primary" :response="primary" :reports="reports"
        :open-first="!highlights.length && !issues.length && !expanded.length"/>
      <ReportTopics v-if="interests.length" :key="current.rceptNo" :items="interests" :report="current" :label="topicReport" :open-first="!windows.length"/>
      <p v-if="view?.status==='INSUFFICIENT' && !windows.length">
        <template v-if="current && !view.previous">비교할 이전 정기보고서를 찾지 못했어요.</template>
        <template v-else>비교에 필요한 보고서 원문을 모두 확보하지 못했어요.</template>
        <template v-if="interests.length"> 위 주제는 {{topicReport}}에서 발췌했어요.</template>
      </p>
      <p v-else-if="!primary">공시 목록과 비교 대상이 일치하지 않아요. <button type="button" @click="emit('refresh')">목록 다시 확인</button></p>
      <p v-else-if="wider && heading===wider" class="scope-note">
        직전 보고서와 비교해 뚜렷한 변화가 없어 {{wider.previous.title}}까지 범위를 넓혔어요.
        <template v-if="accountMenu">AI 해석은 확대 기간을, AI 감지는 직전 보고서 {{primary.previous.title}}와의 차이를 살펴봐요.</template>
      </p>
      <p v-else-if="!windows.length && interests.length">기본 비교에서 뚜렷한 변화를 찾지 못해 {{topicReport}}의 주요 주제를 모았어요.</p>
      <p v-else-if="!windows.length">기본 비교에서 뚜렷한 변화를 찾지 못했어요. 위 보고서 제목을 눌러 원문을 확인해 보세요.</p>
      <div v-if="windows.length" class="kinds" role="group" aria-label="보고서 변화 유형">
        <template v-for="key in filters" :key="key">
          <button v-if="groupCount(key)" type="button" :aria-pressed="key===active"
            @click="active=key">{{labels[key]}} <b>{{groupCount(key)}}</b></button>
        </template>
      </div>
      <p class="scope-note" v-if="active==='REMOVED'">이전 보고서에 있었고 이번 보고서의 같은 절에서 빠진 표현입니다. 사업 중단을 뜻하지는 않습니다.</p>
      <div v-for="w of windows" :key="w.source.previous.rceptNo+w.source.current.rceptNo" class="topics">
        <h3 v-if="w.wider || w.earlier || (wider && active==='ALL')">
          {{w.wider?'기간 확대':w.earlier?'이전 업데이트':'직전 보고서와 비교'}} · {{w.source.previous.title}} → {{w.source.current.title}}
        </h3>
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
    <DisclosureBrief v-if="!busy && accountMenu" :company-id="companyId" :year="year" :calendar="calendar" :events-only="!reports.length"
      :account-id="accountId" :account-menu="accountMenu" @refresh="emit('refresh')"/>
    <div v-if="!busy && rows.length" class="career-row">
      <span>기업 공시와 내 경험을 연결해 보세요.</span>
      <button class="btn" type="button" @click="emit('prepare',reports[0] ?? rows[0])">내 직무와 연결하기</button>
    </div>
  </BaseCard>
</template>
<style scoped>
.changes{margin-top:20px;padding:var(--card-pad)}
.loading-status{position:absolute;clip-path:inset(50%);height:1px;width:1px;overflow:hidden;white-space:nowrap}
.topics summary,.topics summary span,.quotes a{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
.report-links span,.changes p,.topics summary span{font-size:14px;color:var(--muted)}
.report-links,.report-links a,.other-filings a{display:flex;align-items:center;flex-wrap:wrap;gap:4px 7px}
.report-links a,.other-filings a{font-size:14px;color:var(--accent);min-height:28px;overflow-wrap:anywhere}
.report-links a:hover,.other-filings a:hover{text-decoration:underline}
.report-links small,.other-filings small{font-size:12px;color:var(--muted)}
.other-filings{list-style:none;padding:0;margin:12px 0 0}
.other-filings li{border-top:1px solid var(--line);padding:5px 0}
.changes p{margin-top:10px;line-height:1.65;word-break:keep-all}
.changes button,.quotes a{color:var(--accent);font-weight:600}
.changes p a{display:inline-flex;align-items:center;gap:4px;color:var(--accent);font-size:13px;margin:7px 0}
.career-row span{flex:1 1 250px;line-height:1.65;word-break:keep-all}
.kinds{display:flex;gap:6px;flex-wrap:wrap;margin-top:15px}
.changes .kinds button{display:inline-flex;align-items:center;gap:7px;border:1px solid var(--line);border-radius:9px;min-height:34px;padding:5px 11px;color:var(--muted);font-size:13px}
.changes .kinds button:is(:hover,[aria-pressed=true]){background:var(--tint);color:var(--accent)}
.kinds button b{font-variant-numeric:tabular-nums}
@media(max-width:400px){
  .kinds{gap:4px}
  .changes .kinds button{gap:4px;padding-inline:6px;font-size:12px}
}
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
@media(max-width:1130px){.report-links{order:1;flex-basis:100%}}
@media(max-width:455px){#changes-title{font-size:17px}}
@media(max-width:355px){#changes-title{font-size:15px}}
@media(max-width:760px){
.changes{margin-top:15px}.quotes{grid-template-columns:1fr}
.report-links{align-items:flex-start;flex-direction:column}
.report-links span{display:none}
.topics summary b,.topics summary strong{font-size:19px}
}
</style>
