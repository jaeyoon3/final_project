import { nextTick, ref } from 'vue'

export function useAccountForm() {
  const dialog = ref(null), opened = ref(false), googleActive = ref(false)
  const signup = ref(false), email = ref(''), name = ref(''), passwordInput = ref(null)
  const loginHint = ref(''), notice = ref(''), error = ref('')
  let afterLogin

  function switchForm(register) {
    signup.value = register
    name.value = notice.value = error.value = ''
    if (passwordInput.value) passwordInput.value.value = ''
  }

  function toggleGoogle(active) {
    googleActive.value = active
    if (active) switchForm(false)
  }

  function setIntent(message, resume) {
    loginHint.value = message
    afterLogin = resume
  }

  function clearIntent() {
    loginHint.value = ''
    afterLogin = undefined
  }

  function close() {
    clearIntent()
    opened.value = googleActive.value = false
    dialog.value.close()
    switchForm(false)
    email.value = ''
  }

  // Passwords stay in the input element and are never written to reactive state.
  async function submit(session, signal) {
    if (!signup.value) return session.login(email.value, passwordInput.value.value, signal)
    await session.signup(email.value, passwordInput.value.value, name.value, signal)
    signal.throwIfAborted()
    switchForm(false)
    notice.value = '가입을 마쳤습니다. 비밀번호를 다시 입력해 로그인해 주세요.'
  }

  async function clearPassword() {
    await nextTick()
    if (!passwordInput.value) return
    passwordInput.value.value = ''
    if (dialog.value.open && email.value) passwordInput.value.focus()
  }

  return {
    dialog, opened, googleActive, signup, email, name, passwordInput, loginHint, notice, error,
    switchForm, toggleGoogle, setIntent, clearIntent, close, submit, clearPassword,
    get afterLogin() { return afterLogin },
  }
}
