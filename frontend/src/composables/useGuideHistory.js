import { onScopeDispose, ref } from 'vue'
import { loadApplications } from '../domain/application/applicationSearch.js'
import { existingGuide } from '../domain/guide/savedGuide.js'

export function useGuideHistory(props, draft, { signal, files, changeView }) {
  const { previous, chosen, chosenId, savedAnalysis, error, notice, restoring, locked } = draft
  const history = ref([]), historyError = ref(''), documentWarning = ref('')
  let historyRequest
  onScopeDispose(() => historyRequest?.abort())

  async function loadHistory() {
    if (!props.library) return
    historyRequest?.abort()
    const request = historyRequest = new AbortController()
    historyError.value = ''
    try {
      const rows = await loadApplications(props.library, request.signal)
      request.signal.throwIfAborted()
      history.value = rows.filter(row => row.companyId === props.companyId)
        .map(({ applicationId, roleName, updatedAt }) => ({ applicationId, roleName, updatedAt }))
    } catch {
      if (!request.signal.aborted) historyError.value = '저장된 지원 목록을 가져오지 못했어요.'
    }
  }

  async function restoreRecord(id, guideId) {
    if (locked.value) return
    error.value = notice.value = ''
    if (!id) return draft.applyRecord(null)
    restoring.value = true
    try {
      const record = await props.library.readApplication(id, signal)
      signal.throwIfAborted()
      if (record.companyId !== props.companyId || record.applicationId !== id)
        throw new Error('지원한 기업을 확인해 주세요.')
      documentWarning.value = ''
      try {
        await files.value.restore(record.documents)
      } catch (err) {
        // A stored analysis can still be read without PDF.js. Editing and retrying require the originals.
        if (!guideId || signal.aborted || err.status === 401) throw err
        documentWarning.value = 'PDF를 읽지 못해 저장된 분석만 표시해요. 수정하거나 다시 분석하려면 목록에서 다시 열어 주세요.'
      }
      signal.throwIfAborted()
      draft.applyRecord(record)
      notice.value = '저장한 공시 ' + draft.evidence.value.ids.length + '건과 PDF ' + record.documents.length + '개를 불러왔어요.'
      if (guideId) await readResult(guideId)
      else if (record.latestGuideId && chosen.value)
        savedAnalysis.value = await existingGuide(props.library, record, chosen.value.documentId, signal)
    } catch (err) {
      if (!signal.aborted) draft.report(err)
    } finally { restoring.value = false }
  }

  async function readResult(id) {
    const record = previous.value
    const entry = record?.guides?.find(g => g.guideId === id)
    if (!Number.isSafeInteger(id) || !entry) {
      error.value = '선택한 분석을 찾을 수 없어요.'
      return
    }
    restoring.value = true
    error.value = ''
    try {
      const ai = await props.library.readGuide(id, signal)
      signal.throwIfAborted()
      if (ai.guideId !== id || ai.applicationId !== record.applicationId)
        throw new Error('지원 기록과 분석이 일치하지 않습니다.')
      const selected = ai.applicationInput?.selectedDocumentId ?? entry.selectedDocumentId
      const found = draft.documents.value.find(d => d.documentId === selected)
      if (found) chosenId.value = selected
      savedAnalysis.value = ai
      changeView({ ai, document:found || historicalDocument(record, ai, selected) })
    } catch (err) {
      if (!signal.aborted) draft.report(err)
    } finally { restoring.value = false }
  }
  return { history, historyError, documentWarning, loadHistory, restoreRecord, readResult }
}

// An earlier analysis may cite a PDF no longer attached to the current revision.
function historicalDocument(record, ai, documentId) {
  const cited = ai.recommendedExperiences?.flatMap(x => x.evidence || [])
    .find(e => e.type === 'DOCUMENT' && (!e.documentId || !documentId || e.documentId === documentId))
  const fileName = record.documents.find(d => d.documentId === documentId)?.fileName || cited?.fileName || '분석 자료.pdf'
  return { documentId, fileName, pages:[] }
}
