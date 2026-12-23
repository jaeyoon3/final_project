<script setup>
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, useId, watch } from 'vue'
import { FileText, FolderOpen, RefreshCw, Search, X } from 'lucide-vue-next'
import { loadStoredPdfs } from '../../domain/application/applicationFiles.js'
import { extractPages } from '../../domain/documents/portfolio.js'
import { applicationTime } from '../../domain/company/updates.js'

const props = defineProps({
  library: { type:Object, required:true },
  selected: { type:Array, required:true },
})
const emit = defineEmits(['close', 'apply'])
const titleId = useId()
const dialog = ref(null), list = ref(null)
const rows = shallowRef(null)
const query = ref(''), limit = ref(30)
const status = ref(''), error = ref('')
const busy = computed(() => Boolean(status.value))
const ids = ref(props.selected.map(doc => doc.documentId))
const index = computed(() => new Map(rows.value?.map(doc => [doc.documentId, doc])))
const draft = computed(() => ids.value.map(id => index.value.get(id) || { documentId:id, fileName:'목록에 없는 문서' }))
const missing = computed(() => rows.value && ids.value.some(id => !index.value.has(id)))
const matches = computed(() => {
  const q = query.value.trim().normalize('NFC').toLowerCase()
  return q ? rows.value?.filter(doc => doc.fileName.normalize('NFC').toLowerCase().includes(q)) ?? [] : rows.value ?? []
})
watch(query, () => {
  limit.value = 30
  if (list.value) list.value.scrollTop = 0
})

const request = new AbortController()
onMounted(() => {
  dialog.value.showModal()
  refresh()
})
onBeforeUnmount(() => {
  request.abort()
  dialog.value?.close()
})

async function refresh() {
  if (busy.value) return
  status.value = '보관함을 불러오고 있어요.'
  error.value = ''
  try {
    rows.value = await props.library.listDocuments(request.signal)
  } catch {
    error.value = '보관함을 불러오지 못했어요. 새로고침해 주세요.'
  } finally {
    status.value = ''
  }
}

function remove(id) {
  ids.value = ids.value.filter(value => value !== id)
  error.value = ''
}

async function apply() {
  if (busy.value || !rows.value || missing.value || (!ids.value.length && !props.selected.length)) return
  error.value = ''
  status.value = '선택한 PDF를 확인하고 있어요.'
  try {
    const docs = ids.value.length
      ? await loadStoredPdfs(draft.value, props.library, request.signal, extractPages, props.selected)
      : []
    if (!request.signal.aborted) emit('apply', docs)
  } catch (err) {
    if (request.signal.aborted) return
    error.value = err.status === 404 ? '찾을 수 없는 PDF가 있어요. 보관함을 새로고침해 주세요.'
      : err.name === 'TypeError' ? 'PDF를 불러오지 못했어요. 연결 상태를 확인해 주세요.' : err.message
  } finally {
    status.value = ''
  }
}
</script>

<template>
  <Teleport to="body">
    <dialog ref="dialog" :aria-labelledby="titleId" @cancel.stop.prevent="emit('close')"
      @click.self="emit('close')" @keydown.stop>
      <div class="picker">
        <div class="head">
          <FolderOpen :size="20" aria-hidden="true"/>
          <h2 :id="titleId">내 보관함</h2>
          <button type="button" class="icon" aria-label="보관함 새로고침" title="새로고침"
            :disabled="busy" @click="refresh"><RefreshCw :size="16"/></button>
          <button type="button" class="icon" aria-label="보관함 닫기" @click="emit('close')"><X :size="20"/></button>
        </div>
        <label class="search">
          <Search :size="17" aria-hidden="true"/>
          <input v-model="query" type="search" autofocus autocomplete="off" aria-label="PDF 이름 검색"
            placeholder="PDF 이름으로 검색"/>
        </label>
        <div class="summary" aria-live="polite">
          <span>{{ query.trim() ? '검색 결과' : '저장한 PDF' }} {{ matches.length }}개</span>
          <strong>{{ ids.length }} / 3개 선택</strong>
        </div>
        <div v-if="rows && draft.length" class="chosen">
          <button v-for="doc in draft" :key="doc.documentId" type="button" :title="doc.fileName"
            :class="{ stale:!index.has(doc.documentId) }" :disabled="busy"
            :aria-label="doc.fileName + ' 선택 해제'" @click="remove(doc.documentId)">
            <span>{{ doc.fileName }}</span><X :size="14"/>
          </button>
        </div>
        <div ref="list" class="list" :aria-busy="busy">
          <p v-if="!rows && !busy" class="empty">
            <button type="button" class="btn" @click="refresh">다시 시도</button>
          </p>
          <p v-else-if="rows && !rows.length" class="empty">저장한 PDF가 없어요.<br>지원 준비에서 새 PDF를 추가해 주세요.</p>
          <p v-else-if="rows && !matches.length" class="empty">일치하는 문서가 없어요.
            <button type="button" @click="query=''">전체 문서 보기</button>
          </p>
          <label v-for="doc in matches.slice(0,limit)" :key="doc.documentId" class="choice">
            <input type="checkbox" v-model="ids" :value="doc.documentId" :aria-label="doc.fileName"
              :disabled="busy || (ids.length >= 3 && !ids.includes(doc.documentId))" @change="error=''">
            <FileText :size="18" aria-hidden="true"/>
            <span>
              <b>{{ doc.fileName }}</b>
              <small v-if="doc.createdAt">{{ applicationTime(doc.createdAt) }}</small>
            </span>
          </label>
          <button v-if="matches.length > limit" type="button" class="more" @click="limit+=30">
            문서 더 보기 ({{ limit }} / {{ matches.length }})
          </button>
        </div>
        <p v-if="status" role="status">{{ status }}</p>
        <p v-else-if="error || missing" role="alert">{{ error || '보관함에서 사라진 문서가 있어요. 해당 파일을 선택 해제해 주세요.' }}</p>
        <div class="buttons">
          <button type="button" class="btn" @click="emit('close')">취소</button>
          <button type="button" class="btn primary" :disabled="busy || !rows || missing || (!ids.length && !selected.length)"
            @click="apply">선택 완료</button>
        </div>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
dialog {
  width:min(540px,calc(100% - 24px)); max-width:none; max-height:none;
  padding:0; margin:auto; color:var(--ink); background:var(--panel); border:1px solid var(--line);
  border-radius:16px; box-shadow:0 18px 60px rgb(0 0 0 / 18%); font-size:14px;
}
dialog::backdrop { background:rgb(15 30 24 / 38%); backdrop-filter:blur(3px); }
.picker { display:flex; flex-direction:column; height:min(580px,calc(100dvh - 36px)); overflow:auto; padding:18px 20px; gap:12px; }
.head,.search,.choice,.chosen,.chosen button,.buttons,.summary { display:flex; align-items:center; gap:8px; }
.head h2 { flex:1; font-size:18px; }
.head > svg,.summary strong,.more,.empty button,[role=status] { color:var(--accent); }
.search { padding:0 12px; background:var(--page); border:1px solid var(--line); border-radius:9px; }
.search input { flex:1; min-width:0; height:40px; border:0; outline:none; background:none; color:var(--ink); }
.search:focus-within { border-color:var(--accent); }
.search,.choice svg,small,.summary,.empty { color:var(--muted); }
.summary { justify-content:space-between; font-size:13px; }
.chosen { gap:5px; }
.chosen button { min-width:0; color:var(--accent); background:var(--tint); padding:5px 8px; border-radius:7px; font-size:13px; font-weight:600; gap:4px; }
.chosen .stale { color:light-dark(#a52330,#ffbac0); background:var(--page); }
.chosen span { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.list { overflow:auto; flex:1; min-height:100px; border-block:1px solid var(--line); overscroll-behavior:contain; }
.choice { cursor:pointer; padding:10px 8px; gap:10px; min-height:48px; }
.choice + .choice { border-top:1px solid var(--line); }
.choice:has(:checked),.choice:hover { background:var(--tint); }
.choice:has(:disabled) { cursor:default; color:var(--muted); }
.choice:focus-within { outline:2px solid var(--accent); outline-offset:-2px; }
.choice input { width:17px; height:17px; margin:0; accent-color:var(--accent); }
.choice b { font-weight:600; overflow-wrap:anywhere; }
.choice small { display:block; margin-top:2px; font-size:12px; }
svg,.choice input { flex:none; }
.empty { padding:32px 0; text-align:center; }
.empty button { margin:6px auto; display:block; }
.more { width:100%; padding:12px; }
.buttons { justify-content:flex-end; }
.buttons .btn { height:40px; padding-inline:20px; }
[role=alert] { color:light-dark(#a52330,#ffbac0); }
@media (max-width:540px) {
  .picker { padding:14px; }
  .head .icon { width:36px; height:36px; }
  .search input { font-size:16px; }
  .buttons .btn { flex:1; }
  .choice svg { display:none; }
}
</style>
