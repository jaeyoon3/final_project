<script setup>
import { computed, onBeforeUnmount, ref, useId, watch } from 'vue'
import { ChevronDown, Download, FileText, FolderOpen, Upload, X } from 'lucide-vue-next'
import { extractPages } from '../../domain/documents/portfolio.js'
import { findExistingPdf, loadStoredPdfs } from '../../domain/application/applicationFiles.js'
import DocumentPicker from '../documents/DocumentPicker.vue'

const props = defineProps({ library:Object, disabled:Boolean })
const selected = defineModel({ type:Array, required:true })
const primaryId = defineModel('primaryId', { type:Number, default:null })
const canChoose = computed(() => props.library && selected.value.length > 1)
const emit = defineEmits(['busy'])
const picker = ref(null), opener = ref(null), choosing = ref(false)
const hintId = useId()
const showExamples = ref(false)
const status = ref(''), notice = ref(''), warning = ref('')
const dragging = ref(false)
const blocked = computed(() => props.disabled || Boolean(status.value) || choosing.value)
const full = computed(() => selected.value.length >= 3)
const key = doc => doc.documentId ?? doc.fileName
let operation

watch(() => props.library, () => {
  operation?.abort()
  operation = null
  choosing.value = dragging.value = false
  status.value = notice.value = warning.value = ''
  selected.value = []
  emit('busy', false)
}, { flush:'sync' })
onBeforeUnmount(() => operation?.abort())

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

function select(docs) {
  selected.value = docs
  notice.value = warning.value = ''
  choosing.value = false
}

function add(files) {
  dragging.value = false
  if (blocked.value || !files?.length) return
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
      const stored = await library.listDocuments(signal)
      signal.throwIfAborted()
      const existing = await findExistingPdf(file, stored, library, signal)
      signal.throwIfAborted()
      if (existing) {
        row = existing
        notice.value = '이미 저장된 같은 PDF를 선택했어요.'
        if (selected.value.some(doc => key(doc) === key(row))) return selected.value
      } else {
        status.value = '내 보관함에 저장하고 있어요…'
        row = await library.uploadDocument(file, signal)
        signal.throwIfAborted()
        notice.value = '내 보관함에 저장했어요.'
      }
    }
    return [...selected.value.filter(doc => key(doc) !== key(row)), { ...row, pages }]
  })
}

function focus() {
  (opener.value || picker.value)?.focus()
}
defineExpose({ restore, focus })
</script>

<template>
  <fieldset class="pdfs" :aria-busy="Boolean(status)" @dragover.prevent="dragging = !blocked && !full"
    @dragleave="dragging = false" @drop.prevent="add($event.dataTransfer.files)">
    <legend>
      <span class="heading">자기소개서·포트폴리오 <span class="count">{{ selected.length }} / 3개</span>
        <button type="button" class="examples" :aria-expanded="showExamples" :aria-controls="hintId+'-examples'"
          @click="showExamples=!showExamples">예시 PDF <ChevronDown :size="14" aria-hidden="true"/></button>
      </span>
    </legend>
    <ul v-if="selected.length">
      <li v-for="doc in selected" :key="key(doc)">
        <label v-if="canChoose" class="target">
          <input type="radio" :name="hintId+'-primary'" v-model="primaryId" :value="doc.documentId"
            :disabled="blocked" :aria-label="doc.fileName + ' AI 분석 대상으로 선택'"/>
          <span>{{ doc.fileName }}</span>
          <small v-if="doc.documentId===primaryId">분석용</small>
        </label>
        <template v-else>
          <FileText :size="16" aria-hidden="true"/>
          <span>{{ doc.fileName }}</span>
        </template>
        <small>{{ doc.pages.length }}쪽</small>
        <button type="button" class="icon" :aria-label="doc.fileName + ' 선택 해제'" :disabled="blocked"
          title="선택 해제" @click="select(selected.filter(item => key(item) !== key(doc)))"><X :size="16"/></button>
      </li>
    </ul>
    <div class="tools">
      <button v-if="library" type="button" class="btn open" ref="opener" aria-haspopup="dialog"
        :disabled="disabled || !!status" @click="choosing=true">
        <FolderOpen :size="17" aria-hidden="true"/>보관함에서 선택
      </button>
      <label class="btn drop" :class="{ dragging }">
        <Upload :size="16" aria-hidden="true"/>
        {{ dragging ? '여기에 놓으세요' : library ? '새 PDF 추가' : '내 PDF 선택' }}
        <input type="file" ref="picker" accept=".pdf,application/pdf" :aria-describedby="hintId+'-limit '+hintId"
          :aria-label="library ? '새 PDF 추가' : '내 PDF 선택'" :disabled="blocked || full"
          @change="add($event.target.files); $event.target.value = ''" />
      </label>
      <small class="limit" :id="hintId+'-limit'">최대 10MB<span>20쪽</span></small>
    </div>
    <p :id="hintId" class="hint">
      텍스트 PDF를 하나씩 선택하거나 끌어 놓으세요.
      <span>{{ library ? '올린 PDF는 선택을 해제해도 보관함에 남아요.' : 'PDF는 브라우저에서만 읽고 저장하지 않아요.' }}</span>
    </p>
    <p v-if="status || notice" role="status">{{ status || notice }}</p>
    <p v-if="warning" role="alert">{{ warning }}</p>
    <div v-show="showExamples" class="downloads" :id="hintId+'-examples'">
      <a href="./examples/cover-letter.pdf" download="커리어숲_모의자기소개서.pdf"><Download :size="14"/>자기소개서</a>
      <a href="./examples/portfolio.pdf" download="커리어숲_모의포트폴리오.pdf"><Download :size="14"/>포트폴리오</a>
    </div>
    <DocumentPicker v-if="choosing && library" :library="library" :selected="selected"
      @close="choosing=false" @apply="select"/>
  </fieldset>
</template>

<style scoped>
.pdfs{margin:0;padding:0;border:0;min-width:0}
legend{padding:0;width:100%;font-weight:650}
.count{font-size:13px;color:var(--accent);font-weight:600;white-space:nowrap}
.tools,li,.heading,.examples,.downloads,.downloads a{display:flex;align-items:center;gap:8px}
.tools,ul{margin-top:7px}
.tools .btn{height:38px}
.open,li>svg,.examples,.downloads a,[role=status]{color:var(--accent);font-weight:600}
.open{background:var(--tint);border-color:transparent}
ul{list-style:none;padding:0;margin-bottom:0}
li{padding:3px 4px 3px 10px;background:var(--page);border-radius:8px}
li+li{margin-top:4px}
li span{min-width:0;word-break:normal;overflow-wrap:anywhere}
.target{display:flex;align-items:center;gap:8px;min-width:0;flex:1;cursor:pointer;min-height:32px}
.target input{width:16px;height:16px;margin:0;flex:none;accent-color:var(--accent)}
.target small{border-radius:5px;padding:1px 6px;background:var(--tint);color:var(--accent);font-weight:650}
li small{margin-left:auto;white-space:nowrap}
svg,.icon{flex:none}
p,small{font-size:13px;color:var(--muted)}
.limit{white-space:nowrap;margin-left:3px}
.limit span::before{content:" · "}
.hint span{display:block}
.drop{position:relative;cursor:pointer}
.drop input{position:absolute;inset:0;opacity:0;width:100%;height:100%;margin:0;cursor:pointer}
.drop:has(:disabled){opacity:.5}
.drop:has(:disabled),.drop input:disabled{cursor:default}
.drop:is(:hover,.dragging){background:var(--tint)}
.drop:focus-within{outline:2px solid var(--accent);outline-offset:2px}
[role=alert]{color:light-dark(#a52330,#ffbac0)}
p{margin-top:6px}
.examples{margin-left:auto;font-size:13px;gap:3px;min-height:26px}
.examples[aria-expanded=true] svg{transform:rotate(180deg)}
.downloads a{gap:3px}
.downloads{margin-top:6px;flex-wrap:wrap;gap:3px 16px}
.downloads a{text-decoration:none}
.downloads a:hover{text-decoration:underline}
@media(max-width:540px){
  .tools .btn{padding-inline:7px;gap:5px;font-size:13px}
  .hint,.examples,.limit{font-size:12px}
  .limit{margin-left:0}
}
@media(max-width:425px){
  .tools .btn svg{display:none}
  .tools .btn{flex:1 0 auto}
  .tools,.heading{gap:6px}
}
@media(max-width:370px){
  .tools{gap:4px}
  .limit span{display:block}
  .limit span::before{content:""}
  .tools .btn{padding-inline:4px}
  .heading{font-size:13px}
  .count{font-size:12px}
}
</style>
