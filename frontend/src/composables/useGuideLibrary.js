import { ref, onScopeDispose } from 'vue'
import { guidePath } from '../router/companyNavigation.js'
import { writePath } from './useCompanyHistory.js'

export function useGuideLibrary(accountMenu) {
  const libraryState = ref({})
  const libraryNotice = ref('')
  const libraryBusy = ref(false)
  const libraryList = ref(null)
  let request

  function cancel() {
    request?.abort()
    libraryBusy.value = false
  }
  function clear() {
    cancel()
    libraryState.value = {}
    libraryNotice.value = ''
  }
  function guideAddress(applicationId, guideId) {
    if (location.hash.startsWith(guidePath)) {
      writePath(guidePath + '/' + applicationId + '/' + guideId, location.hash !== guidePath)
    }
  }
  async function readGuide(match, open, showList) {
    cancel()
    const task = request = new AbortController()
    libraryBusy.value = true
    const applicationId = Number(match[1]), guideId = Number(match[2])
    try {
      const row = await accountMenu.value.library.readApplication(applicationId, task.signal)
      if (task.signal.aborted) return
      if (row.applicationId !== applicationId || !row.guides?.some(g => g.guideId === guideId)) {
        return showList('선택한 분석을 찾을 수 없어요.')
      }
      open(row, guideId)
    } catch {
      if (!task.signal.aborted) showList('분석을 열지 못했어요. 지원 목록에서 다시 선택해 주세요.')
    } finally {
      if (!task.signal.aborted) libraryBusy.value = false
    }
  }
  onScopeDispose(cancel)
  return { libraryState, libraryNotice, libraryBusy, libraryList, guideAddress, readGuide, clear, cancel }
}
