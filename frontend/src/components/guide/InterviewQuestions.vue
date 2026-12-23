<script setup>
import {ChevronDown,MessagesSquare} from 'lucide-vue-next'
import BaseCard from '../common/BaseCard.vue'
import GuideContext from './GuideContext.vue'

defineProps({questions:{type:Array,required:true}})
</script>

<template>
  <BaseCard v-if="questions.length" class="questions">
    <h3><MessagesSquare :size="18" aria-hidden="true"/>면접 연습 질문</h3>
    <article v-for="(q,i) in questions" :key="q.id">
      <h4>{{i+1}}. {{q.question}}</h4>
      <GuideContext v-bind="q.context"/>
      <p v-if="q.intent" class="intent"><strong>질문 의도</strong> {{q.intent}}</p>
      <div v-if="q.answerGuide" class="answer">
        <strong>답변 방향</strong>
        <p>{{q.answerGuide}}</p>
      </div>
      <details v-if="q.evidence?.length">
        <summary>답변에 활용할 근거 <ChevronDown :size="15" aria-hidden="true"/></summary>
        <blockquote v-for="e in q.evidence" :key="e.id">
          <strong v-if="e.page">PDF {{e.page}}쪽 · </strong>{{e.quote}}
        </blockquote>
      </details>
    </article>
  </BaseCard>
</template>

<style scoped>
.questions{padding:22px 25px;overflow-wrap:anywhere}
h3,summary{display:flex;align-items:center;gap:7px}
h3{font-size:17px;margin-bottom:18px}
h4{font-size:16px;line-height:1.6;margin:0 0 8px}
article+article{margin-top:22px;padding-top:18px;border-top:1px solid var(--line)}
p{line-height:1.65;white-space:pre-line}
strong,.intent{font-size:14px}
.intent strong{margin-right:6px}
.answer{background:var(--tint);padding:12px 16px;border-radius:10px;margin-top:12px}
.answer p{margin-top:4px}
svg,summary,.answer strong{color:var(--accent)}
summary{cursor:pointer;list-style:none;font-size:13px;font-weight:650;margin-top:10px}
details[open]>summary svg{transform:rotate(180deg)}
blockquote{font-size:13px;line-height:1.65;white-space:pre-wrap;margin:10px 0 0;padding:10px 14px;background:var(--page);border-radius:8px}
@media(max-width:640px){.questions{padding:16px}}
</style>
