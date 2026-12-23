<script setup>
import { ArrowUpRight, ChevronDown } from 'lucide-vue-next'
defineProps({result:Object, interview:Boolean})
const sourceTypes={PERIODIC:'정기보고서',OTHER:'주요 공시',MIXED:'정기보고서 · 주요 공시'}
</script>

<template>
  <details v-if="result.sources.length" class="sources">
    <summary>분석한 공시 {{result.sources.length}}건 <ChevronDown :size="14" aria-hidden="true"/></summary>
    <ul>
      <li v-for="source in result.sources" :key="source.rceptNo">
        <a :href="source.sourceUrl" target="_blank" rel="noopener noreferrer">
          {{source.publishedOn}} · {{source.title}} <ArrowUpRight :size="14" aria-hidden="true"/>
        </a>
      </li>
    </ul>
  </details>
  <p v-if="result.status==='NO_SOURCE'" class="notice">분석할 수 있는 공시 원문이 없어요. 다른 연도를 선택해 보세요.</p>
  <p v-else-if="result.status==='NO_INSIGHT'" class="notice">확인한 원문에서 이 주제를 뒷받침할 내용을 찾지 못했어요.</p>
  <div v-else class="results">
    <small>{{sourceTypes[result.sourceType]}} 발췌 · {{result.reused?'저장된 분석':'새로 분석한 결과'}}</small>
    <article v-for="(item,index) in result.items" :key="item.rceptNo+'-'+index">
      <p v-if="interview" class="question"><b>연습 질문</b> {{item.question}}</p>
      <p>{{item.summary}}</p>
      <p v-if="!interview" class="question"><b>더 확인할 점</b> {{item.question}}</p>
      <a :href="item.sourceUrl" target="_blank" rel="noopener noreferrer">
        {{item.publishedOn}} · {{item.title}} <ArrowUpRight :size="14" aria-hidden="true"/>
      </a>
      <details>
        <summary>근거 보기 <ChevronDown :size="14" aria-hidden="true"/></summary>
        <small>{{item.section}}</small>
        <blockquote>{{item.quote}}</blockquote>
      </details>
    </article>
  </div>
</template>

<style scoped>
.results,.notice{margin-top:12px;line-height:1.65;word-break:keep-all;overflow-wrap:anywhere}
.notice,small{color:var(--muted);font-size:13px}
article{background:var(--page);border-radius:10px;margin-top:8px;padding:12px 14px}
.question{font-weight:580}
.question b{color:var(--accent);margin-right:6px}
p+p{margin-top:6px}
a,summary{display:inline-flex;align-items:center;gap:5px;color:var(--accent);font-size:13px;cursor:pointer;list-style:none}
a{margin:6px 12px 0 0}
a svg{flex-shrink:0}
a:hover{text-decoration:underline}
article details{display:inline}
.sources{margin-top:10px}
.sources summary{font-weight:650}
.sources ul{list-style:none;margin:4px 0;padding:0 0 0 10px;border-left:2px solid var(--line);overflow-wrap:anywhere}
summary::-webkit-details-marker{display:none}
details[open] svg{transform:rotate(180deg)}
small{display:block}
details small{margin-top:8px}
blockquote{margin:4px 0 0;padding-left:10px;border-left:2px solid var(--line);font-size:13px}
</style>
