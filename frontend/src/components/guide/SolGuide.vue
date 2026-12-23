<script setup>
import {computed} from 'vue'
import WritingAdvice from './WritingAdvice.vue'
import InterviewQuestions from './InterviewQuestions.vue'
import CompanyEvidence from './CompanyEvidence.vue'
import {BookOpen,Building2,ChevronDown,Target} from 'lucide-vue-next'
import {verifyPage} from '../../domain/guide/savedGuide.js'
import {writingRows} from '../../domain/guide/writing.js'
import {interviewRows} from '../../domain/guide/guideContext.js'
import {guideStrategy} from '../../domain/guide/guideStrategy.js'
const props=defineProps({guide:Object,document:Object})
const writing=computed(()=>writingRows(props.guide,props.document))
const questions=computed(()=>interviewRows(props.guide))
const strategy=computed(()=>guideStrategy(props.guide,writing.value,questions.value))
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
</script>

<template>
  <div class="analysis-body">
    <section v-if="strategy.length" class="strategy" aria-labelledby="strategy-title">
      <h2 id="strategy-title"><Target :size="19" aria-hidden="true"/>핵심 전략</h2>
      <dl>
        <template v-for="row in strategy" :key="row.label">
          <dt>{{row.label}}</dt>
          <dd>{{row.text}}</dd>
        </template>
      </dl>
    </section>
    <section v-if="guide.companyIssues.length">
      <h3><Building2 :size="17" aria-hidden="true"/>직무와 연결되는 기업 이슈</h3>
      <article v-for="issue in guide.companyIssues" :key="issue.id">
        <h4>{{issue.title}}</h4>
        <p>{{issue.summary}}</p>
        <p class="angle">{{issue.roleRelevance}}</p>
        <p v-if="issue.sourcePhrase" class="phrase"><strong>기업 자료 인용</strong> “{{issue.sourcePhrase}}”</p>
        <details v-if="issue.evidence?.length">
          <summary>기업 자료에서 근거 보기 <ChevronDown :size="15"/></summary>
          <CompanyEvidence v-for="e in issue.evidence" :key="e.id" :quote="e.quote"/>
        </details>
      </article>
    </section>
    <p v-else>직무에 연결할 기업 근거가 부족해요. 지원 직무와 PDF 속 경험을 중심으로 연습해 보세요.</p>
    <section>
      <h3><BookOpen :size="17"/> 자기소개서에 쓸 경험</h3>
      <article v-for="exp in guide.recommendedExperiences" :key="exp.id">
        <h4>{{exp.title}}</h4>
        <p>{{exp.reason}}</p>
        <details v-for="group in evidencePages(exp)" :key="group.page">
          <summary>PDF {{group.page}}쪽 · 인용 {{group.items.length}}개 {{group.verified===group.items.length?'확인됨':'원문 대조 필요'}} <ChevronDown :size="15"/></summary>
          <blockquote v-for="e in group.items" :key="e.id">{{e.quote}}</blockquote>
        </details>
        <details v-for="e in exp.evidence?.filter(e=>e.type==='POSTING')" :key="e.id">
          <summary>채용 공고에서 근거 보기 <ChevronDown :size="15"/></summary>
          <blockquote>{{e.quote}}</blockquote>
        </details>
      </article>
    </section>
    <WritingAdvice :entries="writing"/>
    <InterviewQuestions :questions="questions"/>
    <aside>
      <p v-if="guide.verifiedDisclosures?.length">
        서버에서 확인한 공시 {{guide.verifiedDisclosures.length}}건
        <template v-if="guide.companyIssues.length"> · 공시 목록과 확보한 보고서 발췌문을 바탕으로 분석했어요.</template>
      </p>
      <p v-if="guide.unverifiedDisclosureCount">확인하지 못한 공시 {{guide.unverifiedDisclosureCount}}건이 있어요.</p>
      <p v-for="line in guide.warnings" :key="line">{{line}}</p>
      <p v-if="guide.companyIssues.length">기업 이슈와 지원 경험의 연결은 AI가 제안한 해석이에요. 제출 전 공시 원문과 PDF를 확인하세요.</p>
    </aside>
  </div>
</template>

<style scoped>
.analysis-body{display:grid;grid-template-columns:minmax(0,1fr);gap:22px;min-width:0;overflow-wrap:anywhere}
section,aside{padding:22px 25px;background:var(--panel);border:1px solid var(--line);border-radius:16px}
.strategy{background:var(--tint);border-color:color-mix(in srgb,var(--accent) 22%,var(--tint))}
.strategy h2{display:flex;align-items:center;gap:7px;font-size:17px;margin-bottom:12px}
.strategy svg,.strategy dt{color:var(--accent)}
.strategy dl{display:grid;grid-template-columns:max-content minmax(0,1fr);gap:8px 18px;margin:0;line-height:1.55}
.strategy dt{font-size:13px;font-weight:700;padding-top:2px}
.strategy dd{margin:0;font-weight:500;text-wrap:pretty}
@media(max-width:540px){
  .strategy dl{gap:9px 12px}
  .strategy dd{font-size:14px}
}
@media(max-width:420px){
  .strategy dl{grid-template-columns:minmax(0,1fr);gap:2px}
  .strategy dd+dt{margin-top:6px}
}
@media(max-width:640px){section,aside{padding:16px}.analysis-body{gap:14px}}
h3,summary{display:flex;align-items:center;gap:7px}
summary,h3 svg{color:var(--accent)}
svg{flex:none}
h3{font-size:17px;margin-bottom:9px}
article{padding-top:9px}
article+article{margin-top:18px;border-top:1px solid var(--line);padding-top:18px}
h4{font-size:16px;margin:0 0 8px}
p{line-height:1.7}
.angle{margin-top:9px;border-left:3px solid var(--accent);padding-left:12px}
.phrase{margin-top:10px;font-size:14px;color:var(--muted)}
summary{cursor:pointer;list-style:none;font-size:13px;font-weight:650;margin-top:10px}
details[open]>summary svg{transform:rotate(180deg)}
blockquote{font-size:13px;white-space:pre-wrap;margin:10px 0 0;padding:10px 14px;background:var(--page);border-radius:8px}
aside{font-size:13px;color:var(--muted)}
aside p+p{margin-top:6px}
</style>
