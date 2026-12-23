<script setup>
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { marketLevel } from '../../domain/market/market.js'
import { periodLabel } from '../../domain/company/calendar.js'
import { activityCountLabel } from '../../domain/market/jobcho.js'
const props=defineProps({year:Object,counts:Object,selected:String,busy:Boolean})
const emit=defineEmits(['pick'])
const viewport=ref(null)
const active=ref('')
const cursor=ref('')
const tabStop=computed(()=>props.year.weekdays.includes(cursor.value)?cursor.value:props.year.weekdays.at(-1))
const peak=computed(()=>Math.max(0,...props.year.weekdays.map(d=>props.counts[d]??0)))
const label=d=>periodLabel(d)+' · '+activityCountLabel(props.counts[d],props.busy)
function keys(event){
  const {weekdays,offset}=props.year
  const index=weekdays.indexOf(event.target.dataset.day)
  if(index<0)return
  const row=(index+offset)%5
  const target={
    ArrowLeft:index-5, ArrowRight:index+5,
    ArrowDown:row<4?index+1:index, ArrowUp:row>0?index-1:index,
    Home:0, End:weekdays.length-1
  }[event.key]
  if(target===undefined)return
  event.preventDefault()
  const next=event.currentTarget.querySelectorAll('button')[target]
  if(next)next.focus()
}
let resize
onMounted(()=>{
  const strip=viewport.value
  // Start at the latest week on narrow screens, including after a split-pane resize.
  // Keep the reader's scroll position once they have started exploring the dates.
  let previousWidth=0
  function alignLatest(){
    const overflow=strip.scrollWidth-strip.clientWidth
    if (overflow>0 && previousWidth<=0 && !strip.contains(document.activeElement)) {
      strip.scrollLeft=overflow
    }
    previousWidth=overflow
  }
  alignLatest()
  resize=new ResizeObserver(alignLatest)
  resize.observe(strip)
})
onBeforeUnmount(()=>resize?.disconnect())
</script>
<template>
  <div ref="viewport" class="grass-scroll">
    <div class="grid-wrap" :style="{'--weeks':year.columns}">
      <div class="months-row" aria-hidden="true"><span v-for="month of year.months" :key="month.column" :style="{gridColumn:month.column}">{{month.text}}</span></div>
      <div class="day-labels" aria-hidden="true"><span>월</span><span>수</span><span>금</span></div>
      <div class="grass" :class="{loading:busy}" role="group" aria-label="JOB초(草) 월~금 공시 · 방향키로 이동" @keydown="keys" @mouseleave="active=''">
        <i v-for="i in year.offset" :key="i"></i>
        <button v-for="d of year.weekdays" :key="d" :class="counts[d]==null?'unknown':'lv'+marketLevel(counts[d],peak)"
          :data-day="d" :tabindex="d===tabStop?0:-1" :aria-label="label(d)" :aria-pressed="d===selected"
          :aria-disabled="counts[d]==null" @focus="cursor=d;active=d" @blur="active=''" @mouseenter="active=d"
          @click="counts[d]!=null && emit('pick',d)"></button>
      </div>
    </div>
  </div>
  <div class="grass-caption">
    <span>{{active||selected?label(active||selected):'접수일을 선택하세요'}}</span>
    <div>0건 <i v-for="i of 5" :key="i" :class="'lv'+(i-1)"></i>{{peak.toLocaleString('ko-KR')}}건</div>
  </div>
</template>
<style scoped>
.grass-scroll{overflow-x:auto;overscroll-behavior-x:contain;scrollbar-width:thin;margin:16px -4px 10px;padding:4px}
.grid-wrap{min-width:790px;display:grid;grid-template-columns:22px 1fr;row-gap:7px;font-size:12px;color:var(--muted)}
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
@media(max-width:540px){.grass-caption,.grass-caption span{font-size:12px}.grass-caption div{gap:3px}.grass-caption i{width:9px;height:9px}.grass-caption{flex-wrap:wrap}}
</style>
