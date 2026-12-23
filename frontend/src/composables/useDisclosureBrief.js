import { computed, onScopeDispose, ref, shallowRef, watch } from 'vue'
import { briefError, briefTopics, hasBriefSources, readBrief, verifyBrief } from '../domain/company/disclosureBrief.js'

export function useDisclosureBrief(props, refresh) {
  const available = computed(() => !!props.accountMenu && hasBriefSources(props.calendar, props))
  const focus = ref(''), phase = ref(''), result = shallowRef(null), error = ref('')
  const reading = computed(() => phase.value === 'reading')
  const generating = computed(() => phase.value === 'generating')
  const login = computed(() => !props.accountId && phase.value === 'ready')
  let request

  function reset() {
    request?.abort()
    request = null
    focus.value = phase.value = error.value = ''
    result.value = null
  }

  async function load(generate) {
    request?.abort()
    const task = request = new AbortController()
    const selection = {companyId:props.companyId, year:props.year, focus:focus.value}
    const timer = setTimeout(() => task.abort(), generate ? 100000 : 15000)
    phase.value = generate ? 'generating' : 'reading'
    result.value = null
    error.value = ''
    try {
      const response = generate
        ? await props.accountMenu.analyzeDisclosure(selection, task.signal)
        : await readBrief(selection, task.signal)
      if (task !== request) return
      task.signal.throwIfAborted()
      if (!generate && response === undefined) {
        phase.value = 'ready'
        return
      }
      result.value = verifyBrief(response, selection, props.calendar)
      if (!result.value) throw Object.assign(new Error(), {status:409})
      phase.value = 'done'
    } catch (failure) {
      if (task !== request) return
      const status = task.signal.aborted ? 504 : failure.status
      error.value = briefError(status)
      // Recheck the public result before allowing another potentially paid call.
      phase.value = status === 409 ? 'refresh' : 'retry'
    } finally {
      clearTimeout(timer)
      if (request === task) request = null
    }
  }

  function choose(value) {
    if (!available.value || generating.value || focus.value === value ||
        !briefTopics.some(topic => topic.focus === value)) return
    focus.value = value
    return load(false)
  }

  function run() {
    if (!available.value || !focus.value || reading.value || generating.value || result.value) return
    if (phase.value === 'refresh') return refresh()
    if (phase.value === 'retry') return load(false)
    if (login.value) return props.accountMenu.open()
    if (phase.value === 'ready') return load(true)
  }

  watch([() => props.companyId, () => props.year, () => props.calendar, available], reset)
  watch(() => props.accountId, () => {
    if (generating.value) reset()
  })
  onScopeDispose(reset)
  return {available, focus, phase, result, error, reading, generating, login, choose, run}
}
