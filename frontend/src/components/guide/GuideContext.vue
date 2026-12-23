<script setup>
import {ref} from 'vue'
import {ChevronDown} from 'lucide-vue-next'
import CompanyEvidence from './CompanyEvidence.vue'

defineProps({issue:Object,experience:Object,roleOnly:Boolean})
// Several questions and suggestions may refer to the same long report.
const expanded=ref(false)
</script>

<template>
  <div v-if="issue||roleOnly||experience?.title" class="context">
    <details v-if="issue" @toggle="expanded=$event.target.open">
      <summary :aria-label="issue.title+' 기업 근거 보기'">
        <strong>기업 이슈</strong><span>{{issue.title}}</span><ChevronDown :size="15" aria-hidden="true"/>
      </summary>
      <div class="source">
        <p v-if="issue.sourcePhrase"><strong>기업 자료 인용</strong> “{{issue.sourcePhrase}}”</p>
        <p>{{issue.roleRelevance}}</p>
        <template v-if="expanded">
          <CompanyEvidence v-for="e in issue.evidence" :key="e.id" :quote="e.quote"/>
        </template>
      </div>
    </details>
    <p v-if="experience?.title||roleOnly" class="experience">
      <strong>{{roleOnly?'직무 중심 연습':'연결 경험'}}</strong><span>{{experience?.title}}</span>
    </p>
  </div>
</template>

<style scoped>
.context{font-size:14px;line-height:1.6;margin:8px 0 12px;overflow-wrap:anywhere}
summary,.experience{display:flex;gap:8px;align-items:baseline}
summary{cursor:pointer;list-style:none;color:var(--accent);font-weight:600}
summary:hover span{text-decoration:underline;text-underline-offset:3px}
strong,svg{flex:none}
span{min-width:0}
svg{align-self:center}
details[open] svg{transform:rotate(180deg)}
.experience{color:var(--muted)}
details+.experience{margin-top:3px}
.source{margin:8px 0 12px}
.source>p+p{margin-top:4px}
</style>
