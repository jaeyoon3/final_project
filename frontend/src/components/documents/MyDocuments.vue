<script setup>
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { Download, FileText, FolderOpen, LockKeyhole, Pencil, Plus, RefreshCw, Search, Trash2, X } from 'lucide-vue-next'
import { applicationTime } from '../../domain/company/updates.js'
import { findExistingPdf } from '../../domain/application/applicationFiles.js'
import { extractPages } from '../../domain/documents/portfolio.js'
import DocumentPreview from './DocumentPreview.vue'

const props = defineProps({ library: { type:Object, required:true }, disabled:Boolean })
const rows = shallowRef(null)
const preview = shallowRef(null)
const picker = ref(null), search = ref(''), draft = ref('')
const editor = ref(null), status = ref(''), notice = ref(''), error = ref('')
const busy = computed(() => Boolean(status.value) || props.disabled)
const filtered = computed(() => {
  const query = search.value.trim().normalize('NFC').toLowerCase()
  return (rows.value ?? []).filter(d => d.fileName.normalize('NFC').toLowerCase().includes(query))
})
let task, returnFocus
function cancel() {
  task?.abort()
  task = null
  preview.value = editor.value = null
  returnFocus = null
}
onBeforeUnmount(cancel)
watch(() => props.library, () => {
  cancel()
  rows.value = null
  status.value = search.value = ''
  refresh()
}, { immediate:true, flush:'sync' })

async function run(message, work) {
  if (task) return
  const request = task = new AbortController()
  const signal = request.signal
  const timeout = setTimeout(() => request.abort(), 45000)
  error.value = notice.value = ''
  status.value = message
  try {
    await work(signal)
  } catch (err) {
    if (request !== task) return
    error.value = signal.aborted ? '응답이 늦어지고 있어요. 새로고침해 문서를 확인해 주세요.'
      : err.name === 'TypeError' ? '서버와 연결되지 않았어요. 다시 시도해 주세요.'
      : err.message || '문서를 처리하지 못했어요.'
    if ([404,409].includes(err.status)) {
      editor.value = null
      try { await load(signal) } catch { /* Keep the original error and allow a manual refresh. */ }
    }
  } finally {
    clearTimeout(timeout)
    if (request === task) {
      task = null
      status.value = ''
    }
  }
}

async function load(signal) {
  const list = await props.library.listDocuments(signal)
  signal.throwIfAborted()
  rows.value = list
}
function refresh() {
  editor.value = null
  return run('문서 목록을 불러오고 있어요.', load)
}
async function add(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || busy.value) return
  editor.value = null
  await run('PDF를 확인하고 있어요.', async signal => {
    await extractPages(file)
    signal.throwIfAborted()
    if (!rows.value) await load(signal)
    const existing = await findExistingPdf(file, rows.value, props.library, signal)
    signal.throwIfAborted()
    search.value = ''
    if (existing) {
      notice.value = '같은 이름과 내용의 PDF가 이미 저장되어 있어요.'
      return
    }
    status.value = 'PDF를 저장하고 있어요.'
    const added = await props.library.uploadDocument(file, signal)
    signal.throwIfAborted()
    rows.value = [added, ...rows.value.filter(d => d.documentId !== added.documentId)]
    notice.value = 'PDF를 저장했어요. 지원 준비에서 바로 선택할 수 있어요.'
    await load(signal)
  })
}

function download(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function open(doc, save = false) {
  run(save ? '원본을 내려받고 있어요.' : 'PDF를 여는 중이에요.', async signal => {
    const blob = await props.library.readDocument(doc.documentId, signal)
    signal.throwIfAborted()
    if (save) download(blob, doc.fileName)
    else preview.value = { ...doc, blob }
  })
}

async function edit(doc, action, event) {
  returnFocus = event.currentTarget
  error.value = notice.value = ''
  draft.value = doc.fileName.replace(/\.pdf$/i, '')
  editor.value = { id:doc.documentId, action }
  const row = returnFocus.closest('li')
  await nextTick()
  const field = row?.querySelector('form input')
  if (field) { field.focus(); field.select() }
  else row?.querySelector('form button')?.focus()
}
async function closeEditor() {
  editor.value = null
  error.value = ''
  await nextTick()
  returnFocus?.focus({ preventScroll:true })
  returnFocus = null
}

async function save(doc) {
  if (busy.value || editor.value?.id !== doc.documentId) return
  if (editor.value.action === 'delete') {
    if (doc.applicationCount > 0) return
    await run('문서를 삭제하고 있어요.', async signal => {
      await props.library.deleteDocument(doc.documentId, signal)
      signal.throwIfAborted()
      rows.value = rows.value.filter(d => d.documentId !== doc.documentId)
      if (!rows.value.length) search.value = ''
      editor.value = null
      notice.value = '문서를 삭제했어요.'
    })
    return
  }
  const base = draft.value.trim().replace(/\.pdf$/i, '').trim()
  if (!base || /^[.]+$/.test(base) || /[\\/:*?"<>|\u0000-\u001f]/.test(base) || base.length > 251) {
    error.value = '이름은 1~251자로 입력해 주세요. 경로와 파일 특수문자는 사용할 수 없어요.'
    return
  }
  const fileName = base + '.pdf'
  if (fileName === doc.fileName) return closeEditor()
  await run('이름을 변경하고 있어요.', async signal => {
    const updated = await props.library.renameDocument(doc.documentId, fileName, signal)
    signal.throwIfAborted()
    rows.value = rows.value.map(row => row.documentId === doc.documentId ? { ...row, ...updated } : row)
    search.value = ''
    editor.value = null
    notice.value = '문서 이름을 변경했어요.'
  })
  if (!editor.value && !error.value) await closeEditor()
}
</script>

<template>
  <section class="documents" aria-label="저장한 문서" :aria-busy="!!status">
    <div class="tools">
      <strong>저장한 PDF <span v-if="rows">{{ rows.length }}</span></strong>
      <button type="button" class="icon" aria-label="문서 목록 새로고침" title="새로고침"
        :disabled="busy || !!editor" @click="refresh"><RefreshCw :size="16"/></button>
      <input hidden type="file" ref="picker" accept="application/pdf,.pdf" @change="add">
      <button type="button" class="btn primary add" :disabled="busy || !!editor" @click="picker.click()">
        <Plus :size="17"/>PDF 추가
      </button>
    </div>
    <p class="hint">글자를 선택할 수 있는 PDF · 파일당 최대 10MB, 20쪽</p>
    <label v-if="rows?.length" class="search-doc">
      <Search :size="16"/><input type="search" aria-label="문서 이름 검색" placeholder="문서 이름으로 검색"
        v-model="search" :disabled="busy || !!editor">
    </label>
    <p v-if="status || notice" role="status">{{ status || notice }}</p>
    <div v-if="error && !editor" class="feedback" role="alert">
      {{ error }} <button type="button" :disabled="busy" @click="refresh">새로고침</button>
    </div>
    <div v-if="rows && !rows.length" class="empty">
      <FolderOpen :size="33" aria-hidden="true"/>
      <strong>아직 저장한 문서가 없어요.</strong>
      <p>자기소개서나 포트폴리오를 추가하면 여러 지원에 다시 쓸 수 있어요.</p>
    </div>
    <div v-else-if="rows && !filtered.length" class="empty">
      <p>일치하는 문서가 없어요.</p>
      <button type="button" @click="search = ''">전체 문서 보기</button>
    </div>
    <ul v-else-if="rows">
      <li v-for="doc in filtered" :key="doc.documentId">
        <div class="doc-row">
          <button type="button" class="file" :disabled="busy || !!editor"
            :aria-label="doc.fileName + ' 미리보기'" :title="doc.fileName + ' 미리보기'" @click="open(doc)">
            <span class="file-icon"><FileText :size="21" aria-hidden="true"/></span>
            <span class="info">
              <strong>{{ doc.fileName }}</strong>
              <span class="meta">
                <time v-if="applicationTime(doc.createdAt)" :datetime="doc.createdAt">{{ applicationTime(doc.createdAt) }}</time>
                <span v-if="doc.applicationCount" class="linked"><LockKeyhole :size="12"/>지원 {{ doc.applicationCount }}건에 사용</span>
                <span v-else-if="doc.applicationCount === 0">미사용</span>
              </span>
            </span>
          </button>
          <div class="actions">
            <button type="button" class="icon" title="다운로드" :aria-label="doc.fileName + ' 다운로드'"
              :disabled="busy || !!editor" @click="open(doc, true)"><Download :size="17"/></button>
            <button type="button" class="icon" title="이름 변경" :aria-label="doc.fileName + ' 이름 변경'"
              :disabled="busy || !!editor" @click="edit(doc, 'rename', $event)"><Pencil :size="16"/></button>
            <button type="button" class="icon trash" :title="doc.applicationCount ? '지원에 사용한 문서는 삭제할 수 없어요.' : '삭제'"
              :aria-label="doc.fileName + (doc.applicationCount ? ' 지원에 사용 중이라 삭제 불가' : ' 삭제')"
              :disabled="busy || !!editor || doc.applicationCount > 0" @click="edit(doc, 'delete', $event)"><Trash2 :size="17"/></button>
          </div>
        </div>
        <form v-if="editor?.id === doc.documentId" @submit.prevent="save(doc)" @keydown.stop
          @keydown.esc.prevent="!busy && closeEditor()">
          <label v-if="editor.action === 'rename'" class="filename">
            <input v-model="draft" aria-label="새 문서 이름" autocomplete="off" :disabled="busy" maxlength="255" @input="error = ''">
            <span>.pdf</span>
          </label>
          <p v-else class="delete-question"><strong>{{ doc.fileName }}</strong> 파일을 삭제할까요? 삭제한 PDF는 복구할 수 없어요.</p>
          <p v-if="error" role="alert">{{ error }}</p>
          <div class="confirm">
            <button type="button" class="btn" :disabled="busy" @click="closeEditor"><X :size="15"/>취소</button>
            <button class="btn" :class="editor.action === 'delete' ? 'remove' : 'primary'" :disabled="busy">
              {{ editor.action === 'delete' ? '문서 삭제' : '이름 저장' }}
            </button>
          </div>
        </form>
      </li>
    </ul>
    <DocumentPreview v-if="preview" :key="preview.documentId" :file="preview.blob" :file-name="preview.fileName"
      @download="download(preview.blob, preview.fileName)" @close="preview = null"/>
  </section>
</template>

<style scoped>
.documents { padding:20px 24px 8px; --danger:light-dark(#b42318,#ffaaa3); }
.tools,.add,.doc-row,.actions,.file,.meta,.linked,.search-doc,.filename,.confirm { display:flex; align-items:center; gap:8px; }
.tools strong { font-size:17px; }
.tools strong span,.empty svg,.linked,.feedback button,.empty button { color:var(--accent); }
.tools .add { margin-left:auto; }
.hint,.meta,.empty,.icon,.search-doc,.filename { color:var(--muted); }
.hint,.meta,[role=status],[role=alert] { font-size:13px; }
.hint { margin:5px 0 16px; }
.search-doc,.filename { background:var(--page); padding:0 12px; border:1px solid var(--line); border-radius:9px; }
.search-doc:focus-within,.filename:focus-within { border-color:var(--accent); }
.search-doc input,.filename input { min-width:0; width:100%; height:38px; font-size:14px; background:transparent; border:0; outline:none; color:var(--ink); }
[role=status],[role=alert] { margin:12px 0; }
[role=status] { color:var(--accent); }
[role=alert],.trash:not(:disabled):hover { color:var(--danger); }
.feedback button,.empty button { font-weight:650; margin-left:4px; }
.empty { padding:38px 8px 50px; text-align:center; text-wrap:balance; font-size:14px; }
.empty strong { display:block; font-size:17px; color:var(--ink); margin:10px 0 5px; }
.empty button { margin-top:10px; }
ul { padding:0; margin:10px 0 0; list-style:none; }
li + li { border-top:1px solid var(--line); }
.doc-row { padding:16px 0; justify-content:space-between; }
.file { min-width:0; gap:12px; text-align:left; }
.file-icon { display:grid; place-items:center; flex:none; width:38px; height:44px; color:var(--accent); background:var(--tint); border-radius:9px; }
.info { min-width:0; }
.info strong { display:block; font-size:15px; overflow-wrap:anywhere; }
.file:disabled { opacity:1; cursor:default; }
.file:not(:disabled):hover strong { color:var(--accent); text-decoration:underline; text-underline-offset:3px; }
.meta { flex-wrap:wrap; margin-top:5px; gap:4px 12px; font-variant-numeric:tabular-nums; }
.linked { gap:4px; font-weight:600; }
.actions { flex:none; gap:2px; }
.actions button { width:36px; height:36px; }
button:disabled { opacity:.45; }
form { font-size:14px; padding:14px; border-radius:10px; background:var(--page); margin-bottom:16px; }
.delete-question { overflow-wrap:anywhere; line-height:1.6; }
.filename { background:var(--panel); }
.confirm { gap:8px; justify-content:flex-end; margin-top:12px; }
.remove,.remove:not(:disabled):hover { background:#b42318; color:white; border-color:#b42318; }
@media(max-width:620px) {
  .documents { padding:16px 16px 6px; }
  .tools strong { font-size:15px; }
  .tools .add { padding:0 10px; font-size:13px; }
  .doc-row { flex-wrap:wrap; gap:6px; padding:14px 0 8px; }
  .file { width:100%; }
  .actions { margin-left:auto; }
  .actions button { width:40px; height:40px; }
  .search-doc input,.filename input { font-size:16px; }
}
</style>
