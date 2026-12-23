<script setup>
import WritingAdvice from './WritingAdvice.vue'
import {computed} from 'vue'
import {BookOpen,MessagesSquare,Sparkles,ChevronDown} from 'lucide-vue-next'
import {verifyPage} from '../../domain/guide/savedGuide.js'
const props=defineProps({guide:Object,document:Object})
function evidencePages(experience){
  const groups=new Map()
  for(const e of experience.evidence||[])if(e.type==='DOCUMENT'){
    if(!groups.has(e.page))groups.set(e.page,{page:e.page,items:[],verified:0})
    const group=groups.get(e.page)
    group.items.push(e)
    if(verifyPage(props.document.pages,e))group.verified++
  }
  return [...groups.values()]
}
const model=computed(()=>/^gpt-6\.1-sol(?:-|$)/i.test(props.guide.generation.modelId)?'GPT‑6.1 SOL':props.guide.generation.modelId||'AI')
</script>

<template>
  <div class="analysis-body">
    <p class="meta"><Sparkles :size="16"/> {{model}} · {{document.fileName}}</p>
    <section v-if="guide.companyIssues.length">
      <h3>직무와 연결되는 기업 이슈</h3>
      <article v-for="issue in guide.companyIssues" :key="issue.id">
        <h4>{{issue.title}}</h4>
        <p>{{issue.summary}}</p>
        <p class="angle">{{issue.roleRelevance}}</p>
        <details v-if="issue.evidence?.length">
          <summary>기업 자료에서 근거 보기 <ChevronDown :size="15"/></summary>
          <blockquote v-for="e in issue.evidence" :key="e.id">{{e.quote}}</blockquote>
        </details>
      </article>
    </section>
    <p v-else>직무에 연결할 기업 근거가 부족해요. 아래 경험과 질문을 중심으로 살펴보세요.</p>
    <section>
      <h3><BookOpen :size="17"/> 자기소개서에 쓸 경험</h3>
      <article v-for="exp in guide.recommendedExperiences" :key="exp.id">
        <h4>{{exp.title}}</h4>
        <p>{{exp.reason}}</p>
        <details v-for="group in evidencePages(exp)" :key="group.page">
          <summary>PDF {{group.page}}쪽 · 인용 {{group.items.length}}개 {{group.verified===group.items.length?'확인됨':'원문 대조 필요'}} <ChevronDown :size="15"/></summary>
          <blockquote v-for="e in group.items" :key="e.id">{{e.quote}}</blockquote>
          <details v-if="document.pages[group.page-1]">
            <summary>이 페이지 전체 보기 <ChevronDown :size="15"/></summary>
            <p class="page" tabindex="0">{{document.pages[group.page-1]}}</p>
          </details>
        </details>
        <details v-for="e in exp.evidence?.filter(e=>e.type==='POSTING')" :key="e.id">
          <summary>채용 공고에서 근거 보기 <ChevronDown :size="15"/></summary>
          <blockquote>{{e.quote}}</blockquote>
        </details>
      </article>
    </section>
    <WritingAdvice :guide="guide" :document="document"/>
    <section>
      <h3><MessagesSquare :size="17"/> 면접 연습 질문</h3>
      <article v-for="(q,i) in guide.interviewQuestions" :key="q.id">
        <h4>{{i+1}}. {{q.question}}</h4>
        <p>{{q.intent}}</p>
        <details v-if="q.evidence?.length">
          <summary>답변에 활용할 근거 <ChevronDown :size="15"/></summary>
          <blockquote v-for="e in q.evidence" :key="e.id"><strong v-if="e.page">PDF {{e.page}}쪽 · </strong>{{e.quote}}</blockquote>
        </details>
      </article>
    </section>
    <aside>
      <p v-if="guide.verifiedDisclosures?.length">서버에서 확인한 공시 {{guide.verifiedDisclosures.length}}건 · 공시 목록과 확보한 보고서 발췌문을 바탕으로 분석했어요.</p>
      <p v-if="guide.unverifiedDisclosureCount">확인하지 못한 공시 {{guide.unverifiedDisclosureCount}}건이 있어요.</p>
      <p v-for="line in guide.warnings" :key="line">{{line}}</p>
      <p>기업 이슈와 지원 경험의 연결은 AI가 제안한 해석이에요. 제출 전 공시 원문과 PDF를 확인하세요.</p>
    </aside>
  </div>
</template>

<style scoped>
.analysis-body{display:grid;gap:22px;min-width:0}
section,.meta,aside{padding:22px 25px;background:var(--panel);border:1px solid var(--line);border-radius:16px}
.meta{border:none;background:transparent;padding:0;margin-bottom:-10px}
@media(max-width:640px){section,aside{padding:16px}.analysis-body{gap:14px}}
.meta,h3,summary{display:flex;align-items:center;gap:7px}
.meta,summary,h3 svg{color:var(--accent)}
.meta{font-size:13px;font-weight:650}
svg{flex:none}
h3{font-size:17px;margin-bottom:9px}
article{padding-top:9px}
article+article{margin-top:18px;border-top:1px solid var(--line);padding-top:18px}
h4{font-size:16px;margin:0 0 8px}
p{line-height:1.7}
.angle{margin-top:9px;border-left:3px solid var(--accent);padding-left:12px}
summary{cursor:pointer;list-style:none;font-size:13px;font-weight:650;margin-top:10px}
details[open]>summary svg{transform:rotate(180deg)}
blockquote,.page{font-size:13px;white-space:pre-wrap;margin:10px 0 0;padding:10px 14px;background:var(--page);border-radius:8px}
.page{padding:10px;max-height:170px;overflow:auto;background:var(--panel);border-radius:7px}
aside{font-size:13px;color:var(--muted)}
aside p+p{margin-top:6px}
</style>
