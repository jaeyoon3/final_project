<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { AccountError } from '../../api/account.js'
import BaseButton from '../common/BaseButton.vue'

const props = defineProps({ user:Object, accountMenu:Object, changingName:Boolean, disabled:Boolean })
const emit = defineEmits(['cancel', 'saved', 'pending'])
const form = ref(null), error = ref(''), pending = ref(false)
let request

onMounted(() => {
  const fields = form.value.elements
  if (props.changingName) {
    fields.name.value = props.user.name
    fields.name.select()
  } else fields.currentPassword.focus()
})
onBeforeUnmount(() => {
  // A successful password change must invalidate the session even if the user left this page.
  if (props.changingName) request?.abort()
  request = null
  form.value.reset()
})

function invalid(field, message) {
  error.value = message
  field.focus()
}
async function save() {
  if (props.disabled || pending.value) return
  const fields = form.value.elements
  const { currentPassword, newPassword, confirmation } = fields
  const name = fields.name?.value.trim()
  error.value = ''
  if (props.changingName) {
    if (!name || name.length > 50) return invalid(fields.name, '이름을 1~50자로 입력해 주세요.')
    if (name === props.user.name) return invalid(fields.name, '현재 이름과 다른 이름을 입력해 주세요.')
  } else {
    if (!currentPassword.value.trim()) return invalid(currentPassword, '현재 비밀번호를 입력해 주세요.')
    if (!newPassword.value.trim() || newPassword.value.length < 8)
      return invalid(newPassword, '새 비밀번호를 8자 이상 입력해 주세요.')
    if (new TextEncoder().encode(newPassword.value).length > 72)
      return invalid(newPassword, '새 비밀번호를 72바이트 이내로 줄여 주세요.')
    if (newPassword.value === currentPassword.value)
      return invalid(newPassword, '현재 비밀번호와 다른 비밀번호를 입력해 주세요.')
    if (newPassword.value !== confirmation.value) return invalid(confirmation, '새 비밀번호가 일치하지 않아요. 다시 확인해 주세요.')
  }
  const task = request = new AbortController()
  const timeout = setTimeout(() => task.abort(), 15000)
  pending.value = true
  emit('pending', true)
  try {
    if (props.changingName) await props.accountMenu.updateName(name, task.signal)
    else await props.accountMenu.changePassword(currentPassword.value, newPassword.value, task.signal)
    if (request === task) emit('saved', props.changingName ? '이름을 변경했어요.' : '비밀번호를 변경했어요. 다시 로그인해 주세요.')
  } catch (err) {
    if (request !== task) return
    error.value = task.signal.aborted ? '응답이 늦어지고 있어요. 변경 여부를 확인한 후 다시 시도해 주세요.'
      : err instanceof AccountError ? err.message : '회원 정보를 변경하지 못했어요. 연결 상태를 확인해 주세요.'
    if (currentPassword) currentPassword.value = ''
  } finally {
    clearTimeout(timeout)
    if (request === task) {
      request = null
      pending.value = false
      emit('pending', false)
      if (error.value) await nextTick(() => (fields.name || currentPassword)?.focus())
    }
  }
}
</script>

<template>
  <form ref="form" novalidate @submit.prevent="save" @keydown.stop
    @keydown.esc.prevent="!disabled && emit('cancel')" @input="error = ''">
    <label v-if="changingName">이름
      <input type="text" name="name" maxlength="50" required autocomplete="name" :disabled="disabled">
    </label>
    <template v-else>
      <input type="hidden" name="username" autocomplete="username" :value="user.email">
      <label>현재 비밀번호
        <input name="currentPassword" type="password" autocomplete="current-password" required :disabled="disabled">
      </label>
      <label>새 비밀번호
        <input name="newPassword" type="password" autocomplete="new-password" required minlength="8"
          aria-describedby="password-hint" :disabled="disabled">
      </label>
      <small id="password-hint">8자 이상, UTF-8 기준 72바이트 이하로 입력해 주세요.</small>
      <label>새 비밀번호 확인
        <input name="confirmation" type="password" autocomplete="new-password" required :disabled="disabled">
      </label>
      <small>변경하면 모든 기기에서 다시 로그인해야 해요.</small>
    </template>
    <p v-if="error" role="alert">{{ error }}</p>
    <div class="controls">
      <BaseButton :disabled="disabled" @click="emit('cancel')">취소</BaseButton>
      <BaseButton primary type="submit" :disabled="disabled">
        {{ changingName ? (pending ? '저장 중…' : '이름 저장') : (pending ? '변경 중…' : '비밀번호 저장') }}
      </BaseButton>
    </div>
  </form>
</template>

<style scoped>
form,label { display:grid; gap:6px; font-size:14px; font-weight:600; }
form { gap:13px; padding:6px 0 16px; }
input { background:var(--page); border:1px solid var(--line); border-radius:8px; padding:10px 12px;
  min-width:0; width:100%; color:var(--ink); font-weight:400; }
small { color:var(--muted); font-size:12px; font-weight:400; margin-top:-6px; }
.controls { display:flex; align-items:center; gap:9px; justify-content:flex-end; }
button:disabled { opacity:.55; }
[role=alert] { font-size:13px; font-weight:550; color:light-dark(#b42318,#ffaaa3); }
@media(max-width:900px) {
  form { max-width:480px; }
  input { font-size:16px; }
}
</style>
