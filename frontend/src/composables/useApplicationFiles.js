import { onScopeDispose, ref } from 'vue'
import { extractPages } from '../domain/documents/portfolio.js'
import { findExistingPdf, loadStoredPdfs } from '../domain/application/applicationFiles.js'

export function useApplicationFiles(props, selected, emit) {
  const status = ref(''), notice = ref(''), warning = ref('')
  const key = doc => doc.documentId ?? doc.fileName
  let operation

  function reset() {
    operation?.abort()
    operation = null
    status.value = notice.value = warning.value = ''
    selected.value = []
    emit('busy', false)
  }
  onScopeDispose(() => operation?.abort())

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

  async function store(file, library, signal) {
    const stored = await library.listDocuments(signal)
    signal.throwIfAborted()
    const existing = await findExistingPdf(file, stored, library, signal)
    signal.throwIfAborted()
    if (existing) {
      notice.value = '이미 저장된 같은 PDF를 선택했어요.'
      return selected.value.some(doc => key(doc) === key(existing)) ? null : existing
    }
    status.value = '내 보관함에 저장하고 있어요…'
    const uploaded = await library.uploadDocument(file, signal)
    signal.throwIfAborted()
    notice.value = '내 보관함에 저장했어요.'
    return uploaded
  }

  function append(file) {
    return run('PDF를 읽고 있어요…', async signal => {
      const pages = await extractPages(file)
      signal.throwIfAborted()
      const row = props.library ? await store(file, props.library, signal) : { documentId: null, fileName: file.name }
      if (!row) return selected.value
      return [...selected.value.filter(doc => key(doc) !== key(row)), { ...row, pages }]
    })
  }

  return { status, notice, warning, key, reset, restore, append }
}
