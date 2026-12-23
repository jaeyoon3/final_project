<script setup>
import { computed } from 'vue'
import { ArrowUpRight, ChevronDown } from 'lucide-vue-next'
import { checkedReports } from '../../domain/company/reportPeriods.js'

const props = defineProps({ response:Object, reports:Array, openFirst:Boolean })
const targets = computed(() => checkedReports(props.response, props.reports))
const rows = computed(() => [{ report:props.response.current, label:'기준' }, ...targets.value])
</script>

<template>
  <details v-if="targets.length" class="coverage" :open="openFirst">
    <summary>
      <strong>비교한 보고서 {{targets.length}}건</strong>
      <span>기준 보고서 접수 {{response.current.publishedOn}}</span>
      <ChevronDown :size="15" aria-hidden="true"/>
    </summary>
    <ul>
      <li v-for="{report,label} in rows" :key="report.rceptNo">
        <span>{{label}}</span>
        <a :href="report.sourceUrl" target="_blank" rel="noopener noreferrer">
          {{report.title}} <ArrowUpRight :size="13" aria-hidden="true"/>
          <small>접수 {{report.publishedOn}}</small>
        </a>
      </li>
    </ul>
  </details>
</template>

<style scoped>
.coverage{margin-top:10px;color:var(--muted);font-size:13px}
summary{display:flex;align-items:center;gap:9px;min-height:36px;list-style:none;cursor:pointer;width:fit-content}
summary::-webkit-details-marker{display:none}
summary strong{color:var(--ink);font-weight:620}
summary:hover strong,a{color:var(--accent)}
summary span,small{font-size:12px;color:var(--muted)}
details[open] summary svg{transform:rotate(180deg)}
ul{list-style:none;margin:0;padding:4px 12px;border-left:2px solid var(--line)}
li{display:grid;grid-template-columns:65px minmax(0,1fr);align-items:baseline;padding:4px 0}
a{display:flex;align-items:center;flex-wrap:wrap;gap:2px 6px;overflow-wrap:anywhere}
a:hover{text-decoration:underline}
@media(max-width:480px){summary span{display:none}small{flex-basis:100%}li{padding-block:6px}}
</style>
