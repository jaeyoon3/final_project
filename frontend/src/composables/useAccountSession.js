import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { canAuthenticate, createAccountSession } from '../api/account.js'

export function useAccountSession(onExpired) {
  const available = canAuthenticate()
  const user = ref(null)
  const expiresAt = ref(null)
  const remaining = ref(0)
  const feedback = ref('')
  const retryRestore = ref(false)
  let countdown, dismiss

  const session = createAccountSession(() => {
    user.value = null
    retryRestore.value = false
    onExpired()
  })

  function flash(message) {
    clearTimeout(dismiss)
    feedback.value = message
    if (message) dismiss = setTimeout(() => { feedback.value = '' }, 4200)
  }

  // This timer only renders the remaining minutes. Expiry is enforced by the session.
  function updateClock() {
    clearTimeout(countdown)
    const ms = Math.max(0, (expiresAt.value || 0) - Date.now())
    remaining.value = Math.ceil(ms / 60000)
    if (ms > 0) countdown = setTimeout(updateClock, ms % 60000 || 60000)
  }

  watch(expiresAt, updateClock)
  watch(user, value => {
    expiresAt.value = value ? session.expiresAt : null
    if (!value) flash('')
  }, { flush: 'sync' })

  async function extend(signal) {
    expiresAt.value = await session.extend(signal)
    flash(session.persisted ? '로그인 시간을 연장했어요.' : '연장했지만 브라우저에서 저장을 차단해 새로고침하면 다시 로그인해야 해요.')
  }

  async function updateName(name, signal) {
    const profile = await session.changeName(name, signal)
    user.value = profile
    return profile
  }

  onMounted(() => document.addEventListener('visibilitychange', updateClock))
  onBeforeUnmount(() => {
    document.removeEventListener('visibilitychange', updateClock)
    clearTimeout(countdown)
    clearTimeout(dismiss)
    session.dispose()
  })

  return { available, session, user, retryRestore, expiresAt, remaining, feedback, flash, extend, updateName }
}
