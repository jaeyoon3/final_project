<script setup>
import JobChoLabel from '../common/JobChoLabel.vue'
import {computed,ref,watch,onMounted,onUnmounted} from 'vue'
import { CalendarDays, ChevronDown, CircleHelp, TrendingUp, X } from 'lucide-vue-next'
import { activitySummary, calendar, monthTotals, periodLabel } from '../../domain/company/calendar.js'

const props = defineProps({ companyName:String, year:Number, years:Array, rows:Array, period:String, kind:String })
const emit = defineEmits(['pick','year','clearKind'])
const manualMonthly = ref(false)
const autoMonthly = ref(false)
const monthly = computed(()=>manualMonthly.value || autoMonthly.value)
watch(()=>props.kind, kind=>{autoMonthly.value=kind==='정기보고서'}, {immediate:true})
const media = globalThis.matchMedia?.('(max-width: 760px)')
const compact = ref(media?.matches ?? false)
const changeLayout = () => compact.value = media.matches
const weeklyPanel = ref(null)
const monthlyPanel = ref(null)
const chartHeight = ref(0)
let observer
function measureView() {
  const active = monthly.value ? monthlyPanel.value : weeklyPanel.value
  chartHeight.value = active?.offsetHeight ?? 0
}
onMounted(()=>{
  media?.addEventListener('change',changeLayout)
  if (typeof ResizeObserver === 'undefined') return
  observer = new ResizeObserver(measureView)
  observer.observe(weeklyPanel.value)
  observer.observe(monthlyPanel.value)
  measureView()
})
onUnmounted(()=>{
  media?.removeEventListener('change',changeLayout)
  observer?.disconnect()
})
watch(monthly,()=>{if(observer)measureView()},{flush:'post'})
const grids = computed(()=>compact.value ?
  [calendar(props.year,props.rows,0,6),calendar(props.year,props.rows,6)] :
  [calendar(props.year,props.rows)])
const totals = computed(()=>monthTotals(props.year,props.rows))
const summary = computed(()=>activitySummary(grids.value))
const selectedCount = computed(()=>props.period
  ? props.rows.filter(row=>row.date?.startsWith(props.period)).length : 0)
const { format } = new Intl.NumberFormat('ko-KR')
const peak = computed(()=>totals.value.reduce((a,b)=>b.count>a.count?b:a))
const tip = ref(null)
const help = ref(false)
const focusDay = ref('')
watch([()=>props.period,()=>props.year], ([period,year])=>{
  focusDay.value=period.length===10?period:(period||year+'-01')+'-01'
},{immediate:true})
watch([()=>props.rows, monthly, compact], ()=>{tip.value=null})
function show(e, cell) {
  const {left,top,bottom,width} = e.currentTarget.getBoundingClientRect()
  tip.value={x:Math.max(85,Math.min(left+width/2,innerWidth-85)),y:top<52?bottom:top,below:top<52,cell}
}
function choose(value) {
  tip.value=null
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
function moveFocus(event) {
  if(!event.target.matches('button.day'))return
  const cells=Array.from(event.currentTarget.querySelectorAll('button.day'))
  const index=cells.indexOf(event.target)
  const next={ArrowRight:index+7,ArrowLeft:index-7,ArrowUp:index-1,ArrowDown:index+1,Home:0,End:cells.length-1}[event.key]
  if(next===undefined)return
  event.preventDefault()
  cells[next]?.focus()
}
</script>

<template>
  <section class="panel activity" aria-labelledby="activity-heading">
    <div class="bar">
      <div class="activity-title"><h2 id="activity-heading">{{ companyName }} <JobChoLabel /></h2>
        <button class="help" aria-label="공시 집계 기준" :aria-expanded="help" @click="help=!help" @keydown.esc="help=false" @blur="help=false">
          <CircleHelp :size="17"/>
        </button>
        <div v-if="help" class="guide" role="status">
          선택한 기업의 공시에서 지분공시와 거래소 지분공시를 제외했습니다.
          접수일 수는 선택한 연도와 유형에서 공시가 한 건 이상 접수된 날짜 수입니다.
          주간 보기의 한 칸은 하루이며, 옅은 색부터 0건, 1건, 2건, 3건, 4건 이상입니다.
          날짜나 월을 선택하면 아래 목록에서 해당 공시를 확인할 수 있습니다.
        </div>
      </div>
      <div class="switch" :class="{monthly}" role="group" aria-label="활동 표시 방식" @keydown="switchByKey">
        <button v-for="(v,i) in ['주간','월간']" :key="v" :class="{active:monthly===!!i}" :aria-pressed="monthly===!!i" @click="toggleView(!!i)">{{v}}</button>
      </div>
      <label class="btn year"><CalendarDays :size="16"/>{{year}}년<ChevronDown :size="15"/>
        <select aria-label="연도 선택" :value="year" @change="emit('year',Number($event.target.value))">
          <option v-for="y in years" :key="y" :value="y">{{y}}년</option>
        </select>
      </label>
    </div>
    <div class="chips summary">
      <button v-if="kind" :aria-label="kind+' 필터 해제'" @click="emit('clearKind')">{{kind}} <X :size="13"/></button>
      <span v-else>전체 유형</span>
      <span class="counts" aria-live="polite">연간 <strong>{{ format(summary.receipts) }}건</strong> · 접수일 <strong>{{ format(summary.activeDays) }}일</strong></span>
      <span class="selection" aria-live="polite" aria-atomic="true">
        <button v-if="period" :aria-label="periodLabel(period)+' '+format(selectedCount)+'건 필터 해제'" @click="choose(period)">{{periodLabel(period)}} · {{format(selectedCount)}}건 <X :size="13"/></button>
      </span>
    </div>
    <div class="activity-chart" :style="{height:chartHeight?chartHeight+'px':undefined}">
    <div ref="weeklyPanel" class="chart-view contributions" :aria-hidden="monthly" :inert="monthly || undefined"
      @keydown="moveFocus" @mouseleave="tip=null">
      <div v-for="(block,i) in grids" :key="i" class="semester" :style="{'--cols':block.columns}">
        <div class="month-row">
          <button v-for="m in block.months" :key="m.key" :style="{gridColumn:m.column}" :class="{chosen:period.startsWith(m.key)}" :aria-pressed="period===m.key" @click="choose(m.key)">{{periodLabel(m.key)}}</button>
        </div>
        <div class="weekdays"><span v-for="day in ['월','','수','','금','','일']">{{day}}</span></div>
        <div class="tiles">
          <template v-for="(cell,j) in block.days" :key="j">
            <button v-if="cell" class="day" :class="['lv'+cell.level,{picked:period===cell.date,off:period&&!cell.date.startsWith(period)}]"
              :aria-label="periodLabel(cell.date)+' 공시 '+format(cell.count)+'건'" :aria-pressed="period===cell.date"
              :tabindex="focusDay===cell.date ? 0 : -1"
              @mouseenter="show($event,cell)" @focus="focusDay=cell.date;show($event,cell)" @blur="tip=null" @mouseleave="tip=null"
              @keydown.esc="tip=null" @click="choose(cell.date)"></button>
            <i v-else></i>
          </template>
        </div>
      </div>
    </div>
    <div ref="monthlyPanel" class="chart-view histogram" :aria-hidden="!monthly" :inert="!monthly || undefined" @keydown="moveMonth">
      <button v-for="m in totals" :key="m.key" :class="{chosen:period.startsWith(m.key),muted:period&&!period.startsWith(m.key)}"
        @click="choose(m.key)" :aria-pressed="period===m.key" :aria-label="periodLabel(m.key)+' 공시 '+format(m.count)+'건'">
        <b>{{format(m.count)}}</b><span :style="{'--bar-height':Math.max(2, m.count / Math.max(peak.count,1)*72)+'%'}"></span>{{periodLabel(m.key)}}
      </button>
    </div>
    </div>
    <div class="hover-tip" v-if="tip" :class="{below:tip.below}" :style="{left:tip.x+'px',top:tip.y+'px'}">{{periodLabel(tip.cell.date)}} · 공시 {{format(tip.cell.count)}}건</div>
    <div class="activity-foot">
      <div class="peak" v-if="peak.count"><TrendingUp :size="16"/>최다 공시 <b>{{periodLabel(peak.key)}} · {{format(peak.count)}}건</b></div>
      <div v-else class="peak">표시할 공시가 없어요</div>
      <div v-if="!monthly" class="legend">적음 <i v-for="n in 5" :class="'lv'+(n-1)" :key="n"></i> 많음</div>
      <span v-else class="note">월별 공시 수</span>
    </div>
  </section>
</template>
<style scoped>
.activity-title,.peak,.activity-foot,.help{display:flex;align-items:center}
.activity-title{gap:6px;position:relative;min-width:0}
.activity-title h2{word-break:keep-all;overflow-wrap:anywhere}
.switch,.year{flex:none}
.summary{flex-wrap:wrap;color:var(--muted);font-size:14px;margin-top:5px}
.counts{font-variant-numeric:tabular-nums;white-space:nowrap}
.counts strong{color:var(--accent);font-weight:670}
.help{color:var(--muted);padding:5px}
.help:hover,.help[aria-expanded=true]{color:var(--accent)}
.guide{position:absolute;left:0;top:calc(100% + 6px);width:min(338px,78vw);padding:14px;background:var(--ink);color:var(--panel);font-size:14px;line-height:1.6;word-break:keep-all;border-radius:10px;z-index:3}
.activity-chart{margin-top:21px}
.contributions{--gap:clamp(2px,.31vw,4px)}
.semester{display:grid;grid-template-columns:25px minmax(0,1fr);row-gap:8px}
.semester+.semester{margin-top:14px}
.tiles,.month-row{grid-template-columns:repeat(var(--cols),minmax(0,1fr));gap:var(--gap)}
.month-row{grid-column:2;display:grid;align-items:center}
.month-row button{font-size:13px;white-space:nowrap;color:var(--muted);width:max-content;font-weight:500}
.month-row button:hover,.chosen{color:var(--accent)!important;font-weight:700!important}
.weekdays{display:grid;grid-template-rows:repeat(7,1fr);gap:var(--gap);align-items:center;font-size:12px;line-height:0;color:var(--muted)}
.day{border-radius:clamp(2px,.25vw,4px);aspect-ratio:1;box-shadow:inset 0 0 0 1px #16292b07}
.day.off{opacity:.32}
.day:hover,.day.picked,.day:focus-visible{opacity:1;outline:2px solid var(--ink);outline-offset:1px;z-index:1}
.hover-tip{position:fixed;transform:translate(-50%,calc(-100% - 8px));font-size:13px;pointer-events:none;background:#19262e;color:white;border-radius:7px;padding:7px 11px;z-index:5;white-space:nowrap;box-shadow:0 3px 9px #0001}
.activity-foot{margin-top:21px;justify-content:space-between}
.peak{gap:6px;font-size:13.5px;color:var(--muted)}
.peak b{color:var(--ink);font-weight:600}
.peak svg{color:var(--accent)}
.legend{margin-top:0}
.histogram{display:grid;grid-template-columns:repeat(12,minmax(0,1fr));height:200px;gap:2%;background:repeating-linear-gradient(to top,transparent,transparent 44px,var(--line) 45px);background-position:0 -24px}
.histogram button{display:flex;flex-direction:column;align-items:center;justify-content:flex-end;font-size:13px;color:var(--muted);gap:6px}
.histogram b{color:var(--ink);font-weight:600}
.histogram span{background:var(--l2);border-radius:5px 5px 0 0;width:72%}
.histogram button:hover span,.histogram button.chosen span{background:var(--l4)}
@media(max-width:760px){
  .activity-chart{margin-top:15px}
  .contributions{--gap:clamp(2px,.58vw,4px)}
  .semester{grid-template-columns:19px minmax(0,1fr);row-gap:6px}
  .weekdays,.month-row button,.histogram button{font-size:11px}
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
