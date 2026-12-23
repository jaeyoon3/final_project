<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import CompanyMark from './CompanyMark.vue'
import { ChevronDown, ChevronRight, LoaderCircle, Search, Star, X } from 'lucide-vue-next'
import { searchCompanies } from '../../api/api.js'
import { lookupCache, maySelect, searchDelay } from '../../domain/company/companyLookup.js'

const props = defineProps({
  samples: { type: Array, required: true },
  initialMode: { type: String, default: 'sample' },
  favorites: { type: Array, default: () => [] },
  onlyFavorites: Boolean,
})
const emit = defineEmits(['select', 'close'])

const dialog = ref(null)
const input = ref(null)
const list = ref(null)
const keyword = ref('')
const live = computed(() => !props.onlyFavorites && props.initialMode === 'api')
const currentFavorites = computed(() => props.favorites.filter(item => !item.mode || item.mode === props.initialMode))
const starred = computed(() => new Set(currentFavorites.value.map(item => item.companyId)))
const rows = ref([])
const nextCursor = ref(null)
const loading = ref(false)
const error = ref('')
const query = computed(() => keyword.value.trim())
const slow = ref(false)
let indicator
let timer
let request

const results = computed(() => {
  if (live.value) return rows.value
  const query = keyword.value.trim().toLowerCase()
  const companies = props.onlyFavorites ? currentFavorites.value : props.samples
  return companies.filter(company =>
    [company.name, company.code, company.corpCode].some(value => String(value ?? '').toLowerCase().includes(query)),
  )
})

function cancelSearch() {
  clearTimeout(timer)
  clearTimeout(indicator)
  slow.value = false
  request?.abort()
}

function applyPage(page, cursor) {
  rows.value = cursor ? [...rows.value, ...page.items] : page.items
  nextCursor.value = page.hasNext ? page.nextCursor : null
}

function beginLoading() {
  loading.value = true
  clearTimeout(indicator)
  indicator = setTimeout(() => { slow.value = true }, 150)
}

async function loadPage() {
  if (!live.value) return
  const controller = new AbortController()
  request = controller
  const key = query.value
  const cursor = nextCursor.value
  beginLoading()
  error.value = ''
  try {
    const page = await searchCompanies(key, cursor, controller.signal)
    if (controller.signal.aborted || query.value !== key) return
    if (!cursor) lookupCache.save(key, page)
    applyPage(page, cursor)
  } catch (err) {
    if (controller.signal.aborted) return
    if (err.field === 'cursor') {
      nextCursor.value = null
      error.value = '검색 결과를 이어서 불러올 수 없습니다. 다시 시도하면 처음부터 검색합니다.'
    } else {
      error.value = err.status === 400 ? '검색어를 확인해 주세요.' : '기업을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.'
    }
  } finally {
    if (!controller.signal.aborted) {
      clearTimeout(indicator)
      loading.value = slow.value = false
    }
  }
}

watch([live, query], () => {
  cancelSearch()
  rows.value = []
  nextCursor.value = null
  error.value = ''
  loading.value = live.value
  if (list.value) list.value.scrollTop = 0
  if (!live.value) return
  const hit = lookupCache.read(query.value)
  if (hit) {
    applyPage(hit, null)
    loading.value = false
    return
  }
  const delay = searchDelay(query.value)
  if (!delay) loadPage()
  else timer = setTimeout(loadPage, delay)
}, { immediate: true })

function firstResult(event) {
  if (!maySelect(event)) return
  if (event.key === 'ArrowDown') event.preventDefault()
  const first = list.value?.querySelector('.result-row')
  if (event.key === 'Enter') first?.click()
  else first?.focus()
}

function moveFocus(event, offset) {
  const buttons = [...list.value.querySelectorAll('button')]
  const index = buttons.indexOf(event.target) + offset
  if (index < 0) input.value.focus()
  else buttons[index]?.focus()
}

function details(company) {
  return [company.code || (company.corpCode && '고유번호 ' + company.corpCode), company.sector || company.address].filter(Boolean).join(' · ')
}

onMounted(() => dialog.value.showModal())
onBeforeUnmount(() => {
  cancelSearch()
  dialog.value.close()
})
</script>

<template>
  <dialog ref="dialog" aria-labelledby="search-title" @cancel.prevent="emit('close')" @click.self="emit('close')">
    <div class="sheet" :class="{directory: !onlyFavorites}">
      <div class="heading">
        <h2 id="search-title">{{ onlyFavorites ? '관심 기업' : '기업 검색' }}</h2>
        <button class="close" aria-label="닫기" @click="emit('close')"><X :size="20" /></button>
      </div>
      <div v-if="!onlyFavorites || currentFavorites.length" class="field">
        <Search :size="19" aria-hidden="true" />
        <!-- Track the displayed syllable during Korean IME composition, before blur. -->
        <input ref="input" :value="keyword" @input="keyword = $event.target.value" autofocus autocomplete="off" maxlength="200"
          :placeholder="live ? '기업명 또는 고유번호 8자리' : '기업명 또는 코드 검색'" aria-label="기업 검색어"
          @keydown.down="firstResult" @keydown.enter="firstResult" />
        <button v-if="keyword" aria-label="검색어 지우기" @click.prevent="keyword = ''; input.focus()">
          <X :size="16" />
        </button>
      </div>
      <p class="criteria" v-if="live">기업명순 · 같은 이름의 기업은 고유번호로 구분하세요.</p>
      <div ref="list" class="results" :aria-busy="loading"
        @keydown.down.prevent="moveFocus($event, 1)" @keydown.up.prevent="moveFocus($event, -1)">
        <button v-for="company in results" :key="company.companyId" class="result-row"
          @mousedown.left.prevent @click="emit('select', company, initialMode)">
          <CompanyMark :company="company" small/>
          <span class="identity">
            <strong>{{ company.name }}</strong>
            <small v-if="details(company)">{{ details(company) }}</small>
          </span>
          <Star v-if="starred.has(company.companyId)" class="starred" aria-label="관심 기업" :size="16" fill="currentColor" />
          <ChevronRight :size="16" aria-hidden="true" />
        </button>
        <div role="status" aria-live="polite">
          <template v-if="loading">
            <p v-if="slow" class="status"><LoaderCircle class="spin" :size="18" /> 기업을 찾고 있어요.</p>
          </template>
          <div v-else-if="error" class="status">
            {{ error }}
            <button class="retry" @click="loadPage">다시 시도</button>
          </div>
          <p v-else-if="onlyFavorites && !currentFavorites.length" class="status empty">
            <Star :size="24" aria-hidden="true" />
            <strong>아직 등록한 관심 기업이 없습니다.</strong>
            기업명 옆의 별을 눌러 관심 기업을 추가해 보세요.
          </p>
          <p v-else-if="!results.length" class="status">일치하는 기업이 없습니다. 다른 이름으로 검색해 보세요.</p>
          <button v-else-if="nextCursor" class="more" @click="loadPage">더 보기 <ChevronDown :size="16" /></button>
        </div>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog {
  width: min(480px, calc(100% - 32px));
  max-width: none;
  max-height: none;
  margin: auto;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 18px;
  background: var(--panel);
  color: var(--ink);
  box-shadow: 0 24px 72px #10292030;
}
dialog::backdrop { background: rgb(15 30 24 / 38%); backdrop-filter: blur(3px); }
.sheet { display: flex; flex-direction: column; max-height: min(660px, 86dvh); padding: 20px 22px 10px; }
.directory { height: min(610px, 86dvh); }
.directory .results { flex: 1; min-height: 0; scrollbar-gutter: stable; }
.heading, .field, .result-row, .more, .status { display: flex; align-items: center; gap: 10px; }
.heading { justify-content: space-between; margin-bottom: 16px; }
h2 { margin: 0; font-size: 19px; letter-spacing: -.035em; }
button { border-radius: 8px; }
button:focus-visible { outline: 2px solid var(--accent); outline-offset: -2px; }
.close, .field button { display: grid; place-items: center; }
.close, .field button { width: 30px; height: 30px; color: var(--muted); }
.close:hover, .field button:hover, .result-row:hover, .more:hover { background: var(--page); }
.field { flex: none; height: 46px; padding: 0 8px 0 13px; border: 1px solid var(--line); border-radius: 10px; color: var(--muted); }
.field:focus-within { border-color: var(--accent); box-shadow: 0 0 0 3px var(--tint); }
input { min-width: 0; flex: 1; font: inherit; font-size: 15px; border: 0; padding: 0; outline: 0; background: transparent; color: var(--ink); }
input::placeholder { color: var(--muted); }
.results { overflow-y: auto; overscroll-behavior: contain; margin: 12px -6px 0; }
.result-row { width: 100%; text-align: left; padding: 11px 8px; color: var(--muted); }
.criteria { color: var(--muted); font-size: 13px; padding: 12px 0 0; }
.result-row { touch-action: manipulation; }
.results { overflow-anchor: none; }
.identity { min-width: 0; flex: 1; }
strong, small { display: block; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
strong { font-size: 15px; font-weight: 600; color: var(--ink); }
small { font-size: 13px; font-variant-numeric: tabular-nums; margin-top: 3px; }
.starred { flex: none; color: #e9ab21; }
.empty { flex-direction: column; word-break: keep-all; }
.more, .status { justify-content: center; text-align: center; font-size: 14px; line-height: 1.6; }
.more, .retry { font-weight: 600; color: var(--accent); }
.more { width: 100%; padding: 10px; }
.status { flex-wrap: wrap; color: var(--muted); margin: 0; padding: 28px 12px; }
@media (prefers-reduced-motion: no-preference) {
  .spin { animation: spin 1s linear infinite; }
  @keyframes spin { to { transform: rotate(360deg); } }
}
@media (max-width: 520px) {
  .sheet { padding: 14px 16px 8px; max-height: calc(100dvh - 40px); }
  .heading { margin-bottom: 12px; }
  .close { width: 36px; height: 36px; }
  input { font-size: 16px; }
}
</style>
