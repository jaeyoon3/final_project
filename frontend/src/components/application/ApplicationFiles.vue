<script setup>
import { computed, ref, useId, watch } from 'vue'
import { ChevronDown, Download, FileText, FolderOpen, Upload, X } from 'lucide-vue-next'
import { useApplicationFiles } from '../../composables/useApplicationFiles.js'
import DocumentPicker from '../documents/DocumentPicker.vue'

const props = defineProps({ library:Object, disabled:Boolean })
const selected = defineModel({ type:Array, required:true })
const primaryId = defineModel('primaryId', { type:Number, default:null })
const canChoose = computed(() => props.library && selected.value.length > 1)
const emit = defineEmits(['busy'])
const picker = ref(null), opener = ref(null), choosing = ref(false)
const hintId = useId()
const showExamples = ref(false), dragging = ref(false)
const { status, notice, warning, key, reset, restore, append } = useApplicationFiles(props, selected, emit)
const blocked = computed(() => props.disabled || Boolean(status.value) || choosing.value)
const full = computed(() => selected.value.length >= 3)

watch(() => props.library, () => {
  choosing.value = dragging.value = false
  reset()
}, { flush:'sync' })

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
  append(files[0])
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
      <button type="button" class="examples" :aria-expanded="showExamples" :aria-controls="hintId+'-examples'"
        @click="showExamples=!showExamples">예시 PDF <ChevronDown :size="14" aria-hidden="true"/>
      </button>
    </div>
    <div class="flex-row">
      <p :id="hintId" class="hint">
        <span class="full-hint">텍스트 PDF를 하나씩 선택하거나 끌어 놓으세요.<br>
          {{ library ? '올린 PDF는 선택을 해제해도 보관함에 남아요.' : 'PDF는 브라우저에서만 읽고 저장하지 않아요.' }}</span>
        <span class="short-hint">텍스트 PDF 한 번에 1개<br>
          {{ library ? '해제해도 보관함에 남아요.' : '브라우저에서만 읽어요.' }}</span>
      </p>
      <div v-show="showExamples" class="downloads rightPadding" :id="hintId+'-examples'">
        <a href="./examples/cover-letter.pdf" download="JOB초투성이_모의자기소개서.pdf"><Download :size="14"/>자기소개서</a>
        <a href="./examples/portfolio.pdf" download="JOB초투성이_모의포트폴리오.pdf"><Download :size="14"/>포트폴리오</a>
      </div>
    </div>
    <p v-if="status || notice" role="status">{{ status || notice }}</p>
    <p v-if="warning" role="alert">{{ warning }}</p>
    <DocumentPicker v-if="choosing && library" :library="library" :selected="selected"
      @close="choosing=false" @apply="select"/>
  </fieldset>
</template>

<style scoped>
.pdfs{margin:0;padding:0;border:0;min-width:0}
legend{padding:0;width:100%;font-weight:650}
.count{font-size:13px;color:var(--accent);font-weight:600;white-space:nowrap}
.tools,li,.heading,.examples,.downloads,.downloads a{display:flex;align-items:center;gap:8px}
.rightPadding{padding-right:10px}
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
.flex-row{position:relative;display:flex;align-items:center;margin-top:6px;container-type:inline-size}
.hint{margin:0}
.short-hint{display:none}
@container (max-width:305px){
  .full-hint{display:none}
  .short-hint{display:inline}
}
.drop{position:relative;cursor:pointer}
.drop input{position:absolute;inset:0;opacity:0;width:100%;height:100%;margin:0;cursor:pointer}
.drop:has(:disabled){opacity:.5}
.drop:has(:disabled),.drop input:disabled{cursor:default}
.drop:is(:hover,.dragging){background:var(--tint)}
.drop:focus-within{outline:2px solid var(--accent);outline-offset:2px}
[role=alert]{color:light-dark(#a52330,#ffbac0)}
p{margin-top:6px}
.examples{flex:none;white-space:nowrap;margin-left:auto;font-size:13px;gap:3px;min-height:26px}
.examples[aria-expanded=true] svg{transform:rotate(180deg)}
.downloads{position:absolute;right:0;inset-block:0;gap:16px}
.downloads a{gap:4px;min-height:32px;font-size:13px;text-decoration:none;white-space:nowrap}
.downloads a:hover{text-decoration:underline}
@container (max-width:425px){
  .hint{min-height:44px;display:flex;align-items:center}
  .downloads{flex-direction:column;align-items:flex-end;justify-content:center;gap:0}
  .downloads a{min-height:22px;font-size:12px}
}
@media(max-width:540px){
  .tools .btn{padding-inline:7px;gap:5px;font-size:13px}
  .hint,.examples,.limit{font-size:12px}
  .limit{margin-left:0}
}
@media(max-width:480px){
  .pdfs{position:relative}
  .examples{position:absolute;right:0;bottom:100%}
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
