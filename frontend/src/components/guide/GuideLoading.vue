<script setup>
import LoadingSkeleton from '../common/LoadingSkeleton.vue'
</script>

<template>
  <main class="shell guide-loading">
    <span role="status">저장한 분석을 불러오고 있어요.</span>
    <LoadingSkeleton kind="text" :rows="3"/>
  </main>
</template>

<style scoped>
.guide-loading{display:grid;gap:16px;padding-top:48px;color:var(--muted)}
</style>
