<script setup>
import { ArrowLeft } from 'lucide-vue-next'
</script>

<template>
  <button type="button" class="back-link"><ArrowLeft :size="16" aria-hidden="true"/><slot/></button>
</template>

<style scoped>
.back-link{display:inline-flex;align-items:center;gap:6px;min-height:32px;color:var(--muted);font-size:14px;font-weight:600}
.back-link:is(:hover,:focus-visible){color:var(--accent)}
</style>
