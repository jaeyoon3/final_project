<script setup>
import { RefreshCw } from 'lucide-vue-next'
import { formatChecked } from '../../domain/company/updates.js'
import { useDisclosureFeedback } from '../../composables/useDisclosureFeedback.js'
import BaseButton from '../common/BaseButton.vue'

const props = defineProps({ disclosures: Object })
const emit = defineEmits(['open','search'])
const {
  detail, busy, notice, noticeError, rows, year, years, calendar, calendarBusy, calendarError,
  unverified, loadingYear, calendarNotice, hasCode, checked, recent, load, loadYear, chooseYear,
} = props.disclosures
const confirmation = useDisclosureFeedback(props.disclosures)
</script>

<template>
  <div class="api-line">
    <span v-if="!detail" role="status">{{busy?'기업 공시를 불러오는 중입니다.':'기업 정보'}}</span>
    <span v-else-if="calendarBusy" role="status">{{calendarNotice}}</span>
    <span v-else-if="calendar">{{calendar.year}}년 접수 공시 · 지분공시 제외 · OpenDART <span class="checked-at">{{formatChecked(calendar.checkedAt)}} 확인</span></span>
    <span v-else-if="rows.length">저장된 최근 공시 중 {{year}}년 {{rows.length}}건</span>
    <span v-else>{{year}}년 공시 조회</span>
    <BaseButton v-if="!busy && !detail" @click="load()">다시 시도</BaseButton>
    <div class="sync-actions" v-else-if="hasCode && detail">
      <BaseButton :disabled="busy||calendarBusy" @click="load(true)" title="선택 연도와 관계없이 최신 정기보고서 원문을 확인합니다. 기본 24시간 동안 성공 결과를 재사용합니다.">{{busy?'갱신 중':'정기보고서 갱신'}}</BaseButton>
      <BaseButton :disabled="busy||calendarBusy" @click="loadYear(true)" title="선택 연도의 공시 목록을 다시 조회합니다. 1분 이내에는 같은 확인 결과를 사용합니다."><RefreshCw :size="15"/>{{calendarBusy?'확인 중':'공시 업데이트 확인'}}</BaseButton>
    </div>
  </div>
  <p class="refresh-note" v-if="detail && !unverified && (calendarError || !hasCode)" role="status">
    {{calendarNotice}} <button v-if="calendarError" @click="loadYear">다시 확인</button>
  </p>
  <p class="refresh-note" v-if="noticeError && notice" role="status">{{notice}}</p>
  <Transition name="confirm">
    <div v-if="confirmation" class="confirmation" role="status">
      <div><p class="refresh-note">{{confirmation}}</p></div>
    </div>
  </Transition>
  <section class="refresh-note additions" v-if="checked && calendar && recent?.length" role="status">
    <p>직전 목록보다 공시 {{recent.length}}건이 추가됐습니다. 1분 이내에는 같은 확인 결과를 사용합니다.</p>
    <button v-for="filing of recent" :key="filing.id" @click="emit('open',filing)">{{filing.date}} · {{filing.title}}</button>
  </section>
  <div v-if="!detail && !busy" class="panel placeholder">기업을 다시 검색해 주세요.</div>
  <div v-else-if="unverified && !loadingYear" class="panel placeholder calendar-state" role="status">
    <p>{{calendarNotice}}</p>
    <select v-if="hasCode" class="btn" aria-label="연도 선택" :value="year" @change="chooseYear(Number($event.target.value))">
      <option v-for="y in years" :key="y" :value="y">{{y}}년</option>
    </select>
    <button v-if="calendarError" @click="loadYear">다시 확인</button>
    <button v-else-if="!hasCode" @click="emit('search')">기업 다시 찾기</button>
  </div>
</template>

<style scoped>
.api-line{min-height:var(--control-height)}
.checked-at{white-space:nowrap}
.checked-at::before{content:'· '}
.refresh-note{margin:0 0 16px;padding:12px 16px;border-radius:8px;background:var(--tint);color:var(--ink);font-size:14px;font-weight:500;line-height:1.6;letter-spacing:-.015em;word-break:keep-all;overflow-wrap:anywhere}
.refresh-note button{color:var(--accent);font-weight:600}
.additions{max-height:230px;overflow:auto}
.additions button{display:block;margin-top:8px;text-align:left}
.confirmation{display:grid;grid-template-rows:1fr}
.confirmation>div{min-height:0;overflow:hidden}
@media(prefers-reduced-motion:no-preference){
  .confirm-enter-active,.confirm-leave-active{transition:grid-template-rows var(--enter) var(--ease-out),opacity var(--enter) ease}
  .confirm-enter-from,.confirm-leave-to{grid-template-rows:0fr;opacity:0}
}
@media(max-width:760px){
  .api-line{display:grid;grid-template-columns:minmax(0,1fr);grid-template-rows:minmax(1lh,auto) minmax(var(--control-height),auto);justify-items:start}
}
@media(max-width:420px){
  .api-line>span{min-height:2lh}
  .checked-at{display:block}
  .checked-at::before{content:none}
}
.calendar-state{height:auto;min-height:180px;padding:20px;text-align:center;line-height:1.6;word-break:keep-all}
</style>
