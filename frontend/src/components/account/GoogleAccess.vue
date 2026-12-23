<script setup>
import { nextTick, ref } from 'vue'
import { googleRequest } from '../../api/google.js'
import { useGoogleProvider } from '../../composables/useGoogleProvider.js'

const props = defineProps({ session: { type: Object, required: true }, linking: Boolean })
const emit = defineEmits(['active', 'signed-in', 'linked'])
const password = ref(null)
const signupEmail = ref(''), signupName = ref(''), nameInput = ref(null)
let credential, signupToken

const provider = useGoogleProvider(props, emit, { clearFields, onCredential })
const { state, button, error, start, cancel } = provider

function clearFields() {
  credential = signupToken = null
  signupName.value = signupEmail.value = ''
  if (password.value) password.value.value = ''
}

function onCredential(proof) {
  credential = proof
  if (!props.linking) return submit()
  state.value = 'confirm'
  nextTick(() => password.value?.focus())
}

function confirmSignup(offer) {
  if (typeof offer.signupToken !== 'string' || !offer.signupToken ||
      typeof offer.email !== 'string' || !offer.email.trim()) throw new Error()
  signupToken = offer.signupToken
  signupEmail.value = offer.email
  signupName.value = typeof offer.name === 'string' ? offer.name : ''
  provider.transition('signup')
  nextTick(() => nameInput.value?.focus())
}

async function submit() {
  const { signal } = provider
  if (!signal || state.value === 'sending') return
  const registering = state.value === 'signup'
  if (registering ? !signupToken || !signupName.value.trim() : !credential) return
  const confirmation = registering ? { signupToken, name: signupName.value.trim() } : null
  const proof = credential
  const secret = password.value?.value
  if (props.linking && !secret) return
  if (password.value) password.value.value = ''
  credential = signupToken = null
  provider.transition('sending')
  try {
    if (props.linking) {
      await props.session.linkGoogle(proof, secret, signal)
      signal.throwIfAborted()
      cancel()
      emit('linked')
      return
    }
    const response = registering
      ? await googleRequest('/signup', signal, confirmation)
      : await googleRequest('', signal, { credential: proof })
    signal.throwIfAborted()
    if (!registering && response?.signup) return confirmSignup(response.signup)
    const profile = await props.session.acceptLogin(response, signal)
    signal.throwIfAborted()
    provider.finish()
    emit('signed-in', profile)
  } catch (err) {
    if (!signal.aborted) provider.failed(err)
  }
}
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
        <strong>JOB초투성이에 처음 오셨네요.</strong>
        <p>아래 Google 계정으로 새 회원을 만들까요?</p>
        <span class="email">{{ signupEmail }}</span>
        <label>표시 이름
          <input ref="nameInput" v-model="signupName" autocomplete="name" required maxlength="50" placeholder="이름을 입력해 주세요" />
        </label>
        <button class="confirm" type="submit" :disabled="!signupName.trim()">가입하고 시작하기</button>
      </form>
      <form v-else-if="state === 'confirm'" @submit.prevent="submit">
        <label>JOB초투성이 비밀번호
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
