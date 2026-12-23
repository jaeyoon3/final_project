<script setup>
import { ArrowUpRight, ChevronDown } from 'lucide-vue-next'

defineProps({panelId:String,pair:Object,result:Object,expanded:Boolean,deep:Boolean})
</script>

<template>
  <section v-show="expanded" :id="panelId" class="insights" :aria-label="deep?'AI 변화 감지':'AI 공시 해석'">
    <strong v-if="result.items.length">{{deep?'AI가 원문에서 찾은 변화':'AI가 짚은 변화와 면접 질문'}}</strong>
    <strong v-else>{{deep?'AI 변화 감지 결과':'AI 해석 결과'}}</strong>
    <small>{{deep?'직전 보고서와 비교':'기본 비교 근거 해석'}} · {{pair.previous.title}} → {{pair.current.title}}</small>
    <div v-if="result.status==='NO_MATERIAL_CHANGE'" role="status">
      <p>AI가 검토한 발췌문만으로는 의미 있는 사업 변화를 확인하기 어려워요.</p>
      <div v-if="deep" class="links">
        <a v-for="side of ['previous','current']" :key="side" :href="pair[side].sourceUrl" target="_blank" rel="noopener noreferrer">
          {{pair[side].publishedOn}} 원문 <ArrowUpRight :size="13" aria-hidden="true"/>
        </a>
      </div>
      <small v-else>아래 ‘근거 보기’에서 두 보고서의 원문을 비교해 보세요.</small>
    </div>
    <div v-else class="reveal">
      <small>{{result.model}} · {{result.reused?'저장된':'새로 생성한'}} 공개 {{deep?'감지 결과':'해석'}} · 아래 원문과 대조해 보세요.</small>
      <article v-for="item in result.items" :key="item.topic+item.previousQuote+item.currentQuote">
        <h3>{{item.topic}}</h3>
        <p>{{item.interpretation}}</p>
        <p class="question"><b>면접 질문</b> {{item.question}}</p>
        <details>
          <summary>두 보고서의 근거 보기 <ChevronDown :size="14" aria-hidden="true"/></summary>
          <small v-if="item.section">{{item.section}}</small>
          <div class="quotes">
            <div v-for="side of ['previous','current']" :key="side">
              <a :href="pair[side].sourceUrl" target="_blank" rel="noopener noreferrer">
                {{pair[side].publishedOn}} · {{pair[side].title}} <ArrowUpRight :size="13" aria-hidden="true"/>
              </a>
              <p><b v-if="(side==='previous' && item.kind==='ADDED') || (side==='current' && item.kind==='REMOVED')">같은 절의 문맥 · </b>{{side==='previous'?item.previousQuote:item.currentQuote}}</p>
            </div>
          </div>
        </details>
      </article>
      <small>공시 일부를 바탕으로 한 AI의 해석과 연습용 질문입니다. 실제 채용 계획은 채용 공고에서 확인하세요.</small>
    </div>
  </section>
</template>

<style scoped>
.insights{margin-top:14px;padding:14px 16px;border:1px solid color-mix(in srgb,var(--accent) 24%,var(--line));border-radius:12px;background:color-mix(in srgb,var(--tint) 32%,var(--panel));font-size:14px;word-break:keep-all;overflow-wrap:anywhere}
strong,h3{font-weight:680}
small{display:block;font-size:13px;color:var(--muted);margin-top:4px}
article{border-top:1px solid var(--line);padding-top:14px;margin-top:14px}
h3{font-size:17px;color:var(--accent)}
p{line-height:1.65;margin-top:5px}
.question{background:var(--panel);border-radius:8px;padding:8px 12px;margin-top:8px}
.question b{color:var(--accent);margin-right:6px}
summary,a{display:inline-flex;align-items:center;gap:6px;cursor:pointer;color:var(--accent);font-size:13px;font-weight:600;margin:10px 0 4px;list-style:none}
summary::-webkit-details-marker{display:none}
details[open] summary svg{transform:rotate(180deg)}
.links{display:flex;gap:16px;flex-wrap:wrap}
.quotes{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}
.quotes p{font-size:13px;margin:0}
.reveal>small:last-child{margin-top:12px}
@media(max-width:640px){.quotes{grid-template-columns:1fr;gap:6px}}
</style>
