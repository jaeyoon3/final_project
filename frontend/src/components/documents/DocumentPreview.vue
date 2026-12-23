<script setup>
import { onBeforeUnmount, onMounted, ref, useId } from 'vue'
import { ChevronLeft, ChevronRight, Download, X } from 'lucide-vue-next'
import { openPdfTask } from '../../domain/documents/portfolio.js'

const props = defineProps({
  file: { type: Blob, required: true },
  fileName: { type: String, required: true },
})
const emit = defineEmits(['close', 'download'])
const titleId = useId()
const dialog = ref(null), paper = ref(null), viewer = ref(null)
const number = ref(1), count = ref(0), busy = ref(true), error = ref('')
let loading, pdf, rendering, closed = false

async function showPage(target) {
  if (closed || busy.value || target < 1 || target > count.value) return
  busy.value = true
  number.value = target
  error.value = ''
  viewer.value.scrollTop = 0
  let page
  try {
    page = await pdf.getPage(target)
    if (closed) return
    // Bound the backing canvas independently of the PDF's dimensions and device zoom.
    const { width, height } = page.getViewport({ scale: 1 })
    const viewport = page.getViewport({ scale: Math.min(1640 / width, 2400 / height) })
    const canvas = paper.value
    canvas.width = Math.ceil(viewport.width)
    canvas.height = Math.ceil(viewport.height)
    rendering = page.render({ canvas, viewport })
    await rendering.promise
  } catch {
    if (!closed) error.value = '이 쪽을 표시할 수 없어요. 원본을 내려받아 확인해 주세요.'
  } finally {
    page?.cleanup()
    rendering = null
    busy.value = false
  }
}

onMounted(async () => {
  dialog.value.showModal()
  try {
    loading = await openPdfTask(props.file)
    if (closed) {
      await loading.destroy()
      return
    }
    pdf = await loading.promise
    if (closed) return
    if (!pdf.numPages) throw new Error()
    count.value = pdf.numPages
    busy.value = false
    await showPage(1)
  } catch {
    if (!closed) {
      busy.value = false
      error.value = '미리보기를 열 수 없어요. 원본을 내려받아 확인해 주세요.'
    }
  }
})

onBeforeUnmount(() => {
  closed = true
  rendering?.cancel()
  loading?.destroy().catch(() => {})
  dialog.value?.close()
})
</script>

<template>
  <dialog ref="dialog" :aria-labelledby="titleId" @cancel.prevent="emit('close')"
    @click.self="emit('close')" @keydown.stop
    @keydown.left.prevent="showPage(number - 1)" @keydown.right.prevent="showPage(number + 1)">
    <div class="preview">
      <div class="toolbar">
        <h2 :id="titleId" :title="fileName">{{ fileName }}</h2>
        <button type="button" aria-label="원본 PDF 다운로드" title="원본 PDF 다운로드" @click="emit('download')">
          <Download :size="18"/>
        </button>
        <button type="button" aria-label="미리보기 닫기" title="닫기" autofocus @click="emit('close')">
          <X :size="20"/>
        </button>
      </div>
      <div ref="viewer" class="viewer" tabindex="0" :aria-busy="busy">
        <p v-if="busy" role="status">문서를 불러오고 있어요.</p>
        <p v-else-if="error" role="alert">{{ error }}</p>
        <canvas ref="paper" v-show="!busy && !error" role="img" :aria-label="fileName + ' ' + number + '쪽'"></canvas>
      </div>
      <div v-if="count" class="pages">
        <button type="button" aria-label="이전 쪽" :disabled="busy || number <= 1" @click="showPage(number - 1)">
          <ChevronLeft :size="18"/>
        </button>
        <span aria-live="polite">{{ number }} / {{ count }}쪽</span>
        <button type="button" aria-label="다음 쪽" :disabled="busy || number >= count" @click="showPage(number + 1)">
          <ChevronRight :size="18"/>
        </button>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog {
  width:min(860px, calc(100% - 28px)); max-width:none; max-height:none; overflow:hidden;
  padding:0; margin:auto; border:1px solid var(--line); border-radius:18px;
  background:var(--panel); color:var(--ink); box-shadow:0 24px 72px rgb(0 0 0 / 20%);
}
dialog::backdrop { background:rgb(15 30 24 / 38%); backdrop-filter:blur(3px); }
.preview { display:grid; grid-template-columns:minmax(0,1fr); grid-template-rows:auto minmax(0,1fr) auto; height:min(90dvh, 1100px); }
.toolbar,.pages { display:flex; align-items:center; gap:6px; padding:10px 14px; }
h2 { flex:1; min-width:0; font-size:16px; padding-left:6px; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }
button { display:grid; place-items:center; width:38px; height:38px; border-radius:9px; }
button:disabled { opacity:.35; }
button:not(:disabled):hover { background:var(--tint); color:var(--accent); }
.viewer { min-width:0; overflow:auto; overscroll-behavior:contain; padding:16px; background:var(--page); border-block:1px solid var(--line); }
.viewer:focus-visible { outline:2px solid var(--accent); outline-offset:-2px; }
canvas { display:block; width:100%; height:auto; background:white; box-shadow:0 1px 8px rgb(0 0 0 / 10%); }
p { margin:40px auto; color:var(--muted); text-align:center; }
.pages { justify-content:center; padding-block:6px; font-size:14px; font-variant-numeric:tabular-nums; }
.pages span { min-width:66px; text-align:center; }
@media(max-width:620px) {
  dialog { width:calc(100% - 12px); border-radius:12px; }
  .preview { height:calc(100dvh - 20px); }
  .toolbar,.viewer { padding:6px; }
  button { width:42px; height:42px; }
}
</style>
