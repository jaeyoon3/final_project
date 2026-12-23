import { onScopeDispose, ref, watch } from 'vue'

// Only confirmations expire. Errors, retries and links to new filings belong to the page.
export function useDisclosureFeedback({ busy, calendarBusy, year, notice, noticeError, checked, recent }) {
  const confirmation = ref('')
  let timer
  function clear() {
    clearTimeout(timer)
    confirmation.value = ''
  }
  function show(text) {
    clearTimeout(timer)
    confirmation.value = text
    timer = setTimeout(clear, 4000)
  }

  // Observe the reset even if an immediate cache hit returns the same text.
  watch(year, clear, { flush:'sync' })
  for (const pending of [busy, calendarBusy]) {
    watch(pending, active => { if (active) clear() }, { flush:'sync' })
  }
  watch([notice, noticeError], ([text, failed]) => {
    if (text && !failed) show(text)
    else clear()
  }, { flush:'sync' })
  watch(checked, done => {
    if (!done || recent.value?.length) return
    const message = recent.value === null
      ? '선택 연도의 공시 목록을 불러왔습니다.'
      : '직전 목록 이후 새로 접수된 공시가 없습니다.'
    show(message + ' 1분 이내에는 같은 확인 결과를 사용합니다.')
  }, { flush:'sync' })
  onScopeDispose(clear)
  return confirmation
}
