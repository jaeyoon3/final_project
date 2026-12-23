import { computed, ref, shallowRef, watch, onMounted, nextTick } from 'vue'
import { companyIdFromPath, explorePath, favoritesPath, guidePath, profilePath } from '../router/companyNavigation.js'
import { useCompanyHistory, writePath } from './useCompanyHistory.js'
import { useGuideLibrary } from './useGuideLibrary.js'

export function useAppNavigation(account, accountMenu, samples) {
  const sample = samples.length > 0
  const mode = sample ? 'sample' : 'api'
  const page = ref('')
  const company = shallowRef(samples[0] ?? null)
  const modal = ref(''), guidePage = ref(false), opening = ref(null)
  const library = useGuideLibrary(accountMenu)
  const { from, parent, enter, back, forget } = useCompanyHistory(account, sample, restore)
  const libraryPage = computed(() => page.value === guidePath)
  const isDetail = computed(() => !page.value && !!company.value && !guidePage.value)
  const activeTab = computed(() => guidePage.value ? guidePath : isDetail.value ? parent.value.tab : page.value)
  const backLabel = computed(() => sample && from.value !== favoritesPath ? '' : parent.value.label)
  const showMarket = computed(() => !sample && (!page.value && (!company.value || from.value === explorePath) || page.value === explorePath))

  function display(path, selected = null) {
    library.cancel()
    modal.value = ''
    page.value = path
    company.value = selected
    window.scrollTo({ top: 0, behavior: 'instant' })
  }
  function go(path = '', replace = false) {
    if (sample && path === explorePath) {
      display('', company.value ?? samples[0])
      writePath('')
      forget()
      modal.value = 'search'
      return
    }
    writePath(path, replace)
    display(path, !path && sample ? samples[0] : null)
  }
  function selectCompany(row, nextMode = mode) {
    if (nextMode !== mode) return
    enter(row.companyId)
    display('', row)
  }
  function showLibrary(message = '') {
    if (!account.value || sample) return
    library.libraryNotice.value = message
    go(guidePath, location.hash.startsWith(guidePath + '/'))
  }
  function openApplication(row, guideId) {
    if (!account.value) return
    library.libraryNotice.value = ''
    const selected = { companyId: row.companyId, name: row.companyName }
    if (libraryPage.value) company.value = selected
    else selectCompany(selected)
    opening.value = { applicationId: row.applicationId, guideId }
    modal.value = 'guide'
  }
  function leaveGuide(companyInfo = false) {
    modal.value = ''
    if (!libraryPage.value) return
    if (companyInfo) return selectCompany(company.value)
    showLibrary()
    library.libraryList.value?.reload()
  }

  async function restore() {
    const path = location.hash
    const id = companyIdFromPath(path)
    if (id !== null) {
      from.value = history.state?.companyFrom ?? null
      const row = sample ? samples.find(c => c.companyId === id)
        : typeof id === 'number' && { companyId: id, name: '기업 정보' }
      return row ? display('', row) : go('', true)
    }
    if (path === explorePath || !path) return go(path)
    if (path === favoritesPath && (sample || account.value)) return go(path)
    if (!account.value || sample) return go('', true)
    if (path === profilePath) return go(path)
    if (path === guidePath) return showLibrary()
    const match = path.match(/^#\/guides\/(\d+)\/(\d+)$/)
    if (!match) return go('', true)
    display(guidePath)
    return library.readGuide(match, openApplication, showLibrary)
  }

  watch(modal, key => {
    if (key !== 'guide') { guidePage.value = false; opening.value = null }
  }, { flush: 'sync' })
  watch(account, (id, previous) => {
    library.clear()
    if (previous) {
      forget()
      if (page.value && page.value !== explorePath) go('', true)
      if (modal.value === 'guide') modal.value = ''
    }
    if (id && isMemberPath(location.hash)) nextTick(() => {
      if (account.value === id && isMemberPath(location.hash)) restore()
    })
  }, { flush: 'sync' })
  onMounted(() => {
    if (location.hash && (sample || !isMemberPath(location.hash))) restore()
  })

  return { mode, page, company, modal, guidePage, opening, activeTab, backLabel, showMarket, isDetail,
    libraryPage, library, go, selectCompany, showLibrary, openApplication, leaveGuide, back }
}

function isMemberPath(path) {
  return path === favoritesPath || path === profilePath || path.startsWith(guidePath)
}
