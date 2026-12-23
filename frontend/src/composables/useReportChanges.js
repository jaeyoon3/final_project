import { computed, ref, shallowRef, watch } from 'vue'
import { getChanges } from '../api/api.js'
import { periodicReports, verifiedCurrent, verifiedPair } from '../domain/company/reportPeriods.js'
import {
  earlierHighlights, recentInterests, verifiedChanges, verifiedHighlights, verifiedWider,
} from '../domain/company/updates.js'

export function useReportChanges(props) {
  const reports = computed(() => periodicReports(props.rows))
  const view = shallowRef(null), busy = ref(false), failed = ref(false), repeat = ref(0)
  const active = ref('ALL')
  const current = computed(() => verifiedCurrent(view.value, reports.value) ? view.value.current : null)
  const primary = computed(() => verifiedPair(view.value, reports.value) ? view.value : null)
  const issues = computed(() => verifiedChanges(primary.value, reports.value))
  const highlights = computed(() => verifiedHighlights(primary.value, reports.value))
  const wider = computed(() => !highlights.value.length ? verifiedWider(primary.value, reports.value) : null)
  const older = computed(() => wider.value ? [] : earlierHighlights(primary.value, reports.value))
  const interests = computed(() => recentInterests(view.value, reports.value))
  const usable = computed(() => wider.value?.highlights ?? highlights.value)
  const heading = computed(() => {
    if (active.value === 'EARLIER' && older.value.length) return view.value.earlier
    if (wider.value && ['ALL','WIDER'].includes(active.value)) return wider.value
    return primary.value
  })
  // Only send validated report pairs to the application. The latest report's
  // own topics remain useful when no earlier filing could be compared.
  const comparison = computed(() => {
    if (!current.value) return null
    const source = wider.value ?? primary.value
    return {
      current: current.value, previous: source?.previous ?? null,
      highlights: usable.value, issues: wider.value?.issues ?? issues.value, interests: interests.value,
    }
  })
  watch([() => props.calendar, () => props.companyId, () => props.year, repeat], async (_, __, cleanup) => {
    const task = new AbortController()
    cleanup(() => task.abort())
    active.value = 'ALL'
    view.value = null
    failed.value = busy.value = false
    if (!reports.value.length) return
    busy.value = true
    try {
      const next = await getChanges(props.companyId, props.year, task.signal)
      if (!task.signal.aborted) view.value = next
    } catch {
      if (!task.signal.aborted) failed.value = true
    } finally {
      if (!task.signal.aborted) busy.value = false
    }
  }, { immediate: true })

  return { reports, view, current, primary, active, busy, failed, repeat, heading, comparison,
    issues, highlights, wider, older, interests, usable }
}
