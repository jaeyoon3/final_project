<script setup>
import { nextTick, ref, computed } from 'vue'
import { Search, X, ArrowUpWideNarrow, ArrowDownWideNarrow, ChevronLeft, ChevronRight,
  ChevronDown, SlidersHorizontal, Files, GitCompareArrows } from 'lucide-vue-next'
import BaseButton from '../common/BaseButton.vue'
import BaseCard from '../common/BaseCard.vue'
import { types } from '../../domain/company/filings.js'
import { periodLabel } from '../../domain/company/calendar.js'

const props = defineProps({ filters: Object, canCompare: Boolean })
const emit = defineEmits(['open'])
const { kind, period, query, asc, page, searching, dated, selected, maxPage, shown, filter, reset } = props.filters
const titleInput = ref(null), titleToggle = ref(null)
const groups=computed(()=>types.map((type,i)=>({type,i,count:dated.value.filter(r=>r.type===type).length})))
const donut=computed(()=>{
  let start=0
  if(!dated.value.length)return 'var(--l0)'
  const pieces=groups.value.filter(g=>g.count).map(g=>{
    const from=start
    start+=360*g.count/dated.value.length
    return 'var(--type'+g.i+') '+from+'deg '+start+'deg'
  })
  return 'conic-gradient('+pieces.join(',')+')'
})
function toggleTitle(){
  searching.value=!searching.value
  query.value=''
  nextTick(()=>(searching.value?titleInput:titleToggle).value?.focus())
}
</script>

<template>
  <div class="lower">
    <BaseCard class="records">
      <div class="list-head">
        <h2>{{period?periodLabel(period)+' 공시':'공시 내역'}}</h2><small aria-live="polite">{{selected.length.toLocaleString('ko-KR')}}건</small>
        <button class="icon" ref="titleToggle" aria-label="공시 제목 검색" :aria-expanded="searching" @click="toggleTitle"><Search :size="17"/></button>
        <label class="btn select-kind"><SlidersHorizontal :size="15"/>{{kind||'전체 유형'}} <ChevronDown :size="14"/>
          <select :value="kind" aria-label="공시 유형" @change="filter($event.target.value)"><option value="">전체 유형</option><option v-for="v in types" :key="v">{{v}}</option></select>
        </label>
        <button class="icon" :aria-label="asc?'최신순으로':'오래된 순으로'" :title="asc?'최신순으로':'오래된 순으로'" @click="asc=!asc"><ArrowUpWideNarrow v-if="asc" :size="17"/><ArrowDownWideNarrow v-else :size="17"/></button>
      </div>
      <div v-if="searching" class="field-row"><input ref="titleInput" v-model="query" placeholder="공시 제목 검색" aria-label="공시 제목" @keydown.esc="toggleTitle"><button aria-label="검색 닫기" @click="toggleTitle"><X :size="16"/></button></div>
      <div v-if="shown.length">
        <button class="record" v-for="row in shown" :key="row.id" @click="emit('open',row)">
          <time>{{row.date.replaceAll('-','.')||'날짜 미제공'}}</time><span class="tag" :class="'tag'+types.indexOf(row.type)">{{row.type}}</span>
          <span class="subject">{{row.title||'제목 미제공'}}</span><ChevronRight :size="17"/>
        </button>
        <div v-if="maxPage>1" class="pager">
          <button class="icon" :disabled="page===1" aria-label="이전 페이지" @click="page--"><ChevronLeft :size="16"/></button>
          <span>{{page}} <em>/</em> {{maxPage}}</span>
          <button class="icon" :disabled="page>=maxPage" aria-label="다음 페이지" @click="page++"><ChevronRight :size="16"/></button>
        </div>
      </div>
      <div v-else class="placeholder calendar-state"><Files :size="26"/><p>선택한 조건에 맞는 공시가 없습니다.</p><button v-if="period||kind||query" @click="reset()">조건 초기화</button></div>
    </BaseCard>
    <BaseCard as="aside" class="distribution">
      <h2>공시 유형별 분포</h2>
      <div class="analysis">
        <button class="donut" :style="{background:donut}" @click="filter('')" aria-label="모든 유형 보기"><span><b>{{dated.length}}</b>전체 공시</span></button>
        <div class="keys">
          <button v-for="g in groups" :key="g.type" :class="{current:kind===g.type}" :aria-pressed="kind===g.type" @click="filter(g.type)">
            <i :style="{background:'var(--type'+g.i+')'}"></i>{{g.type}}<strong>{{g.count}}건</strong>
          </button>
        </div>
      </div>
      <BaseButton class="compare" :disabled="!canCompare" @click="emit('open',null)"><GitCompareArrows :size="17"/>공시 비교</BaseButton>
    </BaseCard>
  </div>
</template>

<style scoped>
.calendar-state{height:auto;min-height:180px;padding:20px;text-align:center;line-height:1.6;word-break:keep-all}
</style>
