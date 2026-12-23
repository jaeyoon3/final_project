<script setup>
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { Eye, LoaderCircle } from 'lucide-vue-next'
import { downloadPdf } from '../../domain/application/applicationFiles.js'
import DocumentPreview from '../documents/DocumentPreview.vue'

const props = defineProps({ library:Object, documentId:Number, fileName:String, switching:Boolean })
const available = computed(() => props.library?.readDocument && Number.isSafeInteger(props.documentId) && props.documentId > 0)
const file = shallowRef(null), busy = ref(false), error = ref('')
const opener = ref(null)
let request
function reset() {
  request?.abort()
  request = null
  file.value = null
  busy.value = false
  error.value = ''
}
watch(() => [props.documentId, props.library, props.switching], reset)
onBeforeUnmount(reset)

async function close() {
  file.value = null
  await nextTick()
  opener.value?.focus({ preventScroll:true })
}

async function open() {
  if (!available.value || busy.value || props.switching) return
  const controller = request = new AbortController()
  busy.value = true
  error.value = ''
  try {
    const blob = await props.library.readDocument(props.documentId, controller.signal)
    if (!controller.signal.aborted) file.value = blob
  } catch (err) {
    if (!controller.signal.aborted) {
      error.value = err.status === 404 ? '이 분석에 사용한 원본을 찾을 수 없어요.' : 'PDF를 열지 못했어요. 다시 시도해 주세요.'
    }
  } finally {
    if (request === controller) {
      request = null
      busy.value = false
    }
  }
}
</script>

<template>
  <button v-if="available" ref="opener" type="button" aria-haspopup="dialog" :aria-busy="busy"
    :disabled="switching" :aria-disabled="busy || switching" :aria-label="fileName + ' 원본 PDF 보기'" @click="open">
    <span>{{ fileName }}</span>
    <LoaderCircle v-if="busy" :size="16" aria-hidden="true"/>
    <Eye v-else :size="16" aria-hidden="true"/>
  </button>
  <p v-else>{{ fileName }}</p>
  <p v-if="error" role="alert">{{ error }}</p>
  <DocumentPreview v-if="file" :file="file" :file-name="fileName"
    @download="downloadPdf(file, fileName)" @close="close"/>
</template>

<style scoped>
button{display:flex;align-items:center;justify-content:space-between;gap:10px;width:100%;min-height:32px;
  color:var(--accent);font-weight:600;text-align:left;overflow-wrap:anywhere}
svg{flex:none}
button:hover span,button:focus-visible span{text-decoration:underline;text-underline-offset:3px}
button[aria-busy=true] svg{animation:spin 1s linear infinite}
@keyframes spin{to{transform:rotate(360deg)}}
p{color:var(--muted)}
[role=alert]{font-size:13px;color:light-dark(#a52330,#ffbac0)}
</style>
