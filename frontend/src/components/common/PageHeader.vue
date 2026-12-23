<script setup>
import { ref } from 'vue'

defineProps({ title: String, count: String, centered: Boolean, stackActions: Boolean })
const heading = ref(null)
defineExpose({ focus: options => heading.value?.focus(options) })
</script>

<template>
  <div class="page-heading" :class="{ centered, 'stack-actions': stackActions }">
    <div v-if="$slots.navigation" class="page-navigation"><slot name="navigation"/></div>
    <div class="page-row">
      <slot name="leading"/>
      <div class="page-identity">
        <div class="page-title">
          <h1 v-if="title" ref="heading" tabindex="-1">{{ title }}</h1>
          <h1 v-else ref="heading" tabindex="-1"><slot name="title"/></h1>
          <span v-if="count" class="count" aria-live="polite" aria-atomic="true">{{ count }}</span>
        </div>
        <slot name="subtitle"/>
      </div>
      <slot name="actions"/>
    </div>
    <slot/>
  </div>
</template>

<style scoped>
.page-heading{padding-block:var(--page-top) var(--page-gap)}
.page-heading:has(> .page-navigation){padding-top:8px}
.page-navigation,.page-row,.page-title{display:flex;align-items:center;gap:12px}
.page-navigation{justify-content:space-between;margin-bottom:4px}
.page-row{min-height:var(--control-height)}
.page-identity{min-width:0;flex:1}
.page-title{gap:9px}
h1{min-width:0;font-size:var(--title-size);line-height:1.3;font-weight:760;letter-spacing:-.035em;outline:none}
.count{flex:none;font-size:14px;font-weight:650;color:var(--accent);background:var(--tint);border-radius:9px;padding:2px 8px}
.centered{text-align:center;text-wrap:balance;word-break:keep-all}
.centered .page-title{justify-content:center}
@media(max-width:760px){
  .page-heading:has(> .page-navigation){padding-top:4px}
  .page-row{gap:8px}
  .stack-actions .page-row{display:grid;grid-template-columns:minmax(0,1fr);gap:14px}
}
</style>
