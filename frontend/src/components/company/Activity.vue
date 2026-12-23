<script setup>
import BaseCard from '../common/BaseCard.vue'
import JobChoLabel from '../common/JobChoLabel.vue'
import JobGrass from '../common/JobGrass.vue'
import LoadingSkeleton from '../common/LoadingSkeleton.vue'
import {computed,ref,watch} from 'vue'
import { CalendarDays, ChevronDown, CircleHelp, TrendingUp, X } from 'lucide-vue-next'
import { activitySummary, calendar, monthTotals, periodLabel } from '../../domain/company/calendar.js'

const props = defineProps({ companyName:String, year:Number, years:Array, rows:Array, period:String, kind:String, loading:Boolean, yearDisabled:Boolean })
const emit = defineEmits(['pick','year','clearKind'])
const manualMonthly = ref(false)
const autoMonthly = ref(false)
const monthly = computed(()=>manualMonthly.value || autoMonthly.value)
watch(()=>props.kind, kind=>{autoMonthly.value=kind==='정기보고서'}, {immediate:true})
const weeklyPanel = ref(null)
const monthlyPanel = ref(null)
const chart = ref(null)
// Only a view change may animate height. Mounting, resizing and receiving
// data always use the active panel's intrinsic size.
watch(monthly,(showMonthly,_,cleanup)=>{
  if(!chart.value?.animate || !globalThis.matchMedia?.('(prefers-reduced-motion: no-preference)').matches)return
  const [from,to]=showMonthly?[weeklyPanel.value,monthlyPanel.value]:[monthlyPanel.value,weeklyPanel.value]
  if(!from?.offsetHeight || !to?.offsetHeight)return
  const animation=chart.value.animate(
    [{height:from.offsetHeight+'px'},{height:to.offsetHeight+'px'}],
    {duration:260,easing:'cubic-bezier(.22,.72,.25,1)'})
  cleanup(()=>animation.cancel())
},{flush:'post'})
const grid = computed(()=>calendar(props.year,props.rows))
const totals = computed(()=>monthTotals(props.year,props.rows))
const summary = computed(()=>activitySummary([grid.value]))
const selectedCount = computed(()=>props.period
  ? props.rows.filter(row=>row.date?.startsWith(props.period)).length : 0)
const { format } = new Intl.NumberFormat('ko-KR')
const peak = computed(()=>totals.value.reduce((a,b)=>b.count>a.count?b:a))
const help = ref(false)
function choose(value) {
  emit('pick', value === props.period ? '' : value)
}
function toggleView(v) {
  // Changing the visualization must never widen a selected day to a whole month.
  manualMonthly.value=v
  autoMonthly.value=false
}
function switchByKey(event) {
  const view={ArrowRight:1,End:1,ArrowLeft:0,Home:0}[event.key]
  if(view===undefined)return
  event.preventDefault()
  toggleView(Boolean(view))
  event.currentTarget.querySelectorAll('button')[view].focus()
}
function moveMonth(event) {
  const buttons=Array.from(event.currentTarget.querySelectorAll('button'))
  const index=buttons.indexOf(event.target)
  const columns=getComputedStyle(event.currentTarget).gridTemplateColumns.split(' ').length
  const next={ArrowLeft:index-1,ArrowRight:index+1,ArrowUp:index-columns,ArrowDown:index+columns,Home:0,End:11}[event.key]
  if(index<0 || next===undefined)return
  event.preventDefault()
  buttons[next]?.focus()
}
</script>

<template>
  <BaseCard class="activity" aria-labelledby="activity-heading" :aria-busy="loading">
    <div class="bar">
      <div class="activity-title"><h2 id="activity-heading">{{ companyName }} <JobChoLabel /></h2>
        <button class="help" aria-label="공시 집계 기준" :aria-expanded="help" @click="help=!help" @keydown.esc="help=false" @blur="help=false">
          <CircleHelp :size="17"/>
        </button>
        <div v-if="help" class="guide" role="status">
          선택한 기업의 공시에서 지분공시와 거래소 지분공시를 제외했습니다.
          접수일 수는 선택한 연도와 유형에서 공시가 한 건 이상 접수된 날짜 수입니다.
          주간 보기에는 월~금만 표시하며, 옅은 색부터 0건, 1건, 2건, 3건, 4건 이상입니다. 연간·월간 합계에는 주말도 포함합니다.
          날짜나 월을 선택하면 아래 목록에서 해당 공시를 확인할 수 있습니다.
        </div>
      </div>
      <div class="switch" :class="{monthly}" role="group" aria-label="활동 표시 방식" @keydown="switchByKey">
        <button v-for="(v,i) in ['주간','월간']" :key="v" :class="{active:monthly===!!i}" :aria-pressed="monthly===!!i" @click="toggleView(!!i)">{{v}}</button>
      </div>
      <label class="btn year"><CalendarDays :size="16"/>{{year}}년<ChevronDown :size="15"/>
        <select aria-label="연도 선택" :value="year" :disabled="yearDisabled" @change="emit('year',Number($event.target.value))">
          <option v-for="y in years" :key="y" :value="y">{{y}}년</option>
        </select>
      </label>
    </div>
    <div v-if="loading" class="chips summary"><LoadingSkeleton :rows="1" class="summary-placeholder"/></div>
    <div v-else class="chips summary">
      <button v-if="kind" :aria-label="kind+' 필터 해제'" @click="emit('clearKind')">{{kind}} <X :size="13"/></button>
      <span v-else>전체 유형</span>
      <span class="counts" aria-live="polite">연간 <strong>{{ format(summary.receipts) }}건</strong> · 접수일 <strong>{{ format(summary.activeDays) }}일</strong></span>
      <span class="selection" aria-live="polite" aria-atomic="true">
        <button v-if="period" :aria-label="periodLabel(period)+' '+format(selectedCount)+'건 필터 해제'" @click="choose(period)">{{periodLabel(period)}} · {{format(selectedCount)}}건 <X :size="13"/></button>
      </span>
    </div>
    <div ref="chart" class="activity-chart">
    <div ref="weeklyPanel" class="chart-view contributions" :aria-hidden="monthly" :inert="monthly || undefined">
      <JobGrass company :skeleton="loading" :year="grid" :counts="grid.counts" :selected="period" :visible="!monthly" @pick="choose"/>
    </div>
    <div ref="monthlyPanel" class="chart-view histogram" :aria-hidden="!monthly" :inert="!monthly || undefined" @keydown="moveMonth">
      <LoadingSkeleton v-if="loading" kind="monthly"/>
      <template v-else>
      <button v-for="m in totals" :key="m.key" :class="{chosen:period.startsWith(m.key),muted:period&&!period.startsWith(m.key)}"
        @click="choose(m.key)" :aria-pressed="period===m.key" :aria-label="periodLabel(m.key)+' 공시 '+format(m.count)+'건'">
        <b>{{format(m.count)}}</b><span :style="{'--bar-height':Math.max(2, m.count / Math.max(peak.count,1)*72)+'%'}"></span>{{periodLabel(m.key)}}
      </button>
      </template>
    </div>
    </div>
    <div class="activity-foot">
      <LoadingSkeleton v-if="loading" :rows="1" class="peak-placeholder"/>
      <div class="peak" v-else-if="peak.count"><TrendingUp :size="16"/>최다 공시 <b>{{periodLabel(peak.key)}} · {{format(peak.count)}}건</b></div>
      <div v-else class="peak">표시할 공시가 없어요</div>
      <div v-if="!monthly" class="legend">적음 <i v-for="n in 5" :class="'lv'+(n-1)" :key="n"></i> 많음</div>
      <span v-else class="note">월별 공시 수</span>
    </div>
  </BaseCard>
</template>
<style scoped>
.activity-title,.peak,.activity-foot,.help{display:flex;align-items:center}
.activity-title{gap:6px;position:relative;min-width:0}
.activity-title h2{word-break:keep-all;overflow-wrap:anywhere}
.switch,.year{flex:none}
.summary{flex-wrap:wrap;color:var(--muted);font-size:14px;margin-top:5px}
.summary-placeholder{width:min(215px,80%)}
.peak-placeholder{width:min(132px,44%)}
.counts{font-variant-numeric:tabular-nums;white-space:nowrap}
.counts strong{color:var(--accent);font-weight:670}
.help{color:var(--muted);padding:5px}
.help:hover,.help[aria-expanded=true]{color:var(--accent)}
.guide{position:absolute;left:0;top:calc(100% + 6px);width:min(338px,78vw);padding:14px;background:var(--ink);color:var(--panel);font-size:14px;line-height:1.6;word-break:keep-all;border-radius:10px;z-index:3}
.activity-chart{margin-top:21px}
.activity-foot{margin-top:21px;justify-content:space-between;min-height:20px}
.peak{gap:6px;font-size:13.5px;color:var(--muted)}
.peak b{color:var(--ink);font-weight:600}
.peak svg{color:var(--accent)}
.legend{margin-top:0}
.histogram{display:grid;grid-template-columns:repeat(12,minmax(0,1fr));height:200px;gap:2%;background:repeating-linear-gradient(to top,transparent,transparent 44px,var(--line) 45px);background-position:0 -24px}
.histogram button{display:flex;flex-direction:column;align-items:center;justify-content:flex-end;font-size:13px;color:var(--muted);gap:6px}
.histogram b{color:var(--ink);font-weight:600}
.histogram span{background:var(--l2);border-radius:5px 5px 0 0;width:72%}
.histogram button.chosen{color:var(--accent);font-weight:700}
.histogram button:hover span,.histogram button.chosen span{background:var(--l4)}
@media(max-width:760px){
  .activity-chart{margin-top:15px}
  .histogram button{font-size:11px}
  .bar{flex-wrap:wrap}.activity-title{gap:3px}
  .summary{font-size:13px;gap:6px;margin-top:9px}
  .activity-foot{margin-top:17px}.peak,.legend{font-size:12px;gap:4px}
  .legend i{width:11px}.histogram{gap:1%}
  .bar{gap:7px}.year{gap:4px;font-size:13px;height:33px;padding:0 8px}
  .year svg:first-child{display:none}
}
@media(max-width:540px){
  .activity-title{flex:1 0 100%}
  .switch{margin-left:0}.year{margin-left:auto}
  .summary{font-size:12px}.summary button{font-size:12px}
  .histogram{gap:3px;grid-template-columns:repeat(12,minmax(0,1fr))}
  .histogram button{font-size:10px;white-space:nowrap}
  .histogram b{font-size:clamp(8px,2.65vw,11px);letter-spacing:-.04em}
  .legend i{width:9px}
}
</style>
<style scoped src="../../styles/activity-motion.css"></style>
