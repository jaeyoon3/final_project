<script setup>
defineProps({ columns: { type: Number, required: true } })
</script>

<template>
  <!-- JobGrass owns the same five-row grid for both states. Empty inline
       marks have no default block height while styles are being replaced. -->
  <div class="skeleton-grass" aria-hidden="true">
    <span v-for="day in columns * 5" :key="day"/>
  </div>
</template>

<style scoped>
.skeleton-grass{pointer-events:none}
.skeleton-grass span{aspect-ratio:1;min-width:0;border-radius:3px;background:var(--line)}
@media(prefers-reduced-motion:no-preference){
  .skeleton-grass{animation:breathe 1.1s ease-in-out infinite alternate}
  @keyframes breathe{from{opacity:.54}to{opacity:1}}
}
</style>
