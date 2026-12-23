<script setup>
import {computed,watch} from 'vue'
import {ArrowUpRight, ChevronDown, LoaderCircle, Sparkles} from 'lucide-vue-next'
import {useInterpretation} from '../../composables/useInterpretation.js'

const props=defineProps({companyId:Number,year:Number,accountId:Number,accountMenu:Object,pair:Object})
const emit=defineEmits(['refresh','interpreted'])
const {busy,result,expanded,error,stale,interpret}=useInterpretation(props,()=>emit('refresh'))
watch(result,value=>emit('interpreted',value?.items??[]))
const buttonLabel=computed(()=>{
  if(busy.value) return '해석 중…'
  if(result.value) return expanded.value?'해석 접기':'해석 펼치기'
  if(!props.accountId) return '로그인 후 AI로 변화 해석'
  return stale.value?'보고서 다시 확인':'AI로 변화 해석'
})
</script>

<template>
  <section class="insights" aria-label="AI 공시 해석">
    <div class="overview">
      <div class="copy" role="status">
        <template v-if="result">
          <strong>AI가 짚은 변화와 면접 질문</strong>
          <small>{{result.model}} · {{result.reused?'저장된 공개 해석':'새로 생성한 공개 해석'}} · 아래 원문과 대조해 보세요.</small>
        </template>
        <template v-else>
          <strong v-if="busy">두 보고서의 핵심 문구를 해석하고 있어요.</strong>
          <strong v-else-if="error">{{error}}</strong>
          <strong v-else>두 보고서에서 찾은 주요 변화로 면접 질문을 준비해 보세요.</strong>
          <small>공시 발췌문만 사용 · 개인 PDF 미전송 · 모든 사용자에게 공개 · 새로 생성할 때 GMS 크레딧 사용</small>
        </template>
      </div>
      <button class="btn" type="button" :disabled="busy" @click="interpret"
        :aria-expanded="result ? expanded : undefined" :aria-haspopup="!result && !accountId?'dialog':undefined">
        <LoaderCircle v-if="busy" class="spin" :size="16" aria-hidden="true"/>
        <ChevronDown v-else-if="result" :size="16" aria-hidden="true"/>
        <Sparkles v-else :size="16" aria-hidden="true"/>
        {{buttonLabel}}
      </button>
    </div>
    <div v-if="result && expanded" class="reveal">
      <article v-for="item in result.items" :key="item.topic+item.currentQuote">
        <h3>{{item.topic}}</h3>
        <p>{{item.interpretation}}</p>
        <p class="question"><b>면접 질문</b> {{item.question}}</p>
        <details>
          <summary>두 보고서의 근거 보기 <ChevronDown :size="14" aria-hidden="true"/></summary>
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
.overview,.btn,summary,a{display:flex;align-items:center;gap:6px}
.overview{justify-content:space-between;flex-wrap:wrap;gap:12px}
.copy{flex:1 1 280px}
strong,h3{font-weight:680}
small{display:block;font-size:13px;color:var(--muted);margin-top:4px}
.btn{color:var(--accent);font-weight:650;border-color:color-mix(in srgb,var(--accent) 35%,var(--line))}
.btn:enabled:hover{background:var(--tint);border-color:var(--accent)}
.btn:disabled{cursor:wait}
.btn[aria-expanded=true] svg,details[open] summary svg{transform:rotate(180deg)}
article{border-top:1px solid var(--line);padding-top:14px;margin-top:14px}
h3{font-size:17px;color:var(--accent)}
p{line-height:1.65;margin-top:5px}
.question{background:var(--panel);border-radius:8px;padding:8px 12px;margin-top:8px}
.question b{color:var(--accent);margin-right:6px}
summary,a{display:inline-flex;cursor:pointer;color:var(--accent);font-size:13px;font-weight:600;margin:10px 0 4px;list-style:none}
summary::-webkit-details-marker{display:none}
.quotes{display:grid;grid-template-columns:1fr 1fr;gap:16px}
.quotes p{font-size:13px;margin:0}
.reveal>small{margin-top:12px}
@media(max-width:640px){.btn{width:100%}.quotes{grid-template-columns:1fr;gap:6px}}
@media(prefers-reduced-motion:no-preference){.spin{animation:forest-spin 1s linear infinite}}
</style>
