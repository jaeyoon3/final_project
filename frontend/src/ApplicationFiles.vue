<script setup>
import { computed, onBeforeUnmount, ref, useId, watch } from 'vue'
import { Download, LoaderCircle, LockKeyhole, Upload } from 'lucide-vue-next'
import { extractPages } from './portfolio.js'
import { findExistingPdf, loadStoredPdfs } from './applicationFiles.js'

const props = defineProps({ library:Object, disabled:Boolean })
const selected = defineModel({ type:Array, required:true })
const emit = defineEmits(['busy'])
const picker = ref(null)
const hintId = useId()
const stored = ref([])
const loading = ref(false)
const status = ref('')
const notice = ref('')
const warning = ref('')
const listError = ref(false)
const dragging = ref(false)
const blocked = computed(() => props.disabled || Boolean(status.value))
const full = computed(() => selected.value.length >= 3)
const documents = computed(() => props.library ? stored.value : selected.value)
const key = doc => doc.documentId ?? doc.fileName
const chosen = doc => selected.value.find(item => key(item) === key(doc))
let listing, operation

async function refresh() {
  if (!props.library) return
  listing?.abort()
  const task = listing = new AbortController()
  loading.value = true
  listError.value = false
  try {
    const rows = await props.library.listDocuments(task.signal)
    if (!task.signal.aborted) stored.value = rows
  } catch {
    if (!task.signal.aborted) listError.value = true
  } finally {
    if (listing === task) loading.value = false
  }
}

function clearRequests() {
  listing?.abort()
  operation?.abort()
  listing = operation = null
}

watch(() => props.library, (_, previous) => {
  clearRequests()
  loading.value = listError.value = dragging.value = false
  status.value = notice.value = warning.value = ''
  stored.value = []
  if (previous !== undefined) {
    selected.value = []
    emit('busy', false)
  }
  refresh()
}, { immediate:true, flush:'sync' })
onBeforeUnmount(clearRequests)

async function run(message, work, propagate = false) {
  if (operation) {
    if (propagate) throw new Error('문서 처리가 끝난 다음 다시 시도해 주세요.')
    return
  }
  const task = operation = new AbortController()
  status.value = message
  notice.value = warning.value = ''
  emit('busy', true)
  try {
    const docs = await work(task.signal)
    task.signal.throwIfAborted()
    selected.value = docs
    return docs
  } catch (error) {
    if (!task.signal.aborted) {
      warning.value = error.status === 404 ? '이 PDF를 찾지 못했어요. 보관함을 새로고침해 주세요.'
        : error.name === 'TypeError' ? 'PDF를 불러오지 못했어요. 연결 상태를 확인해 주세요.' : error.message
    }
    if (propagate) throw error
  } finally {
    if (operation === task) {
      operation = null
      status.value = ''
      emit('busy', false)
    }
  }
}

function restore(rows) {
  return run('지원 문서를 불러오고 있어요…', signal =>
    loadStoredPdfs(rows, props.library, signal, extractPages), true)
}

function toggle(doc, event) {
  // Check only after a successful read. On failure the previous selection stays visible.
  const active = chosen(doc)
  event.target.checked = Boolean(active)
  if (blocked.value) return
  warning.value = notice.value = ''
  if (active) {
    selected.value = selected.value.filter(item => key(item) !== key(doc))
  } else if (!full.value && props.library) {
    run('보관함에서 PDF를 읽고 있어요…', async signal => {
      const loaded = await loadStoredPdfs([doc], props.library, signal, extractPages)
      return [...selected.value, ...loaded]
    })
  }
}

function add(files) {
  dragging.value = false
  if (blocked.value || loading.value || !files?.length) return
  if (full.value || files.length !== 1) {
    warning.value = full.value ? '문서 3개가 선택되어 있어요. 한 개를 해제한 뒤 추가해 주세요.'
      : '한 번에 PDF 한 개씩 추가해 주세요.'
    return
  }
  const file = files[0]
  run('PDF를 읽고 있어요…', async signal => {
    const pages = await extractPages(file)
    signal.throwIfAborted()
    let row = { documentId:null, fileName:file.name }
    if (props.library) {
      const library = props.library
      const existing = await findExistingPdf(file, stored.value, library, signal)
      signal.throwIfAborted()
      if (existing) {
        row = existing
        notice.value = '이미 저장된 같은 PDF를 선택했어요.'
      } else {
        status.value = '내 보관함에 저장하고 있어요…'
        row = await library.uploadDocument(file, signal)
        signal.throwIfAborted()
        stored.value = [row, ...stored.value.filter(doc => key(doc) !== key(row))]
        notice.value = '내 보관함에 저장했어요. 다음 지원에서도 선택할 수 있어요.'
      }
    }
    return [...selected.value.filter(doc => key(doc) !== key(row)), { ...row, pages }]
  })
}

function focus() {
  picker.value?.focus()
}
defineExpose({ restore, focus })
</script>

<template>
  <fieldset class="pdfs" :aria-busy="Boolean(status || loading)">
    <legend>자기소개서 또는 포트폴리오 <span>{{ selected.length }} / 3개 선택</span></legend>
    <template v-if="library">
      <div class="library">
        <b>내 보관함</b>
        <button type="button" :disabled="loading || blocked" @click="refresh">새로고침</button>
      </div>
      <p v-if="loading" role="status">저장된 PDF를 확인하고 있어요…</p>
      <p v-else-if="listError" class="error" role="alert">보관함을 불러오지 못했어요. 새로고침해 주세요.</p>
      <p v-else-if="!stored.length">아직 저장한 PDF가 없어요.</p>
    </template>
    <div v-if="documents.length" class="choices">
      <label v-for="doc of documents" :key="key(doc)" :class="{ active:chosen(doc) }">
        <input type="checkbox" :checked="Boolean(chosen(doc))" :disabled="blocked || (full && !chosen(doc))"
          @change="toggle(doc,$event)" />
        <span>{{ doc.fileName }}</span>
        <small v-if="chosen(doc)">{{ chosen(doc).pages.length }}쪽</small>
      </label>
    </div>
    <p :id="hintId" class="privacy">
      <LockKeyhole :size="14" aria-hidden="true" />
      {{ library ? '새 PDF를 선택하면 내 계정의 서버 보관함에 저장됩니다. 선택을 해제해도 파일은 남아요.' : '이 화면에서는 PDF를 브라우저에서만 읽고 저장하지 않습니다.' }}
    </p>
    <div class="drop" :class="{ dragging }" @dragover.prevent="dragging = !blocked && !full"
      @dragleave="dragging = false" @drop.prevent="add($event.dataTransfer.files)">
      <input type="file" ref="picker" accept=".pdf,application/pdf" :aria-describedby="hintId"
        :aria-label="library ? '새 PDF 선택 및 저장' : '내 PDF 선택'"
        :disabled="blocked || full || loading" @change="add($event.target.files); $event.target.value = ''" />
      <LoaderCircle v-if="status" class="spinner" :size="19" aria-hidden="true" />
      <Upload v-else :size="19" aria-hidden="true" />
      <div>
        <b>{{ full ? '문서 3개를 모두 선택했어요' : dragging ? '여기에 PDF를 놓으세요' : 'PDF를 선택하거나 끌어다 놓으세요' }}</b>
        <p>텍스트 PDF · 한 번에 1개 · 최대 10MB, 20쪽</p>
      </div>
      <span v-if="!full" class="btn">{{ library ? '새 PDF 저장' : '내 PDF 선택' }}</span>
    </div>
    <p v-if="status || notice" role="status" class="notice">{{ status || notice }}</p>
    <p v-if="warning" role="alert" class="error">{{ warning }}</p>
    <div class="downloads">
      <span>연습용 PDF</span>
      <a href="./examples/cover-letter.pdf" download="커리어숲_모의자기소개서.pdf"><Download :size="14"/>자기소개서</a>
      <a href="./examples/portfolio.pdf" download="커리어숲_모의포트폴리오.pdf"><Download :size="14"/>포트폴리오</a>
    </div>
  </fieldset>
</template>

<style scoped>
.pdfs{margin:0;padding:0;border:0;min-width:0}
legend{padding:0;font-weight:650}
legend span{margin-left:6px;font-size:13px;color:var(--accent);font-weight:600;white-space:nowrap}
.library,.choices label,.privacy,.drop,.downloads,.downloads a{display:flex;align-items:center;gap:8px}
.library{justify-content:space-between;margin-top:8px;font-size:13px}
.library button,.downloads a,.notice{color:var(--accent);font-weight:600}
.library button,.downloads a{padding-block:5px}
p,small,.downloads{font-size:13px;color:var(--muted)}
.choices{max-height:165px;overflow-y:auto;border:1px solid var(--line);border-radius:10px;overscroll-behavior:contain}
.choices label{padding:9px 12px;min-height:42px;cursor:pointer}
.choices label + label{border-top:1px solid var(--line)}
.choices label:is(.active,:hover){background:var(--tint)}
.choices label:has(:disabled){cursor:default}
.choices input{accent-color:var(--accent);width:16px;height:16px;flex:none;margin:0}
.choices span{min-width:0;overflow-wrap:anywhere}
small{margin-left:auto;white-space:nowrap}
.privacy{align-items:flex-start;margin:9px 0 7px;gap:5px}
.privacy svg{margin-top:3px}
.drop{position:relative;border:1px dashed color-mix(in srgb,var(--accent) 55%,var(--line));padding:13px;border-radius:10px}
.drop svg,.drop .btn{flex:none;color:var(--accent)}
svg{flex:none}
.drop .btn{margin-left:auto;height:34px;font-size:13px;padding:0 10px}
.drop input{position:absolute;inset:0;opacity:0;width:100%;height:100%;margin:0;cursor:pointer}
.drop input:disabled{cursor:default}
.drop:is(:hover,.dragging){background:var(--tint)}
.drop:focus-within{outline:2px solid var(--accent);outline-offset:2px}
.error,.notice{margin-top:7px}
.error{color:light-dark(#a52330,#ffbac0)}
.downloads{margin-top:6px;flex-wrap:wrap;gap:3px 16px}
.downloads a{text-decoration:none;gap:3px}
.downloads a:hover{text-decoration:underline}
@media(prefers-reduced-motion:no-preference){.spinner{animation:spin 1s linear infinite}@keyframes spin{to{transform:rotate(360deg)}}}
@media(max-width:540px){.drop{padding:10px}.drop > svg,.drop .btn{display:none}.drop p{font-size:12px}}
</style>
