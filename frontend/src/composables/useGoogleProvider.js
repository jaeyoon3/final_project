import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { AccountError, canAuthenticate } from '../api/account.js'
import { googleRequest, prepareGoogleButton } from '../api/google.js'

// Keep one challenge alive through account selection, confirmation and submission.
export function useGoogleProvider(props, emit, { clearFields, onCredential }) {
  const state = ref('hidden')
  const button = ref(null)
  const error = ref('')
  let clientId, request, timeout

  function stop() {
    clearTimeout(timeout)
    request?.abort()
    request = null
    clearFields()
  }

  function cancel() {
    stop()
    state.value = 'idle'
    emit('active', false)
  }

  function failed(err) {
    stop()
    state.value = 'error'
    error.value = err instanceof AccountError ? err.message : 'Google 인증을 마치지 못했습니다. 다시 시도해 주세요.'
  }

  function transition(step) {
    state.value = step
    clearTimeout(timeout)
    const waiting = step === 'select' || step === 'signup'
    const message = step === 'loading' ? '응답이 지연됩니다. 다시 시도해 주세요.'
      : step === 'signup' ? '가입 확인 시간이 지났어요. Google 인증을 다시 해 주세요.'
      : '인증 시간이 지났습니다. 다시 시도해 주세요.'
    timeout = setTimeout(() => failed(new AccountError(message)), waiting ? 175000 : 15000)
  }

  async function start() {
    if (!canAuthenticate() || !clientId) return
    stop()
    request = new AbortController()
    const { signal } = request
    transition('loading')
    emit('active', true)
    try {
      const render = await prepareGoogleButton(clientId, signal)
      signal.throwIfAborted()
      transition('select')
      await nextTick()
      signal.throwIfAborted()
      render(button.value, props.linking, result => {
        if (signal.aborted || state.value !== 'select') return
        if (typeof result?.credential !== 'string' || !result.credential) return failed()
        onCredential(result.credential)
      })
    } catch (err) {
      if (!signal.aborted) failed(err)
    }
  }

  onMounted(async () => {
    if (!canAuthenticate()) return
    request = new AbortController()
    const { signal } = request
    timeout = setTimeout(stop, 5000)
    try {
      const config = await googleRequest('/config', signal)
      if (signal.aborted || typeof config?.clientId !== 'string' || !config.clientId.trim()) return
      clientId = config.clientId
      state.value = 'idle'
    } catch { /* Local login remains available when Google is not configured. */ }
    finally { if (!signal.aborted) clearTimeout(timeout) }
  })
  onBeforeUnmount(stop)

  return { state, button, error, start, cancel, transition, failed,
    finish: () => clearTimeout(timeout), get signal() { return request?.signal } }
}
