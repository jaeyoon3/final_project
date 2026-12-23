<script setup>
import { computed, onMounted, ref } from 'vue'
import { X } from 'lucide-vue-next'
import BaseButton from '../common/BaseButton.vue'

const props = defineProps({ doc:Object, action:String, busy:Boolean, error:String })
const emit = defineEmits(['cancel', 'error', 'save'])
const deleting = computed(() => props.action === 'delete')
const form = ref(null), input = ref(null)
const draft = ref(props.doc.fileName.replace(/\.pdf$/i, ''))

onMounted(() => {
  if (input.value) {
    input.value.focus()
    input.value.select()
  } else form.value.querySelector('button')?.focus()
})

function submit() {
  if (props.busy) return
  if (deleting.value) return emit('save')
  const base = draft.value.trim().replace(/\.pdf$/i, '').trim()
  if (!base || /^[.]+$/.test(base) || /[\\/:*?"<>|\u0000-\u001f]/.test(base) || base.length > 251)
    return emit('error', '이름은 1~251자로 입력해 주세요. 경로와 파일 특수문자는 사용할 수 없어요.')
  const fileName = base + '.pdf'
  if (fileName === props.doc.fileName) return emit('cancel')
  emit('save', fileName)
}
</script>

<template>
  <form ref="form" @submit.prevent="submit" @keydown.stop @keydown.esc.prevent="!busy && emit('cancel')">
    <p v-if="deleting" class="delete-question"><strong>{{ doc.fileName }}</strong> 파일을 삭제할까요? 삭제한 PDF는 복구할 수 없어요.</p>
    <label v-else class="filename">
      <input ref="input" v-model="draft" aria-label="새 문서 이름" autocomplete="off" :disabled="busy" maxlength="255" @input="emit('error','')">
      <span>.pdf</span>
    </label>
    <p v-if="error" role="alert">{{ error }}</p>
    <div class="confirm">
      <BaseButton :disabled="busy" @click="emit('cancel')"><X :size="15"/>취소</BaseButton>
      <BaseButton type="submit" :primary="!deleting" :class="{remove:deleting}" :disabled="busy">
        {{ deleting ? '문서 삭제' : '이름 저장' }}
      </BaseButton>
    </div>
  </form>
</template>

<style scoped>
form { font-size:14px; padding:14px; border-radius:10px; background:var(--page); margin-bottom:16px; }
.delete-question { overflow-wrap:anywhere; line-height:1.6; }
.filename,.confirm { display:flex; align-items:center; gap:8px; }
.filename { background:var(--panel); color:var(--muted); padding:0 12px; border:1px solid var(--line); border-radius:9px; }
.filename:focus-within { border-color:var(--accent); }
.filename input { min-width:0; width:100%; height:38px; font-size:14px; background:transparent; border:0; outline:none; color:var(--ink); }
[role=alert] { margin:12px 0; font-size:13px; color:var(--danger); }
.confirm { justify-content:flex-end; margin-top:12px; }
.remove,.remove:not(:disabled):hover { background:#b42318; color:white; border-color:#b42318; }
button:disabled { opacity:.45; }
@media(max-width:620px) { .filename input { font-size:16px; } }
</style>
