<script setup>
import BaseCard from '../common/BaseCard.vue'
import { computed, watch } from 'vue'
import { ArrowUpRight, RefreshCw, ChevronsLeft, ChevronsRight } from 'lucide-vue-next'
import FavoriteFilter from './FavoriteFilter.vue'
import JobGrass from '../common/JobGrass.vue'
import JobChoLabel from '../common/JobChoLabel.vue'
import LoadingSkeleton from '../common/LoadingSkeleton.vue'
import { useMarketCompany } from '../../composables/useMarketCompany.js'
import { useMarketActivity } from '../../composables/useMarketActivity.js'
import { vCompanyScroll } from '../../directives/companyScroll.js'
import { periodLabel } from '../../domain/company/calendar.js'
import { landingSummary } from '../../domain/market/market.js'
import { createMarketArchive } from '../../domain/market/marketArchive.js'

const props = defineProps({
  active: { type: Boolean, default: true },
  home: Boolean,
  favorites: { type: Array, default: () => [] },
  signedIn: Boolean,
  onlyStars: Boolean,
})
const emit = defineEmits(['select', 'search', 'summary', 'favorites', 'all'])

const fmt = n => n.toLocaleString('ko-KR')
const clock = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul', month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false,
})
const archive = import.meta.env.DEV && import.meta.env.VITE_MARKET_ARCHIVE === '1'
  ? createMarketArchive(clock)
  : null

const { opening, unavailable, showCompany, cancelLookup } = useMarketCompany(emit)
const {
  onlyStars, chosen, starList, targets, end, year, counts, known, total, recovered, busy, error, day, load,
} = useMarketActivity(props, archive, cancelLookup)
const { selected, count, view, page, last, pageRows, placeholders, listing, listError, showDay } = day

// Activity can already be warm from the landing page. Keep confirmed days and
// the three prefetched rows visible while the remaining requests finish.
const pendingActivity = computed(() => busy.value && (!onlyStars.value || starList.value.length > 0))
const pendingGrass = computed(() => pendingActivity.value && !known.value)
const pendingDay = computed(() => pendingActivity.value && !selected.value)
const loadingRows = computed(() => pendingDay.value || (listing.value && !pageRows.value.length) ? 10 : placeholders.value)
const portal = computed(() => view.value?.source === 'portal')
const savedApi = computed(() => view.value?.source === 'saved')
const preview = computed(() => view.value?.source === 'preview')
const sourceLink = computed(() => 'https://dart.fss.or.kr/dsac001/mainAll.do?selectDate=' + selected.value.replaceAll('-', '.'))
const restored = computed(() => Object.keys(recovered.value))
const restoredTotal = computed(() => restored.value.reduce((n, date) => n + counts.value[date], 0))
const summary = computed(() => {
  if (!known.value) return '공시 활동'
  if (restored.value.length) return known.value + '일 확인'
  return (known.value < 365 ? '확인분 ' : '') + fmt(total.value) + '건'
})

// Only the unfiltered total belongs on the landing page.
watch([total, known, busy, onlyStars], ([sum, days, loading, filtered]) => {
  const value = landingSummary(sum, days, loading, filtered)
  if (value) emit('summary', value)
}, { immediate: true })
</script>

<template>
  <BaseCard class="market" aria-labelledby="market-label">
    <div class="market-head">
      <h2 id="market-label"><JobChoLabel /></h2>
      <strong>{{summary}}</strong>
      <div class="scope" :class="{star:onlyStars}" role="group" aria-label="기업 범위">
        <button :aria-pressed="!onlyStars" @click="emit('all')">전체 기업</button>
        <button :aria-pressed="onlyStars" @click="emit('favorites')">{{signedIn ? '관심 기업 ' + starList.length : '관심 기업'}}</button>
      </div>
      <button class="reload" type="button" :disabled="busy" @click="load()" aria-label="공시 활동 새로고침"><RefreshCw :size="16"/></button>
    </div>
    <div class="range">{{onlyStars?'관심 기업 '+targets.length+'곳':'전체 기업'}} · 최근 365일 · {{year.dates[0]}} – {{end}} · 지분공시 제외
      <span v-if="!busy && known && known<365"> · 빈 테두리는 미확인</span>
      <span v-if="pendingGrass" role="status"> · {{onlyStars?'관심 기업을 모으고 있어요':'공시를 집계하고 있어요'}}</span>
      <span v-else-if="busy && known"> · {{known}} / 365일 집계 중</span>
    </div>
    <div v-if="restored.length" class="range sources">
      <span>OpenDART {{known-restored.length}}일 · {{fmt(total-restoredTotal)}}건</span>
      <span>DART 공개 목록 {{restored.length}}일 · {{fmt(restoredTotal)}}건</span>
    </div>
    <FavoriteFilter v-if="onlyStars && starList.length>1" v-model="chosen" :companies="starList" />
    <p v-else-if="onlyStars && starList.length" class="range">{{starList[0].name}} · 관심 기업 1곳</p>
    <p v-if="onlyStars && !starList.length" role="status">기업 화면에서 별을 누르면 공시를 한곳에 모아 볼 수 있어요. <button @click="emit('search')">기업 찾기</button></p>
    <template v-else>
      <JobGrass :skeleton="pendingGrass" :year="year" :counts="counts" :selected="selected" :busy="busy" @pick="showDay"/>
      <p v-if="error" class="partial" role="status">
        {{ known === 365 ? '최신 집계를 받지 못해 마지막 확인 자료를 표시해요.' : (365-known)+'일의 공시 건수를 확인하지 못했어요.' }}
        <button @click="load()">다시 시도</button>
      </p>
    </template>
    <template v-if="selected || pendingDay">
      <div class="summary" aria-live="polite" :aria-busy="listing || pendingDay">
        <h3>{{selected ? periodLabel(selected)+' ' : ''}}접수 공시</h3>
        <span v-if="selected">{{portal?'DART 목록 ':'총 '}}{{ fmt((portal||savedApi)?view.count:count) }}건</span>
        <div class="pagination">
          <template v-if="last>1">
            <button v-if="last>3" :disabled="page===1||listing" @click="showDay(selected,1)" aria-label="첫 공시 페이지"><ChevronsLeft :size="15"/></button>
            <button :disabled="page===1||listing" @click="showDay(selected,page-1)" aria-label="이전 공시 페이지">‹</button>
            <span>{{page}} / {{last}}</span>
            <button :disabled="page===last||listing" @click="showDay(selected,page+1)" aria-label="다음 공시 페이지">›</button>
            <button v-if="last>3" :disabled="page===last||listing" @click="showDay(selected,last)" aria-label="마지막 공시 페이지"><ChevronsRight :size="15"/></button>
          </template>
        </div>
      </div>
      <p v-if="portal" class="partial" role="status">
        <a :href="sourceLink" target="_blank" rel="noopener noreferrer">DART 최근공시</a>
        {{clock.format(new Date(view.stamp))}} 확인분 · 접수일과 제목으로 지분 변동을 걸렀어요.
        <template v-if="!recovered[selected]">JOB초 {{fmt(count)}}건과 집계 시각·범위가 달라요.</template>
        <button v-if="!listError" :disabled="listing" @click="showDay(selected,1,true)">OpenDART 재조회</button>
      </p>
      <p v-else-if="savedApi" class="partial" role="status">
        OpenDART 저장본 · {{clock.format(new Date(view.stamp))}} 수집
        <template v-if="view.count!==count"> · JOB초 {{fmt(count)}}건과 확인 시각이 달라요.</template>
        <button v-if="!listError" :disabled="listing" @click="showDay(selected,1,true)">최신 목록 확인</button>
      </p>
      <p v-else-if="preview" class="partial" role="status">
        {{view.stamp}} 기준 {{pageRows.length}}건만 확인할 수 있어요.
        <button v-if="!listError" :disabled="listing" @click="showDay(selected,1,true)">전체 목록 다시 확인</button>
      </p>
      <div v-if="listing && !pageRows.length" class="list-status" role="status">공시 목록을 확인하고 있습니다.</div>
      <div class="market-list" :aria-busy="listing || pendingDay">
        <p v-if="listError" class="partial" role="status">
          {{pageRows.length ? (listError===page||portal||preview||savedApi?'목록을 갱신하지 못해 기존 내용을 유지합니다.':listError+'페이지를 불러오지 못해 '+page+'페이지를 유지합니다.') : '목록을 불러오지 못했습니다.'}}
          <button @click="showDay(selected,listError,true)">다시 시도</button>
          <button v-if="listError>1" @click="showDay(selected,1,true)">처음부터 갱신</button>
        </p>
        <p v-if="unavailable" role="status">{{unavailable}}</p>
        <div class="market-row" v-for="r in pageRows" :key="r.rceptNo">
          <button type="button" :aria-busy="opening===r.rceptNo" :aria-label="r.companyName+' 기업 보기'"
            :title="r.companyName+' · '+r.corpCode+' 기업 보기'" @click="showCompany(r)">
            <span v-company-scroll class="company-clip"><span class="company-name">{{ r.companyName }}</span></span>
          </button>
          <a :href="r.sourceUrl" target="_blank" rel="noopener noreferrer" :aria-label="r.companyName+' '+r.title+' DART 원문 새 창으로 열기'">
            <span>{{r.title}}</span><ArrowUpRight :size="17"/>
          </a>
        </div>
        <LoadingSkeleton v-if="loadingRows" kind="rows" :rows="loadingRows"/>
        <p v-if="selected && !count && !listing">이날 표시할 공시가 없습니다. <a v-if="recovered[selected]" :href="sourceLink" target="_blank" rel="noopener noreferrer">DART 공개 목록 확인</a></p>
        <p v-else-if="(listError && !pageRows.length) || preview" class="partial">
          <a :href="sourceLink" target="_blank" rel="noopener noreferrer">DART에서 이 날짜의 전체 목록 보기 ↗</a>
        </p>
      </div>
    </template>
  </BaseCard>
  <footer>출처 · 금융감독원 OpenDART{{restored.length || portal?' 및 DART 최근공시':''}}</footer>
</template>

<style scoped>
.market{padding:var(--card-pad) var(--card-pad) 9px}
.market-head,.legend-line,.legend-line div,.summary{display:flex;align-items:center;gap:12px}
.market-head strong{font-size:14px;color:var(--accent)}
.checked,.summary span,.legend-line,p{font-size:14px;color:var(--muted)}
.sources{display:flex;gap:3px 18px;flex-wrap:wrap}
.range{margin-top:6px;color:var(--muted);font-size:13px;font-variant-numeric:tabular-nums}
.scope{display:grid;grid-template-columns:1fr 1fr;background:var(--page);border:1px solid var(--line);border-radius:10px;position:relative;padding:3px;margin-left:auto;isolation:isolate}
.scope:before{content:'';position:absolute;left:3px;top:3px;bottom:3px;width:calc(50% - 3px);background:var(--panel);border-radius:7px;box-shadow:0 1px 4px #24384b25;z-index:-1;transition:transform var(--enter) var(--ease-out)}
.scope.star:before{transform:translateX(100%)}
.scope button{font-weight:650;color:var(--muted);font-size:14px;padding:5px 12px}
.scope button[aria-pressed=true]{color:var(--ink)}

.reload,.pagination button{display:grid;place-items:center;width:30px;height:30px;border-radius:8px;color:var(--muted)}
.pagination{display:flex;align-items:center;min-height:30px;margin-left:auto;gap:6px;font-variant-numeric:tabular-nums}
.pagination button{font-size:22px;line-height:1}
.pagination span{white-space:nowrap}
@media(max-width:520px){.pagination{flex:1 0 100%;justify-content:flex-end;gap:3px}}
.pagination button:disabled{opacity:.45}
.reload:hover,.pagination button:not(:disabled):hover{background:var(--page);color:var(--accent)}
.summary{position:relative;border-top:1px solid var(--line);margin:18px calc(-1 * var(--card-pad)) 0;padding:17px var(--card-pad);gap:9px}
.summary h3{font-size:17px;line-height:30px}
.summary[aria-busy=true]::after{content:'';position:absolute;inset:auto 0 0;height:2px;background:var(--accent);animation:page-wait 1.2s ease-in-out .16s infinite backwards}
@keyframes page-wait{0%,100%{opacity:0}50%{opacity:.85}}
@media(prefers-reduced-motion:reduce){.summary[aria-busy=true]::after{animation:none}}
.market-list{--row-height:51px;display:flow-root;min-height:calc(10 * var(--row-height))}
.market-row{display:grid;min-height:var(--row-height);grid-template-columns:minmax(140px,22%) minmax(0,1fr);gap:18px;border-top:1px solid var(--line);overflow-wrap:anywhere}
.list-status{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%);white-space:nowrap}
.market-row button,.market-row a{display:flex;gap:9px;align-items:center;min-height:50px;padding:11px 22px 11px 0;text-align:left;text-decoration:none;color:inherit}
.market-row button{font-weight:650;width:fit-content;max-width:100%;min-width:0}
.company-clip{min-width:0;overflow:hidden;white-space:nowrap}
.company-name{display:block;overflow:hidden;text-overflow:ellipsis}
@media(prefers-reduced-motion:no-preference){
  .company-name{width:max-content;animation:company-pan var(--name-duration) linear infinite alternate}
  .market-row button:is(:hover,:focus-visible) .company-name{animation-play-state:paused}
  @keyframes company-pan{
    0%,15%{transform:translateX(0)}
    85%,100%{transform:translateX(var(--name-shift))}
  }
}
.market-row button[aria-busy=true]{cursor:progress;opacity:.65}
.partial a{color:inherit;text-underline-offset:3px}
.market-row svg{color:var(--muted);margin-left:auto;flex:none}
.market-row :is(button,a):is(:hover,:focus-visible),.market-row a:is(:hover,:focus-visible) svg,p button{color:var(--accent)}
.market-row :is(button,a):is(:hover,:focus-visible){text-decoration:underline;text-underline-offset:4px}
.market-row a:hover svg{transform:translate(2px,-2px)}
p{margin:18px 0 23px;line-height:1.7}
p button{font-weight:650}
.partial{margin:9px 0 12px;font-size:13px}
.partial button{margin-left:6px}
@media(max-width:940px){.timeline{grid-template-columns:repeat(14,minmax(0,1fr));row-gap:12px}.timeline i{height:28px}}
@media(max-width:640px){
  .market{padding-bottom:4px}.summary{padding-block:15px;margin-top:14px}.summary span{font-size:12px}
  .market-head{gap:3px 8px;flex-wrap:wrap}.market-head h2{font-size:17px}.market-head strong{font-size:12px}
  .scope{order:4;flex-basis:100%;margin-top:7px}.scope button{min-height:33px;font-size:13px}
  .reload{margin-left:auto}.range{font-size:12px}.summary{flex-wrap:wrap}.summary h3{font-size:15px}
  .market-row{grid-template-columns:1fr;gap:0;font-size:14px;padding:4px 0}
  .market-list{--row-height:81px}
  .market-row button,.market-row a{padding:6px 0;min-height:36px}.market-row button{color:var(--accent)}
}
</style>
