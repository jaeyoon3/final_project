<script setup>
import { nextTick, ref, watch } from 'vue'
import { Download, FileText, FolderOpen, LockKeyhole, Pencil, Plus, RefreshCw, Trash2 } from 'lucide-vue-next'
import { applicationTime } from '../../domain/company/updates.js'
import { downloadPdf } from '../../domain/application/applicationFiles.js'
import { useDocumentLibrary } from '../../composables/useDocumentLibrary.js'
import BaseButton from '../common/BaseButton.vue'
import LoadingSkeleton from '../common/LoadingSkeleton.vue'
import SearchField from '../common/SearchField.vue'
import DocumentEditor from './DocumentEditor.vue'
import DocumentPreview from './DocumentPreview.vue'

const props = defineProps({ library: { type:Object, required:true }, disabled:Boolean })
const { rows, search, filtered, status, notice, error, busy, preview, editor, run, refresh, add, open } =
  useDocumentLibrary(props)
const picker = ref(null)
let returnFocus
watch(() => props.library, () => { returnFocus = null }, { flush:'sync' })

function pickFile(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  add(file)
}
function edit(doc, action, event) {
  returnFocus = event.currentTarget
  error.value = notice.value = ''
  editor.value = { id:doc.documentId, action }
}
async function closeEditor() {
  editor.value = null
  error.value = ''
  await nextTick()
  returnFocus?.focus({ preventScroll:true })
  returnFocus = null
}
async function save(doc, fileName) {
  if (busy.value || editor.value?.id !== doc.documentId) return
  if (editor.value.action === 'delete') {
    if (doc.applicationCount > 0) return
    return run('문서를 삭제하고 있어요.', async signal => {
      await props.library.deleteDocument(doc.documentId, signal)
      signal.throwIfAborted()
      rows.value = rows.value.filter(d => d.documentId !== doc.documentId)
      if (!rows.value.length) search.value = ''
      returnFocus = editor.value = null
      notice.value = '문서를 삭제했어요.'
    })
  }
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
      <input hidden type="file" ref="picker" accept="application/pdf,.pdf" @change="pickFile">
      <BaseButton primary class="add" :disabled="busy || !!editor" @click="picker.click()">
        <Plus :size="17"/>PDF 추가
      </BaseButton>
    </div>
    <p class="hint">글자를 선택할 수 있는 PDF · 파일당 최대 10MB, 20쪽</p>
    <SearchField v-if="rows?.length" v-model="search" label="문서 이름 검색"
      placeholder="문서 이름으로 검색" :disabled="busy || !!editor"/>
    <p v-if="status || notice" role="status">{{ status || notice }}</p>
    <div v-if="error && !editor" class="feedback" role="alert">
      {{ error }} <button type="button" :disabled="busy" @click="refresh">새로고침</button>
    </div>
    <LoadingSkeleton v-if="status && !rows && !error" kind="rows" :rows="3"/>
    <div v-else-if="rows && !rows.length" class="empty">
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
        <DocumentEditor v-if="editor?.id === doc.documentId" :doc="doc" :action="editor.action"
          :busy="busy" :error="error" @cancel="closeEditor" @error="error = $event" @save="save(doc, $event)"/>
      </li>
    </ul>
    <DocumentPreview v-if="preview" :key="preview.documentId" :file="preview.blob" :file-name="preview.fileName"
      @download="downloadPdf(preview.blob, preview.fileName)" @close="preview = null"/>
  </section>
</template>

<style scoped>
.documents { padding:20px 24px 8px; --danger:light-dark(#b42318,#ffaaa3); }
.tools,.add,.doc-row,.actions,.file,.meta,.linked { display:flex; align-items:center; gap:8px; }
.tools strong { font-size:17px; }
.tools strong span,.empty svg,.linked,.feedback button,.empty button { color:var(--accent); }
.tools .add { margin-left:auto; }
.hint,.meta,.empty,.icon { color:var(--muted); }
.hint,.meta,[role=status],[role=alert] { font-size:13px; }
.hint { margin:5px 0 16px; }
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
@media(max-width:620px) {
  .documents { padding:16px 16px 6px; }
  .tools strong { font-size:15px; }
  .tools .add { padding:0 10px; font-size:13px; }
  .doc-row { flex-wrap:wrap; gap:6px; padding:14px 0 8px; }
  .file { width:100%; }
  .actions { margin-left:auto; }
  .actions button { width:40px; height:40px; }
}
</style>
