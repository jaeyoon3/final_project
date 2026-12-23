<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ChevronDown, Clock3, KeyRound, LogOut, PencilLine } from 'lucide-vue-next'
import BaseCard from '../common/BaseCard.vue'
import ProfileEditor from './ProfileEditor.vue'

const props = defineProps({ user:Object, accountMenu:Object, expiresAt:Number, disabled:Boolean })
const emit = defineEmits(['extend', 'logout', 'google', 'pending', 'edit'])
const nameButton = ref(null), passwordButton = ref(null)
const editor = ref(''), notice = ref('')
const initial = computed(() => Array.from(props.user.name.trim())[0]?.toUpperCase())
// The account session already updates this value on minute boundaries and tab visibility changes.
const minutes = computed(() => props.expiresAt ? props.accountMenu.remaining ?? null : null)
const googleAvailable = ref(false)
const configRequest = new AbortController()

onMounted(async () => {
  if (props.user.googleLinked || props.user.passwordEnabled === false) return
  try {
    const result = await fetch('/api/auth/google/config', { credentials:'omit', cache:'no-store', signal:configRequest.signal })
    if (result.ok) googleAvailable.value = !!(await result.json()).clientId?.trim()
  } catch { /* The optional provider is unavailable. */ }
})
onBeforeUnmount(() => configRequest.abort())

function closeEditor(message = '') {
  const button = editor.value === 'name' ? nameButton : passwordButton
  editor.value = ''
  notice.value = message
  nextTick(() => button.value?.focus({ preventScroll:true }))
}
function edit(target) {
  if (props.disabled) return
  emit('edit')
  if (!target || target === editor.value) return closeEditor()
  notice.value = ''
  editor.value = target
}
</script>

<template>
  <BaseCard class="profile" aria-labelledby="my-profile-title">
    <h2 id="my-profile-title">내 정보</h2>
    <div class="identity">
      <span class="initial" aria-hidden="true">{{ initial }}</span>
      <div class="person">
        <strong>{{ user.name }}</strong>
        <p>{{ user.email }}</p>
      </div>
      <button type="button" class="edit" ref="nameButton" aria-label="이름 변경" title="이름 변경"
        :aria-expanded="editor === 'name'" :disabled="disabled" @click="edit('name')">
        <PencilLine :size="16"/>
      </button>
    </div>
    <ProfileEditor v-if="editor === 'name'" changing-name :user="user" :account-menu="accountMenu"
      :disabled="disabled" @pending="emit('pending',$event)" @saved="closeEditor" @cancel="edit('')"/>
    <p v-if="notice" role="status">{{ notice }}</p>
    <div class="session">
      <div><Clock3 :size="17"/>로그인 시간</div>
      <strong>{{ minutes === null ? '확인 중' : minutes ? minutes + '분 남음' : '만료' }}</strong>
      <button type="button" :disabled="disabled || !minutes" @click="emit('extend')">로그인 연장</button>
    </div>
    <button v-if="user.passwordEnabled !== false" ref="passwordButton" class="option" type="button" :disabled="disabled"
      :aria-expanded="editor === 'password'" @click="edit('password')">
      <KeyRound :size="17"/>비밀번호 변경<ChevronDown class="chevron" :size="16"/>
    </button>
    <ProfileEditor v-if="user.passwordEnabled !== false && editor === 'password'" :user="user"
      :account-menu="accountMenu" :disabled="disabled" @pending="emit('pending',$event)"
      @saved="closeEditor" @cancel="edit('')"/>
    <div v-if="user.googleLinked" class="option linked">
      <img src="../../assets/brands/google.svg" width="20" height="20" alt="">Google 계정 연결됨
    </div>
    <button v-else-if="googleAvailable && user.passwordEnabled !== false" class="option" type="button" :disabled="disabled" @click="emit('google')">
      <img src="../../assets/brands/google.svg" width="20" height="20" alt="">Google 계정 연결
    </button>
    <button class="option sign-out" type="button" :disabled="disabled" @click="emit('logout')">
      <LogOut :size="17"/>로그아웃
    </button>
  </BaseCard>
</template>

<style scoped>
.profile { min-width:0; padding:20px 22px 12px; }
.identity,.option,.session,.session div { display:flex; align-items:center; gap:9px; }
.person p,.sign-out { color:var(--muted); font-size:14px; }
.linked,button.option:hover:not(:disabled) { color:var(--accent); }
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
button:disabled { opacity:.55; }
[role=status] { font-size:13px; font-weight:550; color:var(--accent); margin-bottom:15px; }
@media(max-width:900px) {
  .profile { padding:16px 18px 10px; }
  .identity { margin:14px 0; }
  .session { padding-block:10px; }
}
@media(max-width:620px) {
  h2 { font-size:17px; }
  .session { gap:6px; }
}
</style>
