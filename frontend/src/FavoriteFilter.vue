<script setup>
import { computed } from 'vue'

const props = defineProps({
  companies: { type:Array, required:true },
  modelValue: { type:Array, required:true }
})
const emit = defineEmits(['update:modelValue'])
const selected = computed(() => new Set(props.modelValue))
const repeatedNames = computed(() => {
  const seen = new Set(), repeated = new Set()
  for (const {name} of props.companies) {
    if (seen.has(name)) repeated.add(name)
    seen.add(name)
  }
  return repeated
})

function toggle(id) {
  const next = new Set(selected.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  emit('update:modelValue', [...next])
}
</script>

<template>
  <div class="favorites-filter" role="group" aria-label="관심 기업 선택">
    <button type="button" aria-label="관심 기업 전체" :aria-pressed="!selected.size"
      @click="emit('update:modelValue', [])">전체</button>
    <button v-for="company in companies" :key="company.companyId" type="button"
      :title="company.name+' · '+company.corpCode"
      :aria-label="company.name+' · '+company.corpCode"
      :aria-pressed="selected.has(company.companyId)" @click="toggle(company.companyId)">
      <svg width="14" height="14" viewBox="0 0 16 16" aria-hidden="true" fill="none"
        stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
        <path v-if="selected.has(company.companyId)" d="M2.5 8.5 6 12 13.5 4.5"/>
        <path v-else d="M3 8H13M8 3V13"/>
      </svg>
      <span>{{company.name}}</span>
      <small v-if="repeatedNames.has(company.name)">{{company.corpCode}}</small>
    </button>
    <span class="selection" role="status">{{selected.size ? selected.size+'곳 선택' : '여러 기업 선택 가능'}}</span>
  </div>
</template>

<style scoped>
.favorites-filter{display:flex;flex-wrap:wrap;align-items:center;gap:7px;margin:10px -5px 0;
  padding:5px;max-height:155px;overflow:auto;font-size:13px}
button{display:inline-flex;align-items:center;gap:5px;max-width:100%;min-height:31px;
  border:1px solid var(--line);border-radius:9px;padding:5px 10px;font-weight:600;overflow-wrap:anywhere}
button[aria-pressed=true]{background:var(--tint);color:var(--accent);border-color:transparent}
button:is(:hover,:focus-visible){border-color:var(--accent)}
svg,small{flex:none}
small,.selection{color:var(--muted);font-size:12px;font-variant-numeric:tabular-nums}
.selection{margin-left:3px}
@media(max-width:640px){button{min-height:38px}}
</style>
