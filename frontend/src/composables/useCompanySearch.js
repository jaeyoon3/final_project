import { ref, watch } from 'vue'
import { searchCompanies } from '../api/api.js'
import { lookupCache, searchDelay } from '../domain/company/companyLookup.js'

export function useCompanySearch(live, query) {
  const rows = ref([]), nextCursor = ref(null)
  const loading = ref(false), slow = ref(false), error = ref('')
  let request, timer, indicator

  function applyPage(page, cursor) {
    rows.value = cursor ? [...rows.value, ...page.items] : page.items
    nextCursor.value = page.hasNext ? page.nextCursor : null
  }

  async function loadPage() {
    if (!live.value) return
    const controller = request = new AbortController()
    const key = query.value
    const cursor = nextCursor.value
    loading.value = true
    error.value = ''
    clearTimeout(indicator)
    indicator = setTimeout(() => { slow.value = true }, 150)
    try {
      const page = await searchCompanies(key, cursor, controller.signal)
      if (controller.signal.aborted || query.value !== key) return
      if (!cursor) lookupCache.save(key, page)
      applyPage(page, cursor)
    } catch (err) {
      if (controller.signal.aborted) return
      if (err.field === 'cursor') {
        nextCursor.value = null
        error.value = '검색 결과를 이어서 불러올 수 없습니다. 다시 시도하면 처음부터 검색합니다.'
      } else {
        error.value = err.status === 400 ? '검색어를 확인해 주세요.' : '기업을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.'
      }
    } finally {
      if (!controller.signal.aborted) {
        clearTimeout(indicator)
        loading.value = slow.value = false
      }
    }
  }

  watch([live, query], ([enabled, key], previous, onCleanup) => {
    // Cancel the pending delay and any page request on query change or dialog disposal.
    onCleanup(() => {
      clearTimeout(timer)
      clearTimeout(indicator)
      request?.abort()
    })
    rows.value = []
    nextCursor.value = null
    error.value = ''
    slow.value = false
    loading.value = enabled
    if (!enabled) return
    const hit = lookupCache.read(key)
    if (hit) {
      applyPage(hit, null)
      loading.value = false
      return
    }
    const delay = searchDelay(key)
    if (!delay) loadPage()
    else timer = setTimeout(loadPage, delay)
  }, { immediate: true })

  return { rows, nextCursor, loading, slow, error, loadPage }
}
