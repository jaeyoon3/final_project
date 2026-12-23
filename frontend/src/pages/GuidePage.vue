<script setup>
import PageHeader from '../components/common/PageHeader.vue'
import BackButton from '../components/common/BackButton.vue'
import BaseButton from '../components/common/BaseButton.vue'
import BaseCard from '../components/common/BaseCard.vue'
import {ref,onMounted,onBeforeUnmount,computed,watch,nextTick} from 'vue'
import {ChevronRight,RotateCw,ArrowUpRight,FileText,LoaderCircle,PencilLine,ScrollText,
  ClipboardList,Tags,Newspaper,X,Trash2} from 'lucide-vue-next'
import {applicationTime} from '../domain/company/updates.js'
import SolGuide from '../components/guide/SolGuide.vue'
import GuideDocument from '../components/guide/GuideDocument.vue'
import GuideDelete from '../components/application/GuideDelete.vue'
import {vCompanyScroll as vScrollLine} from '../directives/companyScroll.js'
import {savedReferences} from '../domain/application/preparation.js'
import {hasIssueGuidance} from '../domain/guide/guideContext.js'

const props=defineProps({company:String,role:String,record:Object,result:Object,pending:Boolean,
  library:Object,loading:Boolean,readOnly:Boolean,allowRetry:Boolean,error:String,document:Object})
const emit=defineEmits(['back','edit','retry','read','list'])
const removal=ref(null)
const title=ref(null),confirm=ref(null),seconds=ref(0)
const ai=computed(()=>props.result?.ai)
const input=computed(()=>ai.value?.applicationInput)
const current=computed(()=>!ai.value||input.value?.applicationRevision===props.record.revision)
const selection=computed(()=>input.value?.preparationContext || (current.value?props.record:{}))
const postings=computed(()=>input.value?.postingText ?? (current.value?props.record.postingText:null))
const firstLine=computed(()=>postings.value?.trim().split(/\r\n?|\n/,1)[0])
const postingDialog=ref(null), postingBody=ref(null)
const pdf=computed(()=>ai.value ? props.result.document : props.document)
function openPosting(){
  postingDialog.value.showModal()
  postingBody.value.scrollTop=0
}
const refs=computed(()=>{
  const original=new Map((ai.value?.verifiedDisclosures||[]).map(item=>[item.rceptNo,item]))
  return savedReferences((selection.value.disclosures||[]).map(item=>original.get(item.rceptNo)||item))
})
const checked=computed(()=>new Set((ai.value?.verifiedDisclosures||[]).map(row=>row.rceptNo)))
const guides=computed(()=>props.record.guides||[])
const activeGuide=computed(()=>guides.value.find(g=>g.guideId===ai.value?.guideId))
const heading=computed(()=>ai.value?.targetRole||props.role)
function present(){
  nextTick(()=>{window.scrollTo({top:0,behavior:'instant'});title.value?.focus({preventScroll:true})})
}
let clock
watch(()=>props.pending,value=>{
  clearInterval(clock)
  if(value){
    const start=Date.now()
    seconds.value=0
    clock=setInterval(()=>{seconds.value=Math.floor((Date.now()-start)/1000)},1000)
  }
},{immediate:true})
watch(()=>ai.value?.guideId,present)
onMounted(present)
onBeforeUnmount(()=>clearInterval(clock))
</script>

<template>
  <main class="shell guide-view">
    <PageHeader ref="title" title="내 지원 가이드" stack-actions>
      <template v-if="!pending" #navigation>
        <BackButton @click="emit('list')">지원 목록</BackButton>
        <button v-if="activeGuide" class="delete-analysis" :disabled="loading" @click="removal.askGuide(record,activeGuide)">
          <Trash2 :size="15" aria-hidden="true"/>이 분석 삭제
        </button>
      </template>
      <template #subtitle>
        <div class="company-line">
          <strong :title="company">{{company}}</strong>
          <button class="company-link" type="button" @click="emit('back')">기업 정보<ChevronRight :size="15" aria-hidden="true"/></button>
        </div>
        <p class="role" :title="heading">{{heading}}</p>
      </template>
      <template v-if="!pending" #actions>
        <div class="tools analysis-tools">
          <select aria-label="분석 이력" v-if="guides.length>1" :value="ai?.guideId" :disabled="loading" @change="emit('read',Number($event.target.value))">
            <option v-for="(item,i) of guides" :key="item.guideId" :value="item.guideId">
              {{i===0?'최신 · ':''}}{{guides.length-i}}차 분석 · {{applicationTime(item.createdAt).slice(0,10)}}
            </option>
          </select>
          <BaseButton v-if="!readOnly" :disabled="loading" @click="emit('edit')"><PencilLine :size="16"/>지원 수정</BaseButton>
          <BaseButton v-if="allowRetry&&!readOnly" :disabled="loading" primary @click="confirm.showModal()"><RotateCw :size="16"/>다시 분석</BaseButton>
        </div>
      </template>
    </PageHeader>
    <p v-if="error" role="alert">{{error}}</p>
    <div v-if="pending" class="pending panel">
      <LoaderCircle aria-hidden="true" class="spin" :size="24"/>
      <div><strong role="status">AI 분석 중…</strong><p>공시와 {{postings?'채용 공고':'지원 직무'}}를 PDF 속 경험과 연결하고 있어요. 완료되면 내 계정에 저장됩니다.</p></div>
      <time aria-label="경과 시간">{{seconds}}초</time>
    </div>
    <p v-else-if="loading" role="status" class="status">분석 이력을 불러오는 중…</p>
    <p class="past" v-if="ai && (!current||ai.changeReasons?.length)">과거 분석을 보고 있어요.<template v-if="!readOnly"> 지원 수정은 현재 저장된 지원을 기준으로 열립니다.</template></p>
    <p class="past" v-if="ai && !pending && !hasIssueGuidance(ai)">
      기업 이슈별 질문과 문장 피드백을 추가하기 전의 분석이에요.
      <template v-if="allowRetry&&!readOnly">새 형식으로 보려면 ‘다시 분석’을 선택하세요. 크레딧이 사용돼요.</template>
    </p>
    <div class="columns">
      <div v-if="pending" class="placeholder-list" aria-hidden="true">
        <div class="panel ghost" v-for="n in 3" :key="n"><i v-for="i in 5" :key="i"/></div>
      </div>
      <SolGuide v-else-if="ai" :key="ai.guideId" :guide="ai" :document="result.document"/>
      <BaseCard as="aside" class="sources">
        <h2><FileText :size="18" aria-hidden="true"/>분석 자료</h2>
        <GuideDocument v-if="pdf" :key="ai?.guideId" :library="library" :switching="loading && !pending"
          :document-id="input?.selectedDocumentId ?? pdf.documentId" :file-name="pdf.fileName"/>
        <section v-if="firstLine" class="posting">
          <div class="posting-heading">
            <h3><ClipboardList :size="16" aria-hidden="true"/>채용 공고 본문</h3>
            <button type="button" :disabled="loading && !pending" aria-haspopup="dialog" aria-label="채용 공고 본문 자세히 보기" @click="openPosting">
              자세히 보기<ChevronRight :size="14" aria-hidden="true"/>
            </button>
          </div>
          <p v-scroll-line :key="ai?.guideId" class="posting-line"><span>{{firstLine}}</span></p>
        </section>
        <section v-if="refs.length">
          <h3><ScrollText :size="16" aria-hidden="true"/>참고 공시 {{refs.length}}건</h3>
          <a v-for="item of refs" :key="item.id" :href="item.link" target="_blank" rel="noopener noreferrer">
            <span><time>{{item.date}} {{ai&&checked.has(item.id)?'· 확인됨':''}}</time>{{item.title}}</span><ArrowUpRight :size="15"/>
          </a>
        </section>
        <section v-if="selection.keywords?.length">
          <h3><Tags :size="16" aria-hidden="true"/>키워드</h3>
          <div class="terms"><span v-for="k in selection.keywords" :key="k">{{k}}</span></div>
        </section>
        <section v-if="selection.recentIssues?.length"><h3><Newspaper :size="16" aria-hidden="true"/>최근 이슈</h3>
          <ul><li v-for="i of selection.recentIssues" :key="i">{{i}}</li></ul>
        </section>
      </BaseCard>
    </div>
    <GuideDelete ref="removal" :library="library" @deleted="emit('list','선택한 분석을 삭제했어요. 지원 정보는 그대로 남아 있어요.')"
      @missing="emit('list','이미 삭제됐거나 찾을 수 없는 분석이에요.')"/>
    <dialog v-if="firstLine" ref="postingDialog" class="posting-dialog" aria-labelledby="posting-title"
      @click.self="postingDialog.close()" @keydown.stop>
      <div class="posting-heading">
        <h2 id="posting-title">채용 공고 본문</h2>
        <button type="button" class="icon" aria-label="채용 공고 닫기" autofocus @click="postingDialog.close()">
          <X :size="20" aria-hidden="true"/>
        </button>
      </div>
      <div ref="postingBody" class="posting-body" tabindex="0">{{postings}}</div>
    </dialog>
    <dialog ref="confirm" aria-labelledby="retry-heading" @click.self="confirm.close()">
      <h2 id="retry-heading">같은 자료로 다시 분석할까요?</h2>
      <p>지원 정보와 PDF 1개를 GMS에 다시 전송하며 크레딧이 사용됩니다. 기존 결과는 분석 이력에 남아요.</p>
      <div class="tools"><button class="btn" autofocus @click="confirm.close()">취소</button>
        <button class="btn primary" @click="confirm.close();emit('retry')">크레딧 사용 후 다시 분석</button></div>
    </dialog>
  </main>
</template>

<style scoped>
.guide-view{word-break:keep-all;overflow-wrap:anywhere}
.delete-analysis{display:flex;align-items:center;gap:6px;min-height:32px;color:var(--muted);font-size:14px;font-weight:550}
.delete-analysis:hover{color:light-dark(#ad303a,#ff98a0)}
.company-line,.company-link,.tools,.sources h2,h3,.pending,a,.posting-heading,.posting button{display:flex;align-items:center;gap:8px}
time{color:var(--muted);font-size:14px}
.company-line{gap:12px;margin-top:6px}
.company-line strong{font-size:21px;line-height:1.32;letter-spacing:-.035em}
.company-line strong,.role{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.company-link,.posting button{flex:none;gap:2px;font-size:13px;color:var(--muted);font-weight:600;min-height:30px}
.company-link:hover,.posting button:hover,a:hover{color:var(--accent)}
.role{font-size:16px;font-weight:550;color:var(--muted);margin-top:3px}
.tools{flex-wrap:wrap}
.tools select{height:var(--control-height);padding:0 9px;border-radius:var(--control-radius);background:var(--panel);border:1px solid var(--line);font-size:14px;max-width:100%}
.columns{display:grid;grid-template-columns:minmax(0,1.9fr) minmax(300px,1fr);gap:24px;align-items:start}
.sources{min-width:0;padding:21px 23px;font-size:14px;line-height:1.65}
.sources h2{font-size:17px;margin-bottom:6px}
.sources :is(h2,h3) svg{color:var(--accent)}
.sources section{margin-top:16px;border-top:1px solid var(--line);padding-top:15px}
h3{font-size:15px;margin:0 0 7px}
a{justify-content:space-between;text-decoration:none;color:var(--ink);padding:6px 0}
a time{display:block;font-size:12px}
svg{flex:none}
.posting-heading{justify-content:space-between}
.posting-heading h3{margin:0}
.posting button{color:var(--accent)}
.posting-line{overflow:hidden;white-space:nowrap;margin-top:4px}
.posting-line span{display:block;overflow:hidden;text-overflow:ellipsis}
.terms{display:flex;flex-wrap:wrap;gap:6px}
.terms span{padding:3px 9px;background:var(--tint);color:var(--accent);border-radius:8px;font-size:13px}
ul{padding-left:16px;margin:0}
li+li{margin-top:7px}
.status,.past,.pending,[role=alert]{margin-bottom:16px}
.past,.status{font-size:14px;color:var(--accent)}
.pending{padding:18px 22px;gap:14px;background:var(--tint);color:var(--accent);border-color:transparent}
.pending p{color:var(--ink);margin-top:3px;font-size:14px}
.pending time{margin-left:auto;white-space:nowrap;font-variant-numeric:tabular-nums}
.placeholder-list{display:grid;gap:20px}
.ghost{padding:27px}
.ghost i{background:var(--line);display:block;height:13px;border-radius:8px;position:relative;overflow:hidden}
.ghost i+i{margin-top:15px}
.ghost i:first-child{width:44%;height:20px;margin-bottom:23px}
.ghost i:last-child{width:68%}
dialog{width:min(410px,92%);padding:24px;border:1px solid var(--line);border-radius:16px;background:var(--panel);color:var(--ink)}
dialog::backdrop{background:#10171877}
dialog p{margin:14px 0 22px;line-height:1.6}
dialog .tools{justify-content:flex-end}
.posting-dialog{width:min(660px,calc(100% - 28px));padding:0;overflow:hidden;max-height:90dvh}
.posting-dialog[open]{display:flex;flex-direction:column}
.posting-dialog .posting-heading{padding:14px 18px 14px 22px;border-bottom:1px solid var(--line)}
.posting-dialog h2{font-size:18px}
.posting-body{padding:20px 22px 24px;overflow:auto;overscroll-behavior:contain;white-space:pre-wrap;line-height:1.8;overflow-wrap:anywhere}
.posting-body:focus-visible{outline-offset:-3px}
@media(prefers-reduced-motion:no-preference){
  .posting-line span{width:max-content;animation:posting-pan var(--name-duration) linear infinite alternate}
  .posting:is(:hover,:focus-within) .posting-line span{animation-play-state:paused}
  @keyframes posting-pan{
    0%,15%{transform:translateX(0)}
    85%,100%{transform:translateX(var(--name-shift))}
  }
  .spin{animation:spin 1.15s linear infinite}
  .ghost i::after{content:'';position:absolute;inset:0;background:linear-gradient(100deg,transparent,var(--panel),transparent);animation:sweep 1.65s infinite ease-in-out}
}
@keyframes spin{to{transform:rotate(360deg)}}
@keyframes sweep{from{transform:translateX(-100%)}to{transform:translateX(100%)}}
@media(max-width:810px){
  .columns{grid-template-columns:minmax(0,1fr);gap:16px}
  .sources,.ghost{padding:17px}
  .company-line strong{font-size:18px}
  .pending{padding:14px;align-items:flex-start;gap:10px}
  .analysis-tools select{width:100%}
  .analysis-tools .btn{flex:1;white-space:nowrap}
}
</style>
