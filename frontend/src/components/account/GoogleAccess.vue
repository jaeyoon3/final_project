<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { AccountError, canAuthenticate } from '../../api/account.js'

const props = defineProps({ session: { type: Object, required: true }, linking: Boolean })
const emit = defineEmits(['active', 'signed-in', 'linked'])
const state = ref('hidden')
const button = ref(null)
const password = ref(null)
const error = ref('')
const signupEmail = ref(''), signupName = ref(''), nameInput = ref(null)
let clientId, credential, signupToken, request, timeout

function stop() {
  clearTimeout(timeout)
  request?.abort()
  request = null
  credential = signupToken = null
  signupName.value = signupEmail.value = ''
  if (password.value) password.value.value = ''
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

function begin() {
  stop()
  request = new AbortController()
  timeout = setTimeout(() => failed(new AccountError('응답이 지연됩니다. 다시 시도해 주세요.')), 15000)
  return request.signal
}

async function api(path, signal, body) {
  if (!canAuthenticate()) throw new AccountError('웹 서버에서 이용해 주세요.')
  const headers = { Accept: 'application/json' }
  if (path !== '/config') headers['X-Career-Google'] = '1'
  if (body) headers['Content-Type'] = 'application/json'
  const response = await fetch('/api/auth/google' + path, {
    method: path === '/config' ? 'GET' : 'POST', headers, signal,
    credentials: 'same-origin', redirect: 'error', mode: 'same-origin', cache: 'no-store',
    body: body && JSON.stringify(body),
  })
  if (!path && response.status === 202) return { signup: await response.json() }
  if (response.status === 409) throw new AccountError('이미 가입한 계정이에요. 이메일로 로그인한 뒤 마이페이지에서 Google 계정을 연결해 주세요.')
  if (response.status !== 200) throw new AccountError('Google 인증을 다시 진행해 주세요.')
  return response.json()
}

// No third-party script is requested until the user explicitly chooses Google.
function loadGoogle(signal) {
  if (window.google?.accounts?.id) return Promise.resolve(window.google.accounts.id)
  return new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = 'https://accounts.google.com/gsi/client'
    script.async = true
    script.referrerPolicy = window.location?.protocol === 'http:' ? 'no-referrer-when-downgrade' : 'strict-origin-when-cross-origin'
    const abort = () => { script.remove(); reject(new Error()) }
    signal.addEventListener('abort', abort, { once: true })
    script.onload = () => {
      signal.removeEventListener('abort', abort)
      if (window.google?.accounts?.id) resolve(window.google.accounts.id)
      else abort()
    }
    script.onerror = abort
    document.head.appendChild(script)
  })
}

async function start() {
  if (!canAuthenticate() || !clientId) return
  const signal = begin()
  state.value = 'loading'
  emit('active', true)
  try {
    const id = await loadGoogle(signal)
    signal.throwIfAborted()
    const { nonce } = await api('/challenge', signal)
    signal.throwIfAborted()
    if (typeof nonce !== 'string' || !nonce) throw new Error()
    clearTimeout(timeout)
    timeout = setTimeout(() => failed(new AccountError('인증 시간이 지났습니다. 다시 시도해 주세요.')), 175000)
    state.value = 'select'
    await nextTick()
    signal.throwIfAborted()
    id.initialize({
      client_id: clientId, nonce, auto_select: false, ux_mode: 'popup',
      callback: result => {
        if (signal.aborted || state.value !== 'select') return
        if (typeof result?.credential !== 'string' || !result.credential) return failed()
        credential = result.credential
        if (props.linking) {
          state.value = 'confirm'
          nextTick(() => password.value?.focus())
        } else submit()
      },
    })
    id.renderButton(button.value, {
      theme: 'outline', type: 'standard', text: props.linking ? 'continue_with' : 'signin_with',
      size: 'large', locale: 'ko', width: Math.min(340, button.value.clientWidth),
    })
  } catch (err) {
    if (!signal.aborted) failed(err)
  }
}

async function submit() {
  if (!request || state.value === 'sending') return
  const registering = state.value === 'signup'
  if (registering ? !signupToken || !signupName.value.trim() : !credential) return
  const confirmation = registering ? { signupToken, name: signupName.value.trim() } : null
  const proof = credential
  const secret = password.value?.value
  if (props.linking && !secret) return
  if (password.value) password.value.value = ''
  credential = signupToken = null
  const signal = request.signal
  clearTimeout(timeout)
  timeout = setTimeout(() => failed(new AccountError('인증 시간이 지났습니다. 다시 시도해 주세요.')), 15000)
  state.value = 'sending'
  try {
    if (props.linking) {
      await props.session.linkGoogle(proof, secret, signal)
      signal.throwIfAborted()
      cancel()
      emit('linked')
    } else {
      const response = registering
        ? await api('/signup', signal, confirmation)
        : await api('', signal, { credential: proof })
      signal.throwIfAborted()
      if (!registering && response?.signup) {
        const offer = response.signup
        if (typeof offer.signupToken !== 'string' || !offer.signupToken ||
            typeof offer.email !== 'string' || !offer.email.trim()) throw new Error()
        signupToken = offer.signupToken
        signupEmail.value = offer.email
        signupName.value = typeof offer.name === 'string' ? offer.name : ''
        clearTimeout(timeout)
        timeout = setTimeout(() => failed(new AccountError('가입 확인 시간이 지났어요. Google 인증을 다시 해 주세요.')), 175000)
        state.value = 'signup'
        await nextTick()
        nameInput.value?.focus()
        return
      }
      const profile = await props.session.acceptLogin(response, signal)
      signal.throwIfAborted()
      clearTimeout(timeout)
      emit('signed-in', profile)
    }
  } catch (err) {
    if (!signal.aborted) failed(err)
  }
}

onMounted(async () => {
  if (!canAuthenticate()) return
  request = new AbortController()
  const signal = request.signal
  timeout = setTimeout(stop, 5000)
  try {
    const config = await api('/config', signal)
    if (signal.aborted || typeof config?.clientId !== 'string' || !config.clientId.trim()) return
    clientId = config.clientId
    state.value = 'idle'
  } catch { /* Local login remains available when Google is not configured. */ }
  finally { if (!signal.aborted) clearTimeout(timeout) }
})
onBeforeUnmount(stop)
</script>

<template>
  <div v-if="state !== 'hidden'" class="google">
    <button v-if="state === 'idle'" class="continue" type="button" @click="start">
      <img src="../../assets/brands/google.svg" width="20" height="20" alt="">
      {{ linking ? 'Google 계정 연결' : 'Google로 계속하기' }}
    </button>
    <template v-else>
      <p v-if="state === 'error'" role="alert">{{ error }}</p>
      <p v-else-if="state === 'loading' || state === 'sending'" role="status">Google 인증을 확인하고 있습니다.</p>
      <template v-else-if="state === 'select'">
        <p>{{ linking ? '내 계정에 연결할 Google 계정을 선택하세요.' : '처음이라면 계정을 선택한 뒤 가입을 확인해 주세요.' }}</p>
        <div ref="button" class="provider"></div>
      </template>
      <form v-else-if="state === 'signup'" @submit.prevent="submit">
        <strong>커리어숲에 처음 오셨네요.</strong>
        <p>아래 Google 계정으로 새 회원을 만들까요?</p>
        <span class="email">{{ signupEmail }}</span>
        <label>표시 이름
          <input ref="nameInput" v-model="signupName" autocomplete="name" required maxlength="50" placeholder="이름을 입력해 주세요" />
        </label>
        <button class="confirm" type="submit" :disabled="!signupName.trim()">가입하고 시작하기</button>
      </form>
      <form v-else-if="state === 'confirm'" @submit.prevent="submit">
        <label>커리어숲 비밀번호
          <input ref="password" type="password" autocomplete="current-password" required maxlength="72" />
        </label>
        <p>연결하면 선택한 Google 계정으로도 로그인할 수 있습니다.</p>
        <button class="confirm" type="submit">이 계정에 연결</button>
      </form>
      <button v-if="state === 'error' || state === 'select'" type="button" class="retry" @click="start">다시 시도</button>
      <button type="button" class="back" @click="cancel">{{ linking ? '내 계정으로 돌아가기' : state === 'signup' ? '가입 취소' : '이메일로 로그인' }}</button>
    </template>
  </div>
</template>

<style scoped>
.google,form{display:grid;gap:12px;min-width:0}
.google{margin-top:16px;padding-top:16px;border-top:1px solid var(--line);font-size:14px}
.continue,.confirm,input{border-radius:9px;width:100%;min-height:44px;border:1px solid var(--line);font-weight:600}
.continue{display:flex;align-items:center;justify-content:center;gap:10px;padding:0 12px;
  font:500 14px/20px 'Google Sans',Pretendard,sans-serif;letter-spacing:normal;
  border-color:light-dark(#747775,#8e918f);background:light-dark(#fff,#131314);color:light-dark(#1f1f1f,#e3e3e3)}
.continue img{flex:none}
.continue:hover{background:light-dark(#f2f2f2,#222326)}
.confirm{background:#107a45;color:white}
.email{padding:10px 12px;background:var(--page);border-radius:9px;overflow-wrap:anywhere;font-weight:600}
input{display:block;margin-top:6px;padding:0 12px;background:var(--panel);font-weight:400;color:var(--ink);font-size:16px}
label,.retry{font-weight:600}
.retry{color:var(--accent)}
.provider{min-height:40px;overflow:hidden}
p,.back{word-break:keep-all;line-height:1.55;color:var(--muted)}
[role=alert]{color:light-dark(#a52330,#ffbac0)}
</style>
