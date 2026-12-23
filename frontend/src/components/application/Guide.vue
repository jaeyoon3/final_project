<script setup>
import { computed, watch, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ArrowLeft, ArrowRight, FolderOpen, X } from 'lucide-vue-next'
import { applicationTime } from '../../domain/company/updates.js'
import { useGuideDraft } from '../../composables/useGuideDraft.js'
import { useGuideHistory } from '../../composables/useGuideHistory.js'
import { useGuideSubmission } from '../../composables/useGuideSubmission.js'
import GuidePage from '../../pages/GuidePage.vue'
import GuideLoading from '../guide/GuideLoading.vue'
import FocusPanel from './FocusPanel.vue'
import ApplicationEvidence from './ApplicationEvidence.vue'
import ApplicationFiles from './ApplicationFiles.vue'
import PracticeGuide from './PracticeGuide.vue'

const props = defineProps({
  opening:Object, comparison:Object, interpretation:Array, rows:{type:Array,default:()=>[]}, initial:Object,
  name:String, companyId:[Number,String], year:Number, library:Object, loading:Boolean,
})
const emit = defineEmits(['close','page','company','list','view'])
const life = new AbortController()
const panel = ref(null), content = ref(null), roleInput = ref(null), postingInput = ref(null)
const files = ref(null), picker = ref(null), result = ref(null), openingGuide = ref(!!props.opening?.guideId)

const draft = useGuideDraft(props)
const { role, posting, evidence, documents, previous, generation, chosenId, chosen, options, references,
  focus, evidenceYear, readyAnalysis, error, notice, reading, saving, restoring, locked } = draft
const { history, historyError, documentWarning, loadHistory, restoreRecord, readResult } =
  useGuideHistory(props, draft, { signal:life.signal, files, changeView })
const { analyzing, submit } = useGuideSubmission(props, draft, {
  signal:life.signal, changeView, loadHistory, picker, files, roleInput, postingInput,
})
const fullView = computed(() => !!(analyzing.value || result.value?.ai))
function switchRecord(event) {
  const id = Number(event.target.value)
  event.target.value = String(previous.value?.applicationId || '')
  return restoreRecord(id)
}
function changeView(data) {
  result.value = data
  if (data?.ai) emit('view', data.ai.applicationId, data.ai.guideId)
  error.value = ''
  nextTick(() => {
    if (!content.value) return
    content.value.scrollTop = 0
    content.value.focus({ preventScroll:true })
  })
}
watch(fullView, show => {
  emit('page', show)
  if (show) panel.value?.close()
  else if (!life.signal.aborted) panel.value?.showModal()
}, { flush:'post' })

onMounted(async () => {
  const opening = props.opening
  if (!opening?.guideId) {
    loadHistory()
    panel.value.showModal()
  } else emit('page', true)
  if (!opening) return
  await restoreRecord(Number(opening.applicationId), opening.guideId)
  if (life.signal.aborted) return
  openingGuide.value = false
  if (opening.guideId && !fullView.value) {
    emit('list', error.value || '분석을 열지 못했어요. 다시 시도해 주세요.')
  } else if (!panel.value.open && !fullView.value) panel.value.showModal()
})
onBeforeUnmount(() => {
  life.abort()
  panel.value.close()
})
</script>

<template>
  <GuideLoading v-if="openingGuide&&!fullView"/>
  <GuidePage v-if="fullView" :company="name" :role="role" :record="previous" :result="result" :pending="analyzing"
    :library="library" :loading="locked" :error="error||documentWarning" :read-only="!!documentWarning" :allow-retry="readyAnalysis" :document="chosen"
    @back="emit('company')" @list="emit('list',$event)" @edit="changeView(null);notice='';loadHistory()" @retry="submit(true,true)" @read="readResult"/>
  <dialog ref="panel" aria-labelledby="prepare-title" @cancel.prevent="emit('close')"
    @click.self="emit('close')" @keydown.stop>
    <div class="sheet">
      <div class="heading">
        <div>
          <strong>{{ name }}<template v-if="result"> · {{ role }}</template></strong>
          <h2 id="prepare-title">{{ result ? '내 지원 가이드' : '지원 준비' }}</h2>
        </div>
        <button class="icon" aria-label="닫기" @click="emit('close')"><X :size="20" /></button>
      </div>

      <slot name="session" />
      <div ref="content" class="content" tabindex="-1" aria-labelledby="prepare-title">
        <form v-show="!result" id="guide-form" novalidate autocomplete="off" @submit.prevent="submit(!library)"
          :inert="saving||restoring" @input="error=notice=''">
          <div v-if="library && history.length" class="record">
            <label for="saved-application"><FolderOpen :size="15"/>내 지원 불러오기</label>
            <select id="saved-application" :value="previous?.applicationId??''" :disabled="locked" @change="switchRecord">
              <option value="">새 지원 작성</option>
              <option v-for="row of history" :key="row.applicationId" :value="row.applicationId">
                {{row.roleName}} · {{applicationTime(row.updatedAt)}} · {{String(row.applicationId).slice(-4)}}
              </option>
            </select>
          </div>
          <p v-if="historyError" role="alert">{{historyError}} <button type="button" @click="loadHistory">다시 확인</button></p>
          <div>
            <label for="role">지원 직무</label>
            <input id="role" ref="roleInput" v-model.trim="role" maxlength="100" required placeholder="예) IT 백엔드" />
          </div>
          <ApplicationEvidence :key="generation" ref="picker" v-model="evidence" :rows="options" :initial="initial"
            :comparison="comparison" :saved-interpretation="interpretation" :year="evidenceYear" :loading="loading">
            <FocusPanel v-if="focus" :focus="focus"/>
          </ApplicationEvidence>
          <ApplicationFiles ref="files" v-model="documents" v-model:primary-id="chosenId"
            :library="library" :disabled="saving||restoring" @busy="reading=$event"/>
          <div class="posting">
            <label for="posting">채용 공고 본문 <small>선택</small></label>
            <textarea id="posting" ref="postingInput" v-model="posting" maxlength="20000" rows="2"
              :placeholder="'주요 업무, 자격 요건, 우대 사항을 붙여 넣으세요.\n공고 본문 추가 시 가이드가 더 정확해집니다.'"></textarea>
          </div>
          <small v-if="!library">브라우저에서 만드는 연습용 가이드로 PDF를 외부에 전송하지 않아요.</small>
        </form>

        <PracticeGuide v-if="result&&!result.ai" :result="result" :name="name" :role="role"
          :references="references" :evidence="evidence"/>
      </div>

      <div class="actions">
        <p v-if="notice" class="notice" role="status">{{notice}}</p>
        <p v-if="error" class="warning" role="alert">{{error}}</p>
        <div v-if="!result" class="action-row">
          <button v-if="library" type="button" class="btn" :disabled="locked" @click="submit(false)">{{previous?'수정 저장':'지원 저장'}}</button>
          <button class="btn primary" type="button" :disabled="locked" @click="submit(true)">
            {{restoring?'지원 불러오는 중…':analyzing?'AI 분석 중…':saving?'지원 확인 중…':readyAnalysis?'저장된 분석 보기':library?'AI 분석':'연습 가이드 만들기'}} <ArrowRight :size="17"/>
          </button>
        </div>
        <button v-else class="btn" @click="changeView(null)"><ArrowLeft :size="17" /> 입력 수정</button>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog {
  margin: auto; padding: 0; width: min(690px, calc(100% - 28px)); max-width: none; max-height: none;
  color: var(--ink); background: var(--panel); border: 1px solid var(--line);
  border-radius: 18px; box-shadow: 0 24px 72px #10292030;
}
dialog::backdrop { background: rgb(15 30 24 / 38%); backdrop-filter: blur(3px); }
.sheet {
  --pad: 26px; display: flex; flex-direction: column; max-height: calc(100dvh - 44px);
  font-size: 14px; line-height: 1.55; word-break: keep-all; overflow-wrap: anywhere;
}
.heading { display: flex; align-items: center; gap: 8px; }
.heading { padding: 20px var(--pad) 16px; justify-content: space-between; border-bottom: 1px solid var(--line); }
.heading strong { color: var(--accent); font-size: 13px; font-weight: 630; }
.heading .icon, svg { flex: none; }
h2 { font-size: 22px; }
.content { --content-inset:20px; padding:var(--content-inset) var(--pad); overflow:auto; overscroll-behavior:contain; outline:none; }
form { display: grid; grid-template-columns: minmax(0, 1fr); gap: 17px; }
label { display: block; margin-bottom: 6px; font-weight: 650; }
small { color: var(--muted); font-size: 13px; font-weight: 420; }
label small { margin-left: 3px; }
#role, textarea, select {
  display: block; width: 100%; border: 1px solid var(--line); padding: 10px 12px;
  font: inherit; color: var(--ink); letter-spacing: inherit; background: var(--panel); border-radius: 9px;
}
.posting { container-type: inline-size; }
textarea { resize: vertical; min-height: 72px; white-space: pre-wrap; }
#role:focus, textarea:focus,select:focus {outline:2px solid var(--accent);outline-offset:2px}
.record {display:flex;align-items:center;flex-wrap:wrap;width:100%;border:0;gap:8px 16px;background:var(--page);padding:9px 13px;border-radius:10px}
.record label{display:flex;align-items:center;gap:6px;margin:0;color:var(--accent)}
.record select{width:0;flex:1 1 215px;font-size:13px;min-width:0}
.record svg {flex:none}
.action-row{display:flex;gap:10px}
.actions .action-row button:not(.primary){width:34%;min-width:86px}
.notice{margin-bottom:10px;color:var(--accent);font-weight:600;font-size:13px}
.actions { padding: 16px var(--pad) 20px; border-top: 1px solid var(--line); }
.actions .btn { width: 100%; height: 44px; font-size: 15px; font-weight: 630; }
.warning { margin-bottom: 12px; color: light-dark(#a52330, #ffbac0); }
@media (max-width: 540px) {
  .sheet { --pad: 17px; max-height: calc(100dvh - 28px); }
  .content { --content-inset:14px; }
  .heading, .actions { padding-block: 14px; }
  .actions .btn{font-size:13px;padding:0 7px}
  #role, textarea, select { font-size: 16px; }
  textarea::placeholder { font-size: 14px; }
}
@container (max-width: 306px) {
  textarea { min-height: calc(4lh + 22px); }
}
</style>
