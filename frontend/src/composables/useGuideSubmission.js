import { ref } from 'vue'
import { writingPoint } from '../domain/application/careerFocus.js'
import { practiceGuide } from '../domain/application/preparation.js'
import { existingGuide, matchingGuide, unchangedApplication } from '../domain/guide/savedGuide.js'

export function useGuideSubmission(props, draft, { signal, changeView, loadHistory, picker, files, roleInput, postingInput }) {
  const { previous, role, posting, documents, evidence, readyAnalysis, savedAnalysis, saving, error, notice } = draft
  const analyzing = ref(false)

  async function submit(showGuide, regenerate = false) {
    if (draft.locked.value) return
    error.value = notice.value = ''
    const readOnly = !regenerate && showGuide && readyAnalysis.value
    if (!picker.value.commitDraft()) return
    if (readOnly && !readyAnalysis.value) {
      notice.value = '입력이 바뀌었어요. 변경된 내용을 확인한 뒤 분석해 주세요.'
      return
    }
    if (!role.value.trim()) return invalid('지원 직무를 입력해 주세요.', roleInput)
    if (/^https?:\/\/\S+$/i.test(posting.value.trim())) return invalid('공고 링크 대신 본문을 붙여 넣어 주세요.', postingInput)
    if (!documents.value.length) return invalid('내 보관함에서 PDF를 선택하거나 새 PDF를 추가해 주세요.', files)
    if (props.loading && !evidence.value.ids.length) return invalid('공시 목록이 도착하면 선택을 확인한 후 다시 눌러 주세요.')

    picker.value.freeze()
    saving.value = true
    try {
      if (props.library) {
        const saved = await saveDraft()
        if (showGuide) await analyze(saved, readOnly, regenerate)
      } else if (showGuide) {
        const angle = draft.focus.value
        const guide = practiceGuide(documents.value, role.value.trim(), posting.value.trim(), draft.references.value, evidence.value, angle)
        if (!guide) return invalid('연결할 경험을 찾지 못했어요. 공고나 직무를 보완하거나 다른 PDF를 선택해 주세요.')
        changeView({ ...guide, focus:angle, point:writingPoint(angle, guide.quote) })
      }
    } catch (err) {
      if (!signal.aborted) draft.report(err)
    } finally { saving.value = analyzing.value = false }
  }

  function invalid(message, target) {
    target?.value.focus()
    error.value = message
  }

  async function saveDraft() {
    const payload = draft.payload()
    const unchanged = unchangedApplication(previous.value, payload)
    const saved = unchanged
      ? await props.library.readApplication(previous.value.applicationId, signal)
      : await props.library.saveApplication(payload, previous.value, signal)
    signal.throwIfAborted()
    if (unchanged && previous.value.revision !== saved.revision)
      throw new Error('다른 화면에서 수정된 지원입니다. 저장된 지원을 다시 불러와 주세요.')
    if (saved.companyId !== props.companyId || !Number.isSafeInteger(saved.applicationId))
      throw new Error('저장 결과를 확인하지 못했어요.')
    previous.value = saved
    notice.value = '공시 ' + saved.disclosures.length + '건과 PDF ' + saved.documents.length + '개로 지원 정보를 저장했어요.'
    loadHistory()
    return saved
  }

  async function analyze(saved, readOnly, regenerate) {
    const file = draft.chosen.value
    const prior = !regenerate && await existingGuide(props.library, saved, file.documentId, signal)
    signal.throwIfAborted()
    if (readOnly && !prior) {
      savedAnalysis.value = null
      throw new Error('같은 조건의 저장된 분석을 찾을 수 없어요. 새 분석은 요청하지 않았어요.')
    }
    analyzing.value = !prior
    const ai = prior || await props.library.analyzeApplication(saved, file.documentId, signal, regenerate)
    signal.throwIfAborted()
    if (!matchingGuide(ai, saved, file.documentId))
      throw new Error('저장된 분석의 지원 버전과 PDF를 확인할 수 없어요. 내 지원을 다시 불러와 주세요.')
    if (!saved.guides?.some(g => g.guideId === ai.guideId)) {
      const entry = { guideId:ai.guideId, createdAt:ai.generatedAt, changeReasons:[],
        applicationRevision:saved.revision, selectedDocumentId:file.documentId }
      saved.guides = [entry, ...(saved.guides || [])]
      saved.latestGuideId = ai.guideId
    }
    savedAnalysis.value = ai
    changeView({ ai, document:file })
  }

  return { analyzing, submit }
}
