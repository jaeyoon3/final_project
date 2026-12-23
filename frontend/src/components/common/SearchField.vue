<script setup>
import { ref } from 'vue'
import { Search, X } from 'lucide-vue-next'

defineProps({ label: String, placeholder: String, disabled: Boolean, autofocus: Boolean })
defineEmits(['enter'])
const query = defineModel({ type: String, required: true })
const input = ref(null)
const focus = () => input.value?.focus()
function clear() {
  query.value = ''
  focus()
}
defineExpose({ focus })
</script>

<template>
  <div class="search-field">
    <Search :size="18" aria-hidden="true"/>
    <input ref="input" :autofocus="autofocus" :disabled="disabled" :value="query" @input="query=$event.target.value" type="search" autocomplete="off"
      :aria-label="label" :placeholder="placeholder" @keydown.esc="clear" @keydown.enter="$emit('enter',$event)"/>
    <button v-if="query" type="button" class="icon" :disabled="disabled" aria-label="검색어 지우기" @click="clear">
      <X :size="16" aria-hidden="true"/>
    </button>
  </div>
</template>

<style scoped>
.search-field{display:flex;align-items:center;gap:9px;flex:1;min-width:0;height:var(--control-height);padding:0 8px 0 13px;border:1px solid var(--line);border-radius:var(--control-radius);background:var(--page);color:var(--muted)}
.search-field:focus-within{border-color:var(--accent);box-shadow:0 0 0 3px var(--tint)}
input{flex:1;min-width:0;height:100%;font-size:14px;background:none;color:var(--ink);border:0;outline:none;appearance:none}
input::placeholder{color:var(--muted)}
input::-webkit-search-cancel-button{display:none}
@media(max-width:760px){input{font-size:16px}input::placeholder{font-size:13px}}
</style>
