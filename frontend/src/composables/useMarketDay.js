import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { getDay } from '../api/api.js'
import { dayView, localPage, readDay } from '../domain/market/dayList.js'
import { createDayPrefetch } from '../domain/market/dayPrefetch.js'

export function useMarketDay({ isActive, year, counts, onlyStars, byDay, recovered, merge, archive, cancelLookup }) {
  const selected = ref('')
  const count = computed(() => counts.value[selected.value] ?? 0)
  const listing = ref(false)
  const listError = ref(0)
  const prefetch = createDayPrefetch()
  let request

  // Keep the committed page intact until the rest of the new page has been validated.
  const view = shallowRef(null)
  const prefix = shallowRef(null)
  const visible = computed(() => prefix.value ?? view.value)
  const page = computed(() => visible.value?.page ?? 1)
  const last = computed(() => view.value ? Math.ceil(view.value.count / 10) : 0)
  const pageRows = computed(() => visible.value?.rows ?? [])
  const placeholders = computed(() => prefix.value
    ? Math.min(10, prefix.value.count - (page.value - 1) * 10) - pageRows.value.length
    : 0)

  function cancel() {
    cancelLookup()
    request?.abort()
    prefix.value = null
    listing.value = false
  }

  function reset(clearSelection) {
    cancel()
    prefetch.clear()
    listError.value = 0
    if (clearSelection) {
      selected.value = ''
      view.value = null
    }
  }

  async function showDay(date, index = 1, refresh = false) {
    cancel()
    if (refresh || date !== selected.value) prefetch.clear()
    if (date !== selected.value) view.value = null
    selected.value = date
    listError.value = 0
    if (!count.value) {
      prefetch.clear()
      view.value = null
      return
    }
    if (!isActive()) return
    if (onlyStars.value) {
      view.value = localPage(dayView(date, byDay.value.get(date) || [], 'favorites'), index)
      return
    }
    if (!refresh && ['portal', 'saved'].includes(view.value?.source)) {
      view.value = localPage(view.value, index)
      return
    }
    const warm = prefetch.take(view.value, index)
    if (warm && !warm.partial) {
      view.value = warm
      prefetch.remember(warm)
      return
    }

    request = new AbortController()
    const { signal } = request
    const { dates } = year.value
    prefix.value = warm
    listing.value = true
    try {
      const stored = archive && !refresh && recovered.value[date]
        ? await archive.cachedPage(date, index, dates, count.value, recovered.value[date], signal)
        : null
      if (signal.aborted) return
      let next = stored || await readDay({
        date, page: index, signal, current: view.value, getDay, prefix: warm,
        backup: archive && (day => archive.backupDay(day, dates, signal)),
      })
      if (signal.aborted) return
      if (!next && archive && index > 1 && view.value?.source === 'api') {
        next = await archive.nextPage(date, index, dates, view.value, signal)
        if (signal.aborted) return
      }
      if (!next) {
        listError.value = index
        return
      }
      view.value = next
      if (next.source === 'api') merge([{ date, count: next.count }])
      prefetch.remember(next)
    } finally {
      if (!signal.aborted) {
        prefix.value = null
        listing.value = false
      }
    }
  }

  watch(count, value => {
    if (view.value?.source === 'api' && view.value.count !== value) prefetch.clear()
  }, { flush: 'sync' })
  watch(isActive, active => {
    if (!active) {
      cancel()
      prefetch.clear()
    } else if (selected.value && !view.value) showDay(selected.value)
  })
  onBeforeUnmount(cancel)

  return { selected, count, view, page, last, pageRows, placeholders, listing, listError, showDay, reset }
}
