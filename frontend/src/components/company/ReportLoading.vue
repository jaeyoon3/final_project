<script setup>
import LoadingSkeleton from '../common/LoadingSkeleton.vue'
</script>

<template>
  <div class="report-loading" aria-hidden="true">
    <div class="subjects">
      <LoadingSkeleton :rows="1" class="caption"/>
      <LoadingSkeleton kind="rows" :rows="3"/>
    </div>
    <LoadingSkeleton :rows="1" class="filters"/>
    <LoadingSkeleton kind="rows" :rows="2"/>
  </div>
</template>

<style scoped>
.subjects{margin-top:15px;border-radius:12px;padding:15px 18px 4px;background:var(--page);--row-height:45px}
.caption{width:min(50%,225px);margin-bottom:15px}
.filters{margin:25px 0;width:min(76%,290px)}
</style>
