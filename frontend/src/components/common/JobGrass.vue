<script setup>
import { computed, ref, watch } from 'vue'
import GrassSkeleton from './GrassSkeleton.vue'
import { useJobGrassLayout } from '../../composables/useJobGrassLayout.js'
import { firstVisibleDay, weekdayTarget } from '../../domain/calendar/weekdayGrid.js'
import { periodLabel } from '../../domain/company/calendar.js'
import { marketLevel } from '../../domain/market/market.js'
import { activityCountLabel } from '../../domain/market/jobcho.js'

const props = defineProps({
  year: { type: Object, required: true },
  counts: { type: Object, required: true },
  selected: { type: String, default: '' },
  busy: Boolean,
  skeleton: Boolean,
  company: Boolean,
  visible: { type: Boolean, default: true },
})
const emit = defineEmits(['pick'])
const { viewport, blocks } = useJobGrassLayout(props)
const active = ref('')
const cursor = ref('')
const tip = ref(null)
const tabStop = computed(() => {
  const { weekdays } = props.year
  if (weekdays.includes(cursor.value)) return cursor.value
  if (weekdays.includes(props.selected)) return props.selected
  return props.company ? firstVisibleDay(weekdays, props.selected) : weekdays.at(-1)
})
watch(() => props.selected, () => { cursor.value = '' })
watch([() => props.counts, () => props.visible, () => props.skeleton, blocks], clearHover)

const peak = computed(() => Math.max(0, ...props.year.weekdays.map(day => props.counts[day] ?? 0)))
function shade(date) {
  const count = props.counts[date]
  if (count == null) return 'unknown'
  return 'lv' + (props.company ? Math.min(count, 4) : marketLevel(count, peak.value))
}
function label(date) {
  return periodLabel(date) + (props.company ? ' 공시 ' : ' · ') + activityCountLabel(props.counts[date], props.busy)
}
function keys(event) {
  const index = weekdayTarget(props.year, event.target.dataset.day, event.key)
  if (index === undefined) return
  event.preventDefault()
  viewport.value.querySelectorAll('button[data-day]')[index]?.focus()
}
function show(event, date) {
  active.value = date
  if (!props.company) return
  const { left, top, bottom, width } = event.currentTarget.getBoundingClientRect()
  const x = Math.max(85, Math.min(left + width / 2, innerWidth - 85))
  tip.value = { x, y: top < 52 ? bottom : top, below: top < 52 }
}
function clearHover() {
  active.value = ''
  tip.value = null
}
function pick(period) {
  if (props.company) clearHover()
  emit('pick', period)
}
</script>

<template>
  <div ref="viewport" :class="company ? 'company-grid' : 'grass-scroll'" :aria-hidden="skeleton || undefined" @keydown="keys" @mouseleave="clearHover">
    <div v-for="block in blocks" :key="block.dates[0]" class="grid-wrap" :style="{'--weeks':block.columns}">
      <div class="months-row" :aria-hidden="!company">
        <template v-for="month in block.months" :key="month.key">
          <button v-if="company && !skeleton" :style="{gridColumn:month.column}" :class="{chosen:selected.startsWith(month.key)}"
            :aria-pressed="selected===month.key" @click="pick(month.key)">{{month.text}}</button>
          <span v-else :style="{gridColumn:month.column}">{{month.text}}</span>
        </template>
      </div>
      <div class="day-labels" aria-hidden="true"><span>월</span><span>수</span><span>금</span></div>
      <GrassSkeleton v-if="skeleton" class="grass" :columns="block.columns"/>
      <div v-else class="grass" :class="{loading:busy}" role="group" aria-label="JOB초(草) 월~금 공시 · 방향키로 이동">
        <i v-for="i in block.offset" :key="i"></i>
        <button v-for="date in block.weekdays" :key="date" :data-day="date" class="day"
          :class="[shade(date), {picked:selected===date, off:company && selected && !date.startsWith(selected)}]"
          :aria-label="label(date)" :aria-pressed="date===selected" :tabindex="date===tabStop?0:-1"
          :aria-disabled="counts[date]==null" @focus="cursor=date;show($event,date)" @blur="clearHover"
          @mouseenter="show($event,date)" @mouseleave="clearHover" @keydown.esc="clearHover"
          @click="counts[date]!=null && pick(date)"></button>
      </div>
    </div>
  </div>
  <div v-if="tip" class="hover-tip" :class="{below:tip.below}" :style="{left:tip.x+'px',top:tip.y+'px'}">
    {{periodLabel(active)}} · 공시 {{activityCountLabel(counts[active],busy)}}
  </div>
  <div v-if="!company && skeleton" class="grass-caption pending-caption" aria-hidden="true"><i/><i/></div>
  <div v-else-if="!company" class="grass-caption">
    <span>{{active||selected?label(active||selected):'접수일을 선택하세요'}}</span>
    <div>0건 <i v-for="i of 5" :key="i" :class="'lv'+(i-1)"></i>{{peak.toLocaleString('ko-KR')}}건</div>
  </div>
</template>

<style scoped>
.grass-scroll{overflow-x:auto;overscroll-behavior-x:contain;scrollbar-width:thin;margin:16px -4px 10px;padding:4px}
.grass-scroll .grid-wrap{min-width:790px}
.grid-wrap{display:grid;grid-template-columns:22px minmax(0,1fr);row-gap:7px;font-size:12px;color:var(--muted)}
.grass,.months-row,.day-labels{display:grid;gap:clamp(3px,.31vw,5px)}
.grass,.months-row{grid-template-columns:repeat(var(--weeks),minmax(0,1fr));grid-auto-flow:column}
.months-row{grid-column:2;white-space:nowrap}
.grass,.day-labels{grid-template-rows:repeat(5,1fr)}
.day-labels{align-items:center;line-height:0}
.day-labels span:nth-child(1){grid-row:1}.day-labels span:nth-child(2){grid-row:3}.day-labels span:nth-child(3){grid-row:5}
.grass button{border-radius:3px;aspect-ratio:1;min-width:0}
.grass .unknown{background:transparent;box-shadow:inset 0 0 0 1px var(--line);cursor:default}
.grass.loading .unknown{cursor:progress}
.grass button:is(:hover,:focus-visible,[aria-pressed=true]){outline:2px solid var(--ink);outline-offset:1px;position:relative;z-index:1}
.grass-caption,.grass-caption div{display:flex;align-items:center;gap:5px}
.grass-caption{justify-content:space-between;font-size:13px;color:var(--muted);font-variant-numeric:tabular-nums}
.grass-caption span{color:var(--accent);font-size:14px;font-weight:650}
.grass-caption i{height:12px;width:12px;border-radius:3px}
.pending-caption{height:20px}
.pending-caption i{width:min(125px,43%);background:var(--line)}
@media(max-width:540px){.grass-caption,.grass-caption span{font-size:12px}.grass-caption div{gap:3px}.grass-caption i{width:9px;height:9px}.grass-caption{flex-wrap:wrap}}

.company-grid .grid-wrap{grid-template-columns:25px minmax(0,1fr);row-gap:8px}
.company-grid .grid-wrap+.grid-wrap{margin-top:14px}
.company-grid :is(.grass,.months-row,.day-labels){gap:clamp(2px,.31vw,4px)}
.company-grid .months-row>*{font-size:13px;white-space:nowrap;color:var(--muted);width:max-content;font-weight:500}
.months-row button:is(:hover,.chosen){color:var(--accent);font-weight:700}
.months-row button:focus-visible{outline:2px solid var(--accent);outline-offset:2px}
.company-grid .day{border-radius:clamp(2px,.25vw,4px);box-shadow:inset 0 0 0 1px #16292b07}
.day.off:not(:hover,:focus-visible){opacity:.32}
.hover-tip{position:fixed;transform:translate(-50%,calc(-100% - 8px));font-size:13px;pointer-events:none;background:#19262e;color:white;border-radius:7px;padding:7px 11px;z-index:5;white-space:nowrap;box-shadow:0 3px 9px #0001}
.hover-tip.below{transform:translate(-50%,8px)}
@media(max-width:760px){
  .company-grid .grid-wrap{grid-template-columns:19px minmax(0,1fr);row-gap:6px}
  .company-grid :is(.grass,.months-row,.day-labels){gap:clamp(2px,.58vw,4px)}
  .company-grid .day-labels,.company-grid .months-row>*{font-size:11px}
}
@media(prefers-reduced-motion:no-preference){
  .months-row button{transition:color 160ms}
  .company-grid .day{transition:opacity 160ms,background-color 200ms,transform 150ms var(--ease-view)}
  .company-grid .day.picked{transform:scale(1.07)}
}
@media(hover:hover) and (prefers-reduced-motion:no-preference){
  .company-grid .day:hover{transform:scale(1.13)}
}
</style>
