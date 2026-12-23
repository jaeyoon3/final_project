<script setup>
import {ref, useId} from 'vue'
import {ArrowUpRight, ChevronDown} from 'lucide-vue-next'
import {toggleTopic} from '../../domain/company/updates.js'

const props=defineProps({items:{type:Array,required:true},report:{type:Object,required:true},label:{type:String,default:'최신 보고서'},openFirst:Boolean})
const id=useId()
const expanded=ref(new Set(props.openFirst?[0]:[]))
</script>

<template>
  <section class="interests" :aria-labelledby="id+'-title'">
    <div class="heading">
      <h3 :id="id+'-title'">{{label}}의 주요 주제</h3>
      <span>접수 {{report.publishedOn}}</span>
    </div>
    <div class="row" v-for="(item,i) of items" :key="i">
      <h4>
        <button type="button" :id="id+'-button-'+i" :aria-controls="id+'-panel-'+i"
          :aria-expanded="expanded.has(i)" @click="toggleTopic(expanded,i)">
          {{item.topic}} <ChevronDown :size="16" aria-hidden="true"/>
        </button>
      </h4>
      <div v-show="expanded.has(i)" role="region" :id="id+'-panel-'+i" :aria-labelledby="id+'-button-'+i" class="excerpt">
        <p>{{item.quote}}</p>
        <a :href="report.sourceUrl" target="_blank" rel="noopener noreferrer">{{item.section}} <ArrowUpRight :size="14" aria-hidden="true"/></a>
      </div>
    </div>
  </section>
</template>

<style scoped>
.interests{min-width:0;margin-top:15px;padding:15px 18px 4px;border-radius:12px;background:var(--page);color:var(--ink)}
.heading{display:flex;gap:5px 10px;align-items:baseline;flex-wrap:wrap;padding-bottom:11px}
.heading h3{font-size:14px;font-weight:680;word-break:keep-all}
.heading span{font-size:12px;color:var(--muted)}
.row{border-top:1px solid var(--line)}
.row h4{margin:0}
.row button{display:flex;align-items:center;justify-content:space-between;gap:12px;width:100%;text-align:left;padding:9px 0;min-height:44px;font-weight:650;font-size:17px;line-height:1.5;color:var(--ink);overflow-wrap:anywhere;outline-offset:2px}
.row button svg{color:var(--muted);flex:none}
.row button:is(:hover,[aria-expanded=true]),.row button[aria-expanded=true] svg{color:var(--accent)}
.row button[aria-expanded=true] svg{transform:rotate(180deg)}
.excerpt{padding:0 24px 14px 0;word-break:keep-all;overflow-wrap:anywhere}
.excerpt p{font-size:14px;line-height:1.7}
.excerpt a{display:inline-flex;align-items:center;gap:4px;max-width:100%;margin-top:8px;color:var(--accent);font-size:13px;line-height:1.55}
.excerpt a svg{flex:none}
@media(max-width:560px){.interests{padding:13px 13px 3px}.excerpt{padding-right:0}}
@media(prefers-reduced-motion:no-preference){
.row button svg{transition:transform .17s ease}
.excerpt{animation:show-quote .16s ease-out}
@keyframes show-quote{from{opacity:.25;transform:translateY(-3px)}to{opacity:1;transform:translateY(0)}}
}
</style>
