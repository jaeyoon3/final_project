<script setup>
defineProps({
  kind: { type: String, default: 'text', validator: value => ['monthly', 'rows', 'text'].includes(value) },
  rows: Number,
})
</script>

<template>
  <div class="loading-skeleton" :class="'skeleton-' + kind" aria-hidden="true">
    <template v-if="kind === 'monthly'">
      <div v-for="m in 12" :key="m" class="bar-slot"><i/><i/></div>
    </template>
    <template v-else-if="kind === 'rows'">
      <div v-for="n in rows ?? 10" :key="n" class="filing-slot"><i/><i/></div>
    </template>
    <template v-else><i v-for="n in rows ?? 3" :key="n"/></template>
  </div>
</template>

<style scoped>
.loading-skeleton{min-width:0;pointer-events:none}
i{display:block;background:var(--line);border-radius:4px;height:12px}
@media(prefers-reduced-motion:no-preference){
  .loading-skeleton{animation:breathe 1.1s ease-in-out infinite alternate}
  @keyframes breathe{from{opacity:.54}to{opacity:1}}
}
.skeleton-text{display:grid;gap:10px}
.skeleton-text i:last-child:not(:first-child){width:64%}
.filing-slot{display:grid;align-items:center;min-height:var(--row-height,51px);grid-template-columns:22% 1fr;gap:18px;border-top:1px solid var(--line)}
.filing-slot i:first-child{width:52%}
.filing-slot i:last-child{width:68%}
.filing-slot:nth-child(3n) i:last-child{width:48%}
.skeleton-monthly{display:grid;grid-area:1/1/-1/-1;grid-template-columns:repeat(12,minmax(0,1fr));height:200px;gap:2%}
.bar-slot{display:flex;flex-direction:column;align-items:center;justify-content:flex-end;gap:10px}
.bar-slot i:first-child{width:72%;max-width:54px;height:50%;border-radius:5px 5px 0 0}
.bar-slot:nth-child(2n) i:first-child{height:65%}
.bar-slot:nth-child(3n) i:first-child{height:38%}
.bar-slot i:last-child{width:min(24px,75%);height:10px}
@media(max-width:640px){
  .filing-slot{grid-template-columns:1fr;gap:0;padding-block:4px}
  .filing-slot i:first-child{width:31%}
}
@media(max-width:480px){
  .skeleton-monthly{height:294px;grid-template-columns:repeat(6,minmax(0,1fr));grid-template-rows:repeat(2,1fr);gap:14px 6px}
}
</style>
