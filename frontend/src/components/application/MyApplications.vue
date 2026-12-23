<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, useId, watch } from 'vue'
import { applicationTime } from '../../domain/company/updates.js'
import { ArrowRight, ChevronLeft, ChevronRight, FolderOpen, PencilLine, X } from 'lucide-vue-next'

const props = defineProps({ library: { type: Object, required: true }, embedded: Boolean, disabled: Boolean })
const emit = defineEmits(['close', 'open'])
const dialog = ref(null), content = ref(null)
const titleId = useId()
const records = shallowRef(null)
const page = computed(() => records.value?.page ?? 0)
const pages = computed(() => Math.ceil((records.value?.totalElements ?? 0) / (records.value?.size || 20)))
const selected = ref({})
const busy = ref(false), error = ref(''), retryPage = ref(0)
let request

function selectedGuide(row) {
  return row.guides?.find(guide => guide.guideId === selected.value[row.applicationId])
}

async function load(index) {
  request?.abort()
  const controller = request = new AbortController()
  busy.value = true
  error.value = ''
  retryPage.value = index
  try {
    const data = await props.library.listApplications(index, controller.signal)
    if (controller.signal.aborted) return
    // A deletion in another tab can remove the last page between requests.
    if (index > 0 && !data.items.length && data.totalElements <= index * (data.size || 20)) {
      return load(Math.max(0, Math.ceil(data.totalElements / (data.size || 20)) - 1))
    }
    if (!data.items.length && data.totalElements > 0) throw new Error('Missing application records')
    const changingPage = records.value && page.value !== data.page
    records.value = data
    selected.value = Object.fromEntries(data.items.map(row =>
      [row.applicationId, row.latestGuideId ?? row.guides?.[0]?.guideId ?? null]))
    await nextTick()
    if (controller.signal.aborted) return
    if (props.embedded && changingPage) dialog.value?.scrollIntoView({ block: 'start' })
    else if (content.value) content.value.scrollTop = 0
  } catch (err) {
    if (!controller.signal.aborted) error.value = err.status === 401
      ? '로그인 시간이 지났어요. 다시 로그인해 주세요.'
      : '지원 목록을 불러오지 못했어요.'
  } finally {
    if (!controller.signal.aborted) busy.value = false
  }
}

onMounted(() => { if (!props.embedded) dialog.value.showModal(); load(0) })
watch(() => props.library, () => { records.value = null; load(0) })
onBeforeUnmount(() => { request?.abort(); if (!props.embedded) dialog.value.close() })
</script>

<template>
  <component :is="embedded ? 'section' : 'dialog'" ref="dialog" :class="{ embedded }"
    :aria-label="embedded ? '지원 이력' : undefined" :aria-labelledby="embedded ? undefined : titleId" @click.self="!embedded && emit('close')" @cancel.prevent="!embedded && emit('close')">
    <div class="sheet">
      <div v-if="!embedded || records?.totalElements" class="heading">
        <h2 v-if="!embedded" :id="titleId">내 지원 가이드</h2>
        <span v-if="records">총 {{ records.totalElements }}건 · 최근 수정순</span>
        <button v-if="!embedded" type="button" aria-label="닫기" @click="emit('close')"><X :size="20" /></button>
      </div>
      <div v-if="error" class="feedback" role="alert">
        {{ error }}
        <button type="button" @click="load(retryPage)">다시 시도</button>
      </div>
      <div ref="content" class="content" :aria-busy="busy">
        <p v-if="busy && !records" class="empty" role="status">저장한 지원을 불러오고 있어요.</p>
        <div v-else-if="records && !records.items.length" class="empty">
          <FolderOpen :size="30" aria-hidden="true" />
          <strong>아직 저장한 지원이 없어요.</strong>
          <p>기업 화면에서 ‘지원 준비’를 누르고 관심 있는 직무를 저장해 보세요.</p>
        </div>
        <article v-for="row in records?.items" :key="row.applicationId" :aria-labelledby="titleId + '-role-' + row.applicationId">
          <div class="title">
            <h3 :id="titleId + '-role-' + row.applicationId"><span>{{ row.companyName }}</span> {{ row.roleName }}</h3>
            <time v-if="row.updatedAt" :datetime="row.updatedAt">{{ applicationTime(row.updatedAt) }}</time>
          </div>
          <template v-if="row.postingText">
            <p class="posting">{{ row.postingText.slice(0, 100) }}{{ row.postingText.length > 100 ? '…' : '' }}</p>
            <details v-if="row.postingText.length > 100">
              <summary>공고 전문 <span>보기</span></summary>
              <p class="full" tabindex="0">{{ row.postingText }}</p>
            </details>
          </template>
          <p v-else class="posting">공고 없이 직무 기준으로 준비 중</p>
          <div class="bottom">
            <div class="metadata">
              <p>공시 {{ row.disclosures?.length ?? 0 }}건 · PDF {{ row.documents?.length ?? 0 }}개 · 가이드 {{ row.guides?.length ?? 0 }}건</p>
              <select v-if="row.guides?.length > 1" v-model="selected[row.applicationId]"
                :aria-label="row.companyName + ' ' + row.roleName + ' 저장된 분석 선택'">
                <option v-for="(guide, i) in row.guides" :key="guide.guideId" :value="guide.guideId">
                  {{ i === 0 ? '최신 · ' : '' }}{{ row.guides.length - i }}차 분석 · {{ applicationTime(guide.createdAt) }}
                </option>
              </select>
              <p v-if="selectedGuide(row)?.changeReasons?.length" class="changed">분석 후 지원 정보가 변경됐어요.</p>
            </div>
            <div class="actions">
              <button type="button" class="btn" :disabled="busy || disabled" @click="emit('open', row, null)">
                <PencilLine :size="15" aria-hidden="true" />{{ selected[row.applicationId] ? '지원 수정' : '지원 준비' }}
              </button>
              <button v-if="selected[row.applicationId]" type="button" class="btn primary" :disabled="busy || disabled"
                @click="emit('open', row, selected[row.applicationId])">
                저장된 분석 보기 <ArrowRight :size="16" aria-hidden="true" />
              </button>
            </div>
          </div>
        </article>
      </div>
      <nav v-if="pages > 1" aria-label="지원 목록 페이지">
        <button type="button" aria-label="이전 페이지" :disabled="busy || !page" @click="load(page - 1)">
          <ChevronLeft :size="18" />
        </button>
        <span role="status">{{ busy ? '불러오는 중…' : (page + 1) + ' / ' + pages }}</span>
        <button type="button" aria-label="다음 페이지" :disabled="busy || page + 1 >= pages" @click="load(page + 1)">
          <ChevronRight :size="18" />
        </button>
      </nav>
    </div>
  </component>
</template>

<style scoped>
dialog {
  width:min(730px, calc(100% - 28px)); max-width:none; max-height:none; padding:0;
  margin:auto; background:var(--panel); color:var(--ink); border:1px solid var(--line);
  border-radius:18px; box-shadow:0 24px 72px rgb(0 0 0 / 20%);
}
dialog::backdrop { background:rgb(15 30 24 / 38%); backdrop-filter:blur(3px); }
.sheet { --pad:24px; display:flex; flex-direction:column; max-height:min(82dvh, 840px); }
.embedded { min-width:0; scroll-margin-top:84px; }
.embedded .sheet { max-height:none; }
.embedded .heading { padding:18px var(--pad) 0; border:0; }
.embedded .content { overflow:visible; }
.heading,.title,.bottom,.actions,.feedback,nav { display:flex; align-items:center; gap:10px; }
.heading { border-bottom:1px solid var(--line); padding:14px var(--pad); }
.heading span,time,.metadata,nav { font-size:13px; color:var(--muted); }
.heading button,nav button { display:grid; place-items:center; width:36px; height:36px; border-radius:8px; }
.heading button { margin-left:auto; color:var(--muted); }
.heading button:hover,nav button:not(:disabled):hover { background:var(--page); color:var(--ink); }
button:disabled { opacity:.5; }
.content { padding-inline:var(--pad); overflow-y:auto; overscroll-behavior:contain; overflow-wrap:anywhere; }
.feedback { justify-content:center; padding:18px var(--pad); flex-wrap:wrap; font-size:14px; }
.feedback button,summary { color:var(--accent); cursor:pointer; font-weight:650; }
.empty { padding:60px 0; text-align:center; color:var(--muted); font-size:14px; text-wrap:balance; }
.empty svg { color:var(--accent); }
.empty strong { display:block; margin:12px 0 4px; color:var(--ink); font-size:17px; }
article { padding:21px 0; }
article + article { border-top:1px solid var(--line); }
.title,.bottom { justify-content:space-between; flex-wrap:wrap; }
h3 { font-size:17px; line-height:1.45; letter-spacing:-.03em; }
h3 span { color:var(--accent); margin-right:6px; }
time,nav { font-variant-numeric:tabular-nums; }
.posting { font-size:14px; margin-top:6px; color:var(--muted); line-height:1.6; white-space:normal; }
summary { width:fit-content; margin-top:4px; font-size:13px; }
.posting:has(+ details[open]),details[open] summary span { display:none; }
details[open] summary::after { content:'접기'; }
.full { padding:14px; background:var(--page); border-radius:10px; max-height:28dvh; overflow:auto;
  margin-top:8px; font-size:14px; line-height:1.65; white-space:pre-wrap; }
.bottom { margin-top:14px; }
select { margin-top:7px; color:var(--ink); background:var(--page); border:1px solid var(--line);
  padding:6px 8px; border-radius:7px; cursor:pointer; max-width:100%; }
.changed { margin-top:5px; color:var(--ink); }
.actions { gap:8px; flex-wrap:wrap; }
nav { justify-content:center; border-top:1px solid var(--line); padding:8px 0; }
nav span { min-width:64px; text-align:center; }
@media(max-width:620px) {
  .sheet { --pad:16px; max-height:calc(100dvh - 32px); }
  .heading { padding-block:10px; gap:7px; }
  h2 { font-size:17px; }
  .heading span { font-size:12px; }
  .title { align-items:flex-start; flex-direction:column; gap:3px; }
  article { padding:18px 0; }
  .actions,.metadata { width:100%; }
  .actions .btn { flex:1 0 auto; height:40px; font-size:13px; gap:5px; }
}
</style>
