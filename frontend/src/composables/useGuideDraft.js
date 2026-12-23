import { computed, ref, watch } from 'vue'
import { filingOptions } from '../domain/application/applicationEvidence.js'
import { careerFocus } from '../domain/application/careerFocus.js'
import { preparationInput, savedReferences } from '../domain/application/preparation.js'
import { matchingGuide, unchangedApplication } from '../domain/guide/savedGuide.js'

export function useGuideDraft(props) {
  const role = ref(''), posting = ref(''), evidence = ref(null), documents = ref([])
  const previous = ref(null), historical = ref([]), generation = ref(0)
  const chosenId = ref(null), savedAnalysis = ref(null)
  const error = ref(''), notice = ref('')
  const reading = ref(false), saving = ref(false), restoring = ref(false)
  const locked = computed(() => reading.value || saving.value || restoring.value)
  const evidenceYear = computed(() =>
    previous.value || restoring.value || (props.opening && !generation.value) ? undefined : props.year)
  const chosen = computed(() => documents.value.find(d => d.documentId === chosenId.value) || documents.value[0])
  watch(documents, docs => {
    if (!docs.some(doc => doc.documentId === chosenId.value)) chosenId.value = docs[0]?.documentId ?? null
  }, { flush:'sync' })
  watch([evidence, documents], () => {
    if (!restoring.value && !saving.value) error.value = notice.value = ''
  }, { flush:'sync' })

  const options = computed(() => {
    const pair = [props.comparison?.current, props.comparison?.previous].filter(r => r?.rceptNo)
    const rows = filingOptions([...props.rows, props.initial, ...savedReferences(pair), ...historical.value])
    return props.library ? rows.filter(r => /^\d{14}$/.test(r.id) && r.date && r.title) : rows
  })
  const references = computed(() => {
    const byId = new Map(options.value.map(row => [row.id, row]))
    return (evidence.value?.ids || []).map(id => byId.get(id)).filter(Boolean)
  })
  const focus = computed(() => {
    const comparison = props.comparison
    const ids = evidence.value?.ids
    if (!comparison?.current?.rceptNo || !ids?.includes(comparison.current.rceptNo)) return null
    // Unselecting the baseline removes changes, but not topics from the retained report.
    const selected = ids.includes(comparison.previous?.rceptNo)
      ? comparison : { current:comparison.current, interests:comparison.interests }
    return careerFocus(selected, comparison.current.rceptNo, role.value, posting.value,
      documents.value.flatMap(d => d.pages ?? []))
  })
  function payload() {
    return preparationInput(props.companyId, role.value, posting.value, documents.value, evidence.value, options.value)
  }
  const readyAnalysis = computed(() => {
    if (!props.library || !savedAnalysis.value || !previous.value || !chosen.value || !evidence.value) return false
    try {
      return matchingGuide(savedAnalysis.value, previous.value, chosen.value.documentId)
        && unchangedApplication(previous.value, payload())
    } catch { return false }
  })

  // Remount the picker only when switching drafts, never after an ordinary save.
  function applyRecord(record) {
    const disclosures = record?.disclosures || []
    if (!record) documents.value = []
    previous.value = record
    historical.value = savedReferences(disclosures)
    evidence.value = record ? {
      ids:disclosures.map(r => r.rceptNo), keywords:record.keywords || [], recentIssues:record.recentIssues || [],
    } : null
    role.value = record?.roleName || ''
    posting.value = record?.postingText || ''
    chosenId.value = documents.value[0]?.documentId ?? null
    savedAnalysis.value = null
    generation.value++
  }
  function report(err) {
    error.value = err.name === 'TypeError' ? '서버에 연결하지 못했습니다. 연결 상태를 확인해 주세요.' : err.message
  }

  return {
    role, posting, evidence, documents, previous, chosenId, chosen, savedAnalysis, generation,
    options, references, focus, evidenceYear, payload, readyAnalysis, applyRecord, report,
    error, notice, reading, saving, restoring, locked,
  }
}
