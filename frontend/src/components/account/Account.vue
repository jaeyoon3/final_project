<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { CircleUserRound, X } from 'lucide-vue-next'
import { AccountError, canAuthenticate, createAccountSession } from '../../api/account.js'
import GoogleAccess from './GoogleAccess.vue'

const emit = defineEmits(['identity','profile'])
const loginHint=ref('')
let afterLogin
const available = canAuthenticate()
const dialog = ref(null)
const opened = ref(false)
const googleActive = ref(false)
const passwordInput = ref(null)
const email = ref('')
const name = ref('')
const user = ref(null)
const expiresAt=ref(null), remaining=ref(0), feedback=ref('')
let countdown, dismiss
function updateClock() {
  clearTimeout(countdown)
  const ms=Math.max(0,(expiresAt.value || 0)-Date.now())
  remaining.value=Math.ceil(ms/60000)
  if(ms>0)countdown=setTimeout(updateClock,ms%60000||60000)
}
function flash(message){
  feedback.value=message
  clearTimeout(dismiss)
  dismiss=setTimeout(()=>{feedback.value=''},4200)
}
watch(expiresAt,updateClock)
watch(user,value=>{
  expiresAt.value=value?session.expiresAt:null
  if(!value) feedback.value=''
},{flush:'sync'})
watch(() => user.value?.userId, () => { googleActive.value = false }, { flush: 'sync' })
watch(() => user.value?.userId ?? null, id => emit('identity', id), { flush: 'sync' })
const signup = ref(false)
const busy = ref(false)
const restoring = ref(false)
const retryRestore = ref(false)
const error = ref('')
const notice = ref('')
const title = computed(() => user.value ? 'Google 계정 연결' : restoring.value || retryRestore.value ? '로그인 확인' : signup.value ? '회원가입' : '로그인')
const session = createAccountSession(() => {
  user.value = null
  retryRestore.value = false
  if(!dialog.value?.open)flash('로그인이 만료됐어요. 다시 로그인해 주세요.')
  error.value = '로그인이 만료됐습니다. 다시 로그인해 주세요.'
})
let controller

function switchForm(register) {
  signup.value = register
  name.value = notice.value = error.value = ''
  if (passwordInput.value) passwordInput.value.value = ''
}

function open() {
  dialog.value.showModal()
  opened.value = true
  if (user.value) run('me')
}

function showProfile(){
  emit('profile')
  run('me')
}

function requestLogin(message, resume){
  loginHint.value=message
  afterLogin=resume
  open()
}

function clearIntent(){
  loginHint.value=''
  afterLogin=undefined
}

async function updateName(name,signal) {
  const profile=await session.changeName(name,signal)
  user.value=profile
  return profile
}
async function changePassword(currentPassword,newPassword,signal) {
  await session.changePassword(currentPassword,newPassword,signal)
  user.value=null
  switchForm(false)
  await nextTick()
  notice.value='비밀번호가 변경됐어요. 새 비밀번호로 로그인해 주세요.'
  open()
}
defineExpose({open, requestLogin, user, expiresAt, remaining, feedback, busy, updateName, changePassword,
  extend:()=>run('extend'), logout:()=>run('logout'), library:session.library, interpretChanges:session.interpretChanges})

function toggleGoogle(active) {
  googleActive.value = active
  if (active) switchForm(false)
}

function signedIn(profile) {
  clearTimeout(dismiss)
  feedback.value=''
  user.value = profile
  if (!session.persisted) flash('브라우저에서 저장을 차단해 새로고침하면 다시 로그인해야 해요.')
  const resume=afterLogin
  close()
  // Wait until the parent has restored this member's favorites before applying the action.
  if(resume)nextTick(()=>{
    if(user.value?.userId===profile.userId)resume()
  })
}

function linked() {
  if (!user.value) return
  user.value.googleLinked = true
  notice.value = 'Google 계정을 연결했습니다. 다음부터 Google로 로그인할 수 있어요.'
}

function close() {
  // Restoring the tab and explicit logout run independently of this dialog.
  if (!['logout','restore','extend'].includes(controller?.action)) controller?.abort()
  clearIntent()
  opened.value = googleActive.value = false
  dialog.value.close()
  switchForm(false)
  email.value = ''
}

async function run(action) {
  if (!available || busy.value) return
  busy.value = true
  restoring.value = action === 'restore'
  error.value = notice.value = ''
  const request = new AbortController()
  controller = { action, abort: () => request.abort() }
  const signal = request.signal
  const timer = setTimeout(() => request.abort(), 12000)
  try {
    if (action === 'restore') {
      user.value = await session.restore(signal)
      if(afterLogin && user.value && dialog.value?.open)signedIn(user.value)
      retryRestore.value = false
    } else if (action === 'extend') {
      expiresAt.value=await session.extend(signal)
      flash(session.persisted ? '로그인 시간을 연장했어요.' : '연장했지만 브라우저에서 저장을 차단해 새로고침하면 다시 로그인해야 해요.')
    } else if (action === 'logout') {
      clearIntent()
      user.value = null
      retryRestore.value = false
      await session.logout(signal)
      if (!dialog.value?.open) { flash('로그아웃했어요.');return }
      notice.value = '로그아웃했습니다.'
    } else if (action === 'me') {
      user.value = await session.me(signal)
    } else if (signup.value) {
      await session.signup(email.value, passwordInput.value.value, name.value, signal)
      signal.throwIfAborted()
      switchForm(false)
      notice.value = '가입을 마쳤습니다. 비밀번호를 다시 입력해 로그인해 주세요.'
    } else {
      signedIn(await session.login(email.value, passwordInput.value.value, signal))
    }
  } catch (err) {
    if (action === 'restore') {
      retryRestore.value = session.persisted
      if (retryRestore.value) return
    }
    if (!dialog.value?.open) {
      if(action==='extend' && user.value){
        flash('로그인을 연장하지 못했어요. 연결을 확인하고 다시 시도해 주세요.')
        // A timeout can occur after the server has already revoked the old token.
        nextTick(()=>{if(user.value)run('me')})
      }
      if(action==='logout')flash('기기에서 로그아웃했어요. 서버 연결을 확인해 주세요.')
      return
    }
    error.value = action === 'logout'
      ? '이 탭에서는 로그아웃했지만 계정 연결 상태를 확인하지 못했습니다.'
      : err instanceof AccountError ? err.message : '계정 정보를 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.'
  } finally {
    clearTimeout(timer)
    controller = null
    busy.value = false
    restoring.value = false
    await nextTick()
    if (passwordInput.value) {
      passwordInput.value.value = ''
      if (dialog.value.open && email.value) passwordInput.value.focus()
    }
  }
}

onMounted(() => {document.addEventListener('visibilitychange',updateClock);run('restore')})
onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange',updateClock)
  clearTimeout(countdown)
  clearTimeout(dismiss)
  controller?.abort()
  session.dispose()
})
</script>

<template>
  <button class="account-trigger" :class="{ signed: user }" :aria-haspopup="user?undefined:'dialog'"
    :aria-label="user ? user.name + ' 마이페이지' : restoring || retryRestore ? '로그인 확인' : '로그인'" @click="user ? showProfile() : open()">
    <CircleUserRound :size="19" aria-hidden="true" />
    <span>{{ user?.name || (restoring ? '확인 중…' : retryRestore ? '로그인 확인' : '로그인') }}</span>
  </button>
  <Teleport to="body">
    <div class="session-banner" v-if="feedback || (user && remaining>0 && remaining<=5)" role="status">
      <template v-if="feedback">{{feedback}}</template>
      <template v-else>로그인 만료까지 {{remaining}}분 <button type="button" :disabled="busy" @click="run('extend')">시간 연장</button></template>
    </div>
    <dialog ref="dialog" aria-labelledby="account-title" @cancel.prevent="close" @click.self="close" @keydown.stop>
      <div class="box">
        <div class="heading">
          <h2 id="account-title">{{ title }}</h2>
          <button class="dismiss" aria-label="닫기" @click="close"><X :size="20" /></button>
        </div>
        <p v-if="!available" class="hint">
          미리보기에서는 로그인할 수 없어요. 커리어숲 웹사이트에서 이용해 주세요.
        </p>
        <template v-else>
          <p v-if="loginHint && !user" class="hint">{{loginHint}}</p>
          <p v-if="notice" role="status" class="success">{{ notice }}</p>
          <p v-if="error" role="alert" class="error">{{ error }}</p>
          <p v-if="restoring" role="status" class="hint">이 탭의 로그인 상태를 확인하고 있습니다.</p>
          <div v-else-if="retryRestore" class="profile">
            <p role="status" class="hint">계정 정보를 확인하지 못했습니다. 다시 확인하거나 로그아웃해 주세요.</p>
            <button class="action" :disabled="busy" @click="run('restore')">다시 확인</button>
            <button class="switch-form" :disabled="busy" @click="run('logout')">로그아웃</button>
          </div>
          <div v-else-if="user" class="profile">
            <strong>{{ user.name }}</strong>
            <p>{{ user.email }}</p>
            <p v-if="user.googleLinked && !notice" class="success">Google 계정이 연결되어 있어요.</p>
          </div>
          <form v-else-if="!googleActive" autocomplete="off" @submit.prevent="run('submit')">
            <label v-if="signup">이름
              <input v-model="name" maxlength="50" placeholder="표시할 이름" required :disabled="busy" />
            </label>
            <label>이메일
              <input v-model.trim="email" type="email" maxlength="255" autocomplete="username"
                placeholder="이메일 주소" autofocus required :disabled="busy" />
            </label>
            <label>비밀번호
              <input ref="passwordInput" type="password" autocomplete="off" :minlength="signup ? 8 : 1"
                :placeholder="signup ? '8자 이상 입력해 주세요' : '비밀번호 입력'" required :disabled="busy" />
            </label>
            <button class="action" :disabled="busy">{{ busy ? '처리 중…' : title }}</button>
            <button type="button" class="switch-form" :disabled="busy" @click="switchForm(!signup)">
              {{ signup ? '이미 계정이 있어요' : '처음 방문하셨나요?' }}
              <strong>{{ signup ? '로그인' : '회원가입' }}</strong>
            </button>
          </form>
          <GoogleAccess v-if="opened && !signup && !busy && !retryRestore && !user?.googleLinked && user?.passwordEnabled !== false" :key="user?.userId ?? 0"
            :session="session" :linking="!!user" @active="toggleGoogle" @signed-in="signedIn" @linked="linked" />
        </template>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.session-banner{position:fixed;z-index:20;bottom:24px;left:50%;transform:translateX(-50%);background:var(--panel);color:var(--ink);padding:12px 17px;border-radius:12px;border:1px solid var(--line);box-shadow:0 6px 24px #0002;font-size:14px;width:max-content;max-width:92vw}
.session-banner button{color:var(--accent);font-weight:700;margin-left:12px}
.account-trigger { display: flex; flex: none; align-items: center; gap: 6px; min-height: 34px; font-size: 14px; font-weight: 600; }
.account-trigger span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 76px; }
.signed, .switch-form strong { color: var(--accent); }
dialog {
  margin: auto; width: min(410px, calc(100% - 32px)); max-width: none; max-height: calc(100dvh - 40px);
  border: 1px solid var(--line); border-radius: 18px; padding: 0;
  color: var(--ink); background: var(--panel); box-shadow: 0 24px 72px #10292030;
}
dialog::backdrop { background: rgb(15 30 24 / 38%); backdrop-filter: blur(3px); }
.box { padding: 22px 24px; }
.heading, .action, .dismiss { display: flex; align-items: center; justify-content: center; gap: 8px; }
.heading { justify-content: space-between; margin-bottom: 18px; }
h2 { font-size: 20px; }
.dismiss { width: 32px; height: 32px; color: var(--muted); border-radius: 8px; }
.dismiss:hover { background: var(--page); }
form, .profile { display: grid; gap: 14px; }
.profile { overflow-wrap: anywhere; gap: 8px; }
label { font-size: 14px; font-weight: 600; }
input { width: 100%; height: 44px; padding: 0 12px; margin-top: 6px; font-size: 15px; font-weight: 400;
  color: var(--ink); background: var(--panel); border: 1px solid var(--line); border-radius: 9px; }
input:focus { outline: none; border-color: var(--accent); box-shadow: 0 0 0 3px var(--tint); }
.hint, .switch-form, .success, .error { color: var(--muted); font-size: 13px; line-height: 1.55; word-break: keep-all; }
.hint + form { margin-top:14px; }
.success, .error { padding: 10px 12px; margin-bottom: 14px; border-radius: 9px; }
.success { background: var(--tint); color: var(--accent); }
.error { color: light-dark(#a52330, #ffbac0); background: light-dark(#fff2f2, #40252a); }
.action { margin-top: 4px; border-radius: 9px; background: #107a45; color: white; min-height: 44px; font-weight: 650; }
.action:not(:disabled):hover { background: #08633a; }
.switch-form strong { margin-left: 4px; }
@media (max-width: 960px) {
  .account-trigger { order: 5; width: 24px; justify-content: center; }
  .account-trigger span { display: none; }
}
@media (max-width: 480px) {
  .box { padding: 16px; }
  input { font-size: 16px; }
}
</style>
