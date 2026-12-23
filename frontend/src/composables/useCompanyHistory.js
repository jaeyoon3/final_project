import { computed, ref, onMounted, onScopeDispose, nextTick } from 'vue'
import { companyIdFromPath, companyParent, explorePath, guidePath } from '../router/companyNavigation.js'

export function writePath(path, replace = false, state = null) {
  if (location.hash === path) return
  const url = location.pathname + location.search + path
  history[replace ? 'replaceState' : 'pushState'](state, '', url)
}

// History stores route IDs only. Search terms and DOM focus stay in this tab.
export function useCompanyHistory(account, sample, restore) {
  const from = ref(null)
  const parent = computed(() => companyParent(from.value, !!account.value, sample))
  let point
  function enter(id) {
    const switching = companyIdFromPath(location.hash) !== null
    if (!switching) {
      from.value = location.hash
      point = { top: window.scrollY, element: document.activeElement }
    }
    writePath('#/companies/' + id, switching, { companyFrom: from.value })
  }

  function back() {
    const origin = history.state?.companyFrom
    if (origin != null && (origin === parent.value.tab || parent.value.tab === guidePath)) {
      history.back()
      return
    }
    // A shared link has no in-app predecessor.
    writePath(explorePath, true)
    restore()
  }

  async function changed() {
    const path = location.hash
    const previous = from.value === path ? point : null
    await restore()
    if (previous && location.hash === path) {
      await nextTick()
      window.scrollTo({ top: previous.top, behavior: 'instant' })
      if (previous.element?.isConnected) previous.element.focus({ preventScroll: true })
    }
  }

  function forget() {
    point = null
    from.value = null
  }

  onMounted(() => window.addEventListener('hashchange', changed))
  onScopeDispose(() => window.removeEventListener('hashchange', changed))
  return { from, parent, enter, back, forget }
}
