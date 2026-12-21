<script setup>
import {ArrowUpRight} from 'lucide-vue-next'
defineProps({focus:{type:Object,required:true},expanded:Boolean})
</script>
<template>
  <div class="focus-panel reveal">
    <small>직무와 연결해 볼 변화</small>
    <h3>{{focus.item.topic}} <span>· {{focus.item.description}}</span></h3>
    <p>{{focus.idea}}</p>
    <details :open="expanded">
      <summary>공시 근거 · {{focus.item.section}}</summary>
      <div class="quotes">
        <div v-for="side in ['previous','current']" :key="side">
          <a :href="focus[side].sourceUrl" target="_blank" rel="noopener noreferrer">{{focus[side].publishedOn}} {{focus[side].title}} <ArrowUpRight :size="14"/></a>
          <p><small v-if="(side==='previous' && focus.item.kind==='ADDED') || (side==='current' && focus.item.kind==='REMOVED')">같은 항목의 문맥 · </small>{{side==='previous'?focus.item.previousQuote:focus.item.currentQuote}}</p>
        </div>
      </div>
    </details>
  </div>
</template>
<style scoped>
.focus-panel{padding:14px 16px;border-radius:12px;background:color-mix(in srgb,var(--tint) 55%,var(--panel));line-height:1.6}
small,a{font-size:13px;color:var(--accent);font-weight:650}
h3{font-size:17px;margin:3px 0 5px;line-height:1.4}
details{margin-top:8px;font-size:13px}
summary{cursor:pointer;color:var(--muted)}
.quotes div{margin-top:10px}a{display:inline-flex;gap:4px;align-items:center}
.quotes p{margin:3px 0 0}
</style>
