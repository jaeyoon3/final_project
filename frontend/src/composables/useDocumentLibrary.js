import { useDocumentSearch } from './useDocumentSearch.js'
import { computed, onScopeDispose, ref, shallowRef, watch } from 'vue'
import { downloadPdf, findExistingPdf } from '../domain/application/applicationFiles.js'
import { extractPages } from '../domain/documents/portfolio.js'

export function useDocumentLibrary(props) {
  const rows = shallowRef(null), preview = shallowRef(null), editor = ref(null)
  const status = ref(''), notice = ref(''), error = ref('')
  const busy = computed(() => Boolean(status.value) || props.disabled)
  const { search, filtered } = useDocumentSearch(rows)
  let task
  function cancel() {
    task?.abort()
    task = null
    preview.value = editor.value = null
  }
  onScopeDispose(cancel)
  watch(() => props.library, () => {
    cancel()
    rows.value = null
    status.value = search.value = ''
    refresh()
  }, { immediate:true, flush:'sync' })

  // One operation at a time. A late response must not replace a different account's rows.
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
  function add(file) {
    if (!file || busy.value) return
    editor.value = null
    return run('PDF를 확인하고 있어요.', async signal => {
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
  function open(doc, save = false) {
    return run(save ? '원본을 내려받고 있어요.' : 'PDF를 여는 중이에요.', async signal => {
      const blob = await props.library.readDocument(doc.documentId, signal)
      signal.throwIfAborted()
      if (save) downloadPdf(blob, doc.fileName)
      else preview.value = { ...doc, blob }
    })
  }

  return { rows, search, filtered, status, notice, error, busy, preview, editor, run, refresh, add, open }
}
