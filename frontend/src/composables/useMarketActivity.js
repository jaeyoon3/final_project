import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { getActivity, getCalendar } from '../api/api.js'
import { collectActivity, mergeActivity } from '../domain/market/history.js'
import { dayMs, jobYear, koreaToday, parseActivity, favoriteDays } from '../domain/market/jobcho.js'
import { useMarketDay } from './useMarketDay.js'

export function useMarketActivity(props, archive, cancelLookup) {
  const onlyStars = computed(() => props.signedIn && props.onlyStars)
  const chosen = ref([])
  const starList = computed(() => props.favorites.filter(c => /^\d{8}$/.test(c.corpCode)))
  const targets = computed(() => chosen.value.length
    ? starList.value.filter(c => chosen.value.includes(c.companyId))
    : starList.value)

  const end = ref(koreaToday())
  const year = computed(() => jobYear(end.value))
  const counts = ref({})
  const known = computed(() => Object.keys(counts.value).length)
  const total = computed(() => Object.values(counts.value).reduce((n, value) => n + value, 0))
  const recovered = ref({})
  const byDay = ref(new Map())
  const busy = ref(false)
  const error = ref(false)
  let request

  function merge(rows) {
    mergeActivity(counts.value, rows)
    for (const row of rows) delete recovered.value[row.date]
  }

  const day = useMarketDay({
    isActive: () => props.active, year, counts, onlyStars, byDay, recovered, merge, archive, cancelLookup,
  })
  const { selected, showDay, listing } = day
  let picked = ''
  function chooseDay(date, ...args) {
    picked = date
    return showDay(date, ...args)
  }

  // Public activity follows the KST calendar, even on a confirmed zero.
  // Favorites prefer the latest actual filing. Never interpret unknown as zero.
  function selectDefault(fallback = false) {
    const { weekdays } = year.value
    const target = picked || (!onlyStars.value && weekdays.at(-1))
    if (target && counts.value[target] == null && !fallback) return
    const date = target && counts.value[target] != null ? target :
      weekdays.findLast(d => counts.value[d]) || (fallback && weekdays.findLast(d => counts.value[d] != null))
    if (date && date !== selected.value) showDay(date, 1, true)
  }

  async function loadFavorites(signal) {
    if (!targets.value.length) return
    const { dates } = year.value
    const years = [...new Set(dates.map(date => Number(date.slice(0, 4))))].reverse()
    const items = []
    // Wait for all companies in a year before publishing its counts. A failed call is not a zero.
    for (const y of years) {
      for (const company of targets.value) {
        const calendar = await getCalendar(company.companyId, y, signal)
        if (signal.aborted) return
        items.push({ company, calendar, year: y })
      }
      byDay.value = favoriteDays(items, dates[0], end.value)
      for (const date of dates) {
        if (date.startsWith(y + '-')) counts.value[date] = byDay.value.get(date)?.length || 0
      }
      if (selected.value?.startsWith(y + '-')) showDay(selected.value)
      else if (!selected.value) selectDefault(y === years.at(-1))
    }
  }

  async function loadPublic(signal, refreshDate) {
    const { dates, weekdays } = year.value
    const { complete } = await collectActivity(dates, {
      signal,
      separateToday: true,
      async fetchChunk(end, size, signal) {
        const data = await getActivity(end, size, signal)
        return parseActivity(data, end, size)
      },
      accept(rows) {
        merge(rows)
        const target = picked || weekdays.at(-1)
        if (rows.some(row => row.date === target)) {
          if (selected.value !== target || (refreshDate === target && !listing.value)) showDay(target, 1, true)
        } else if (!selected.value && !picked && rows.at(-1).date < target) {
          selectDefault(true)
        }
      },
    })
    if (signal.aborted) return
    // Development files only fill failed windows. Yesterday's snapshot must
    // never select yesterday before we have even checked today's activity.
    if (!complete && archive) await archive.fillActivity(dates, counts.value, recovered.value, signal)
    if (signal.aborted) return
    if (!selected.value) selectDefault(true)
    error.value = !complete
  }

  async function load(reset = false) {
    request?.abort()
    request = new AbortController()
    const { signal } = request
    const today = koreaToday()
    const clearSelection = reset || end.value !== today
    day.reset(clearSelection)
    if (clearSelection) {
      end.value = today
      if (reset || !year.value.weekdays.includes(picked)) picked = ''
      counts.value = {}
      archive?.clear()
      recovered.value = {}
      byDay.value = new Map()
    }
    error.value = false
    busy.value = true
    try {
      if (onlyStars.value) await loadFavorites(signal)
      else await loadPublic(signal, selected.value)
    } catch {
      if (!signal.aborted) error.value = true
    } finally {
      if (!signal.aborted) busy.value = false
    }
  }

  watch(() => props.favorites, () => {
    if (onlyStars.value || chosen.value.length) chosen.value = []
  }, { deep: true })
  watch([onlyStars, chosen], () => load(true), { immediate: true })
  watch(() => props.home, home => {
    if (!home || onlyStars.value) return
    picked = ''
    day.reset(true)
    selectDefault(!busy.value)
  })
  useMarketMidnight(() => props.active, end, load)
  onBeforeUnmount(() => request?.abort())

  return { onlyStars, chosen, starList, targets, end, year, counts, known, total, recovered, busy, error,
    day: { ...day, showDay: chooseDay }, load }
}

function useMarketMidnight(isActive, end, load) {
  let timer
  function checkDate() {
    if (end.value !== koreaToday()) load()
  }
  // Run before the list watcher can request a page for yesterday on re-entry.
  watch(isActive, active => { if (active) checkDate() }, { flush: 'sync' })
  function schedule() {
    clearTimeout(timer)
    if (document.hidden) return
    checkDate()
    const next = Date.parse(end.value + 'T00:00:00+09:00') + dayMs
    timer = setTimeout(schedule, Math.max(1000, next - Date.now()))
  }
  onMounted(() => {
    if (typeof document === 'undefined') return
    document.addEventListener('visibilitychange', schedule)
    schedule()
  })
  onBeforeUnmount(() => {
    clearTimeout(timer)
    if (typeof document !== 'undefined') document.removeEventListener('visibilitychange', schedule)
  })
}
