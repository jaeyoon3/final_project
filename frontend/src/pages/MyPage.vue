<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ArrowLeft, BriefcaseBusiness, ChevronDown, Clock3, Files, KeyRound, LogOut, PencilLine } from 'lucide-vue-next'
import { AccountError } from '../api/account.js'
import MyApplications from '../components/application/MyApplications.vue'
import MyDocuments from '../components/documents/MyDocuments.vue'

const props = defineProps({
  user: { type: Object, required: true },
  library: { type: Object, required: true },
  accountMenu: { type: Object, required: true },
  expiresAt: Number,
  busy: Boolean,
})
const emit = defineEmits(['open', 'extend', 'logout', 'home', 'google'])
const title = ref(null), nameButton = ref(null), passwordButton = ref(null)
const nameInput = ref(null), passwordForm = ref(null)
const editor = ref(''), pending = ref(false), error = ref(''), notice = ref('')
const section = ref('history')
const locked = computed(() => props.busy || pending.value)
const initial = computed(() => Array.from(props.user.name.trim())[0]?.toUpperCase())
const minutes = ref(null)
let clock, request
const googleAvailable=ref(false)
const configRequest=new AbortController()
onMounted(async()=>{
  if (props.user.googleLinked || props.user.passwordEnabled === false) return
  try{
    const result=await fetch('/api/auth/google/config',{credentials:'omit',cache:'no-store',signal:configRequest.signal})
    if(result.ok)googleAvailable.value=!!(await result.json()).clientId?.trim()
  }catch{ /* The optional provider is unavailable. */ }
})

function refreshTime() {
  clearTimeout(clock)
  const remaining = Math.max(0, (props.expiresAt || 0) - Date.now())
  minutes.value = props.expiresAt ? Math.ceil(remaining / 60000) : null
  if (remaining > 0) clock = setTimeout(refreshTime, remaining % 60000 || 60000)
}
watch(() => props.expiresAt, refreshTime)
onMounted(() => {
  refreshTime()
  document.addEventListener('visibilitychange', refreshTime)
  title.value.focus({ preventScroll:true })
})

function reset() {
  section.value = 'history'
  // A successful password change invalidates the session even if this page was closed.
  if (editor.value !== 'password') request?.abort()
  request = null
  passwordForm.value?.reset()
  pending.value = false
  editor.value = error.value = notice.value = ''
}
watch(() => props.user.userId, reset, { flush:'sync' })
onBeforeUnmount(() => {
  configRequest.abort()
  reset()
  clearTimeout(clock)
  document.removeEventListener('visibilitychange', refreshTime)
})

async function edit(target) {
  if (locked.value) return
  const previous = editor.value
  reset()
  editor.value = target === previous ? '' : target
  await nextTick()
  if (editor.value === 'name' && nameInput.value) {
    nameInput.value.value = props.user.name
    nameInput.value.select()
  } else if (editor.value === 'password') passwordForm.value?.elements.currentPassword.focus()
  else (previous === 'name' ? nameButton : passwordButton).value?.focus()
}

function invalid(field, message) {
  error.value = message
  field.focus()
}

async function save() {
  if (locked.value || !editor.value) return
  const changingName = editor.value === 'name'
  const name = nameInput.value?.value.trim()
  const fields = passwordForm.value?.elements
  error.value = notice.value = ''
  if (changingName) {
    if (!name || name.length > 50) return invalid(nameInput.value, '이름을 1~50자로 입력해 주세요.')
    if (name === props.user.name) return invalid(nameInput.value, '현재 이름과 다른 이름을 입력해 주세요.')
  } else {
    const { currentPassword, newPassword, confirmation } = fields
    if (!currentPassword.value.trim()) return invalid(currentPassword, '현재 비밀번호를 입력해 주세요.')
    if (!newPassword.value.trim() || newPassword.value.length < 8)
      return invalid(newPassword, '새 비밀번호를 8자 이상 입력해 주세요.')
    if (new TextEncoder().encode(newPassword.value).length > 72)
      return invalid(newPassword, '새 비밀번호를 72바이트 이내로 줄여 주세요.')
    if (newPassword.value === currentPassword.value)
      return invalid(newPassword, '현재 비밀번호와 다른 비밀번호를 입력해 주세요.')
    if (newPassword.value !== confirmation.value)
      return invalid(confirmation, '새 비밀번호가 일치하지 않아요. 다시 확인해 주세요.')
  }
  const task = request = new AbortController()
  const timeout = setTimeout(() => task.abort(), 15000)
  pending.value = true
  try {
    if (changingName) await props.accountMenu.updateName(name, task.signal)
    else await props.accountMenu.changePassword(fields.currentPassword.value, fields.newPassword.value, task.signal)
    if (request !== task) return
    passwordForm.value?.reset()
    editor.value = ''
    notice.value = changingName ? '이름을 변경했어요.' : '비밀번호를 변경했어요. 다시 로그인해 주세요.'
  } catch (err) {
    if (request !== task) return
    error.value = task.signal.aborted ? '응답이 늦어지고 있어요. 변경 여부를 확인한 후 다시 시도해 주세요.'
      : err instanceof AccountError ? err.message
      : '회원 정보를 변경하지 못했어요. 연결 상태를 확인해 주세요.'
    if (fields) fields.currentPassword.value = ''
  } finally {
    clearTimeout(timeout)
    if (request === task) {
      request = null
      pending.value = false
      await nextTick()
      if (notice.value) (changingName ? nameButton : passwordButton).value?.focus({ preventScroll:true })
      else if (fields) fields.currentPassword.focus()
      else nameInput.value?.focus()
    }
  }
}
</script>

<template>
  <main class="shell my-page">
    <button class="back" type="button" :disabled="locked" @click="emit('home')"><ArrowLeft :size="16"/>기업 탐색으로</button>
    <h1 tabindex="-1" ref="title">마이페이지</h1>
    <div class="layout">
      <section class="panel profile" aria-labelledby="my-profile-title">
        <h2 id="my-profile-title">내 정보</h2>
        <div class="identity">
          <span class="initial" aria-hidden="true">{{ initial }}</span>
          <div class="person">
            <strong>{{ user.name }}</strong>
            <p>{{ user.email }}</p>
          </div>
          <button type="button" class="edit" ref="nameButton" aria-label="이름 변경" title="이름 변경"
            :aria-expanded="editor === 'name'" :disabled="locked" @click="edit('name')">
            <PencilLine :size="16"/>
          </button>
        </div>
        <form v-if="editor === 'name'" novalidate @submit.prevent="save" @keydown.stop @keydown.esc.prevent="edit('')">
          <label>이름
            <input ref="nameInput" type="text" name="name" maxlength="50" required
              autocomplete="name" :disabled="locked" @input="error = ''">
          </label>
          <p v-if="error" role="alert">{{ error }}</p>
          <div class="controls">
            <button type="button" class="btn" :disabled="locked" @click="edit('')">취소</button>
            <button class="btn primary" :disabled="locked">{{ pending ? '저장 중…' : '이름 저장' }}</button>
          </div>
        </form>
        <p v-if="notice" role="status">{{ notice }}</p>
        <div class="session">
          <div><Clock3 :size="17"/>로그인 시간</div>
          <strong>{{ minutes === null ? '확인 중' : minutes ? minutes + '분 남음' : '만료' }}</strong>
          <button type="button" :disabled="locked || !minutes" @click="emit('extend')">로그인 연장</button>
        </div>
        <button v-if="user.passwordEnabled !== false" ref="passwordButton" class="option" type="button" :disabled="locked"
          :aria-expanded="editor === 'password'" @click="edit('password')">
          <KeyRound :size="17"/>비밀번호 변경<ChevronDown class="chevron" :size="16"/>
        </button>
        <form v-if="user.passwordEnabled !== false && editor === 'password'" novalidate ref="passwordForm" @submit.prevent="save"
          @keydown.stop @keydown.esc.prevent="edit('')" @input="error = ''">
          <input type="hidden" name="username" autocomplete="username" :value="user.email">
          <label>현재 비밀번호
            <input name="currentPassword" type="password" autocomplete="current-password" required :disabled="locked">
          </label>
          <label>새 비밀번호
            <input name="newPassword" type="password" autocomplete="new-password" required minlength="8"
              aria-describedby="password-hint" :disabled="locked">
          </label>
          <small id="password-hint">8자 이상, UTF-8 기준 72바이트 이하로 입력해 주세요.</small>
          <label>새 비밀번호 확인
            <input name="confirmation" type="password" autocomplete="new-password" required :disabled="locked">
          </label>
          <small>변경하면 모든 기기에서 다시 로그인해야 해요.</small>
          <p v-if="error" role="alert">{{ error }}</p>
          <div class="controls">
            <button type="button" class="btn" :disabled="locked" @click="edit('')">취소</button>
            <button class="btn primary" :disabled="locked">{{ pending ? '변경 중…' : '비밀번호 저장' }}</button>
          </div>
        </form>
        <div v-if="user.googleLinked" class="option linked">
          <img src="../assets/brands/google.svg" width="20" height="20" alt="">Google 계정 연결됨
        </div>
        <button v-else-if="googleAvailable && user.passwordEnabled !== false" class="option" type="button" :disabled="locked" @click="emit('google')">
          <img src="../assets/brands/google.svg" width="20" height="20" alt="">Google 계정 연결
        </button>
        <button class="option sign-out" type="button" :disabled="locked" @click="emit('logout')">
          <LogOut :size="17"/>로그아웃
        </button>
      </section>
      <div class="panel workspace">
        <div class="sections" role="group" aria-label="마이페이지 메뉴">
          <button type="button" :aria-pressed="section === 'history'" @click="section = 'history'">
            <BriefcaseBusiness :size="18" aria-hidden="true"/>지원 이력
          </button>
          <button type="button" :aria-pressed="section === 'documents'" @click="section = 'documents'">
            <Files :size="18" aria-hidden="true"/>내 문서
          </button>
        </div>
        <MyApplications v-if="section === 'history'" :key="user.userId" embedded :library="library" :disabled="locked"
          @open="(row, guideId) => emit('open', row, guideId)"/>
        <MyDocuments v-else :key="user.userId" :library="library" :disabled="locked"/>
      </div>
    </div>
  </main>
</template>

<style scoped>
.my-page { padding-top:25px; overflow-wrap:anywhere; }
.back,.identity,.option,.session,.session div,.controls { display:flex; align-items:center; gap:9px; }
.back,.person p,.sign-out,small { color:var(--muted); font-size:14px; }
.back:hover,.linked,button.option:hover:not(:disabled) { color:var(--accent); }
h1 { margin:14px 0 22px; outline:none; }
.layout { display:grid; align-items:start; grid-template-columns:minmax(320px, 31%) minmax(0, 1fr); gap:24px; }
.profile { min-width:0; padding:20px 22px 12px; }
.workspace { min-width:0; margin-bottom:40px; }
.sections { display:flex; gap:26px; border-bottom:1px solid var(--line); padding:0 24px; }
.sections button { display:flex; align-items:center; justify-content:center; gap:8px; min-height:60px;
  color:var(--muted); font-size:16px; font-weight:650; border-bottom:3px solid transparent; padding:3px 2px 0; }
.sections button:hover { color:var(--ink); }
.sections button[aria-pressed=true] { color:var(--accent); border-color:currentColor; }
.identity { margin:20px 0; gap:12px; }
.initial,.edit { flex:none; display:grid; place-items:center; }
.initial { width:44px; height:44px; border-radius:50%; color:var(--accent); background:var(--tint);
  font-size:19px; font-weight:700; }
.person { flex:1; min-width:0; }
.person strong { font-size:17px; }
.person p { margin-top:3px; font-size:13px; }
.edit { width:34px; height:34px; border-radius:8px; color:var(--muted); }
.edit:hover { background:var(--page); color:var(--accent); }
.session { flex-wrap:wrap; border-block:1px solid var(--line); padding:17px 0; margin:0 0 8px;
  font-size:14px; font-weight:550; }
.session strong { color:var(--accent); font-variant-numeric:tabular-nums; }
.session button { margin-left:auto; padding:7px 10px; border-radius:8px; color:var(--accent);
  background:var(--tint); font-size:13px; font-weight:650; }
.session button:not(:disabled):hover { box-shadow:inset 0 0 0 1px var(--accent); }
.option { width:100%; min-height:45px; font-size:14px; font-weight:550; }
svg,.option img { flex:none; }
.chevron { margin-left:auto; color:var(--muted); }
[aria-expanded=true] .chevron { transform:rotate(180deg); }
form,label { display:grid; gap:6px; font-size:14px; font-weight:600; }
form { gap:13px; padding:6px 0 16px; }
input { background:var(--page); border:1px solid var(--line); border-radius:8px; padding:10px 12px;
  min-width:0; width:100%; color:var(--ink); font-weight:400; }
small { font-size:12px; font-weight:400; margin-top:-6px; }
.controls { justify-content:flex-end; }
button:disabled { opacity:.55; }
[role=status],[role=alert] { font-size:13px; font-weight:550; }
[role=status] { color:var(--accent); margin-bottom:15px; }
[role=alert] { color:light-dark(#b42318,#ffaaa3); }
@media(max-width:900px) {
  .layout { grid-template-columns:minmax(0,1fr); gap:16px; }
  .profile { padding:16px 18px 10px; }
  .identity { margin:14px 0; }
  .session { padding-block:10px; }
  form { max-width:480px; }
  input { font-size:16px; }
}
@media(max-width:620px) {
  .my-page { padding-top:16px; }
  .sections { padding:0 16px; gap:18px; }
  .sections button { min-height:52px; font-size:15px; }
  h1 { font-size:24px; margin:10px 0 16px; }
  h2 { font-size:17px; }
  .session { gap:6px; }
}
</style>
