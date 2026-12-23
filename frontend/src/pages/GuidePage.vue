<script setup>
import {ref,onMounted,onBeforeUnmount,computed,watch,nextTick} from 'vue'
import {ArrowLeft,RotateCw,ArrowUpRight,FileText,LoaderCircle,PencilLine,ScrollText} from 'lucide-vue-next'
import {applicationTime} from '../domain/company/updates.js'
import SolGuide from '../components/guide/SolGuide.vue'
import {savedReferences} from '../domain/application/preparation.js'

const props=defineProps({company:String,role:String,record:Object,result:Object,pending:Boolean,
  notice:String,loading:Boolean,allowRetry:Boolean,error:String,document:Object})
const emit=defineEmits(['back','edit','retry','read'])
const title=ref(null),confirm=ref(null),seconds=ref(0)
const ai=computed(()=>props.result?.ai)
const input=computed(()=>ai.value?.applicationInput)
const current=computed(()=>!ai.value||input.value?.applicationRevision===props.record.revision)
const selection=computed(()=>input.value?.preparationContext || (current.value?props.record:{}))
const postings=computed(()=>input.value?.postingText ?? (current.value?props.record.postingText:null))
const refs=computed(()=>{
  const original=new Map((ai.value?.verifiedDisclosures||[]).map(item=>[item.rceptNo,item]))
  return savedReferences((selection.value.disclosures||[]).map(item=>original.get(item.rceptNo)||item))
})
const checked=computed(()=>new Set((ai.value?.verifiedDisclosures||[]).map(row=>row.rceptNo)))
const guides=computed(()=>props.record.guides||[])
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
    <button class="back" @click="emit('back')"><ArrowLeft :size="16"/>{{company}} 기업 정보</button>
    <div class="banner">
      <div><h1 ref="title" tabindex="-1">내 지원 가이드</h1>
        <p class="subtitle">{{company}} <span>·</span> {{heading}}</p></div>
      <div class="tools" v-if="!pending">
        <select aria-label="분석 이력" v-if="guides.length>1" :value="ai?.guideId" :disabled="loading" @change="emit('read',Number($event.target.value))">
          <option v-for="(item,i) of guides" :key="item.guideId" :value="item.guideId">
            {{i===0?'최신 · ':''}}{{guides.length-i}}차 분석 · {{applicationTime(item.createdAt).slice(0,10)}}
          </option>
        </select>
        <button class="btn" :disabled="loading" @click="emit('edit')"><PencilLine :size="16"/>지원 수정</button>
        <button v-if="allowRetry" :disabled="loading" class="btn primary" @click="confirm.showModal()"><RotateCw :size="16"/>다시 분석</button>
      </div>
    </div>
    <p v-if="error" role="alert">{{error}}</p>
    <div v-if="pending" class="pending panel">
      <LoaderCircle aria-hidden="true" class="spin" :size="24"/>
      <div><strong role="status">AI 분석 중…</strong><p>공시와 {{postings?'채용 공고':'지원 직무'}}를 PDF 속 경험과 연결하고 있어요. 완료되면 내 계정에 저장됩니다.</p></div>
      <time aria-label="경과 시간">{{seconds}}초</time>
    </div>
    <p v-else role="status" class="status">{{loading?'분석 이력을 불러오는 중…':notice}}</p>
    <p class="past" v-if="ai && (!current||ai.changeReasons?.length)">과거 분석을 보고 있어요. 지원 수정은 현재 저장된 지원을 기준으로 열립니다.</p>
    <p class="past" v-if="ai && !Array.isArray(ai.writingSuggestions) && allowRetry">문장 추천 기능을 추가하기 전에 만든 분석이에요. 문장을 다듬으려면 다시 분석해 주세요.</p>
    <div class="columns">
      <div v-if="pending" class="placeholder-list" aria-hidden="true">
        <div class="panel ghost" v-for="n in 3" :key="n"><i v-for="i in 5" :key="i"/></div>
      </div>
      <SolGuide v-else-if="ai" :key="ai.guideId" :guide="ai" :document="result.document"/>
      <aside class="sources panel">
        <h2>분석 자료</h2>
        <p class="file"><FileText :size="16"/>{{(result?.document||document)?.fileName}}</p>
        <section v-if="postings"><h3>채용 공고 본문</h3><p class="posting" tabindex="0">{{postings}}</p></section>
        <section v-if="refs.length">
          <h3><ScrollText :size="16"/>참고 공시 {{refs.length}}건</h3>
          <a v-for="item of refs" :key="item.id" :href="item.link" target="_blank" rel="noopener noreferrer">
            <span><time>{{item.date}} {{ai&&checked.has(item.id)?'· 확인됨':''}}</time>{{item.title}}</span><ArrowUpRight :size="15"/>
          </a>
        </section>
        <section v-if="selection.keywords?.length">
          <h3>키워드</h3>
          <div class="terms"><span v-for="k in selection.keywords" :key="k">{{k}}</span></div>
        </section>
        <section v-if="selection.recentIssues?.length"><h3>최근 이슈</h3>
          <ul><li v-for="i of selection.recentIssues" :key="i">{{i}}</li></ul>
        </section>
      </aside>
    </div>
    <dialog ref="confirm" aria-labelledby="retry-heading" @click.self="confirm.close()">
      <h2 id="retry-heading">같은 자료로 다시 분석할까요?</h2>
      <p>지원 정보와 PDF 1개를 GMS에 다시 전송하며 크레딧이 사용됩니다. 기존 결과는 분석 이력에 남아요.</p>
      <div class="tools"><button class="btn" autofocus @click="confirm.close()">취소</button>
        <button class="btn primary" @click="confirm.close();emit('retry')">크레딧 사용 후 다시 분석</button></div>
    </dialog>
  </main>
</template>

<style scoped>
.guide-view{padding-top:25px;word-break:keep-all;overflow-wrap:anywhere}
.back,.tools,.banner,.file,h3,.pending,a{display:flex;align-items:center;gap:8px}
.back,.subtitle span,time,.file,.status{color:var(--muted);font-size:14px}
.back:hover,a:hover{color:var(--accent)}
.banner{margin:15px 0 20px;justify-content:space-between;flex-wrap:wrap;gap:18px}
h1:focus{outline:none}
.subtitle{font-size:17px;font-weight:600;margin-top:4px}
.subtitle span{padding:0 4px}
.tools{flex-wrap:wrap}
.tools select{padding:9px;border-radius:9px;background:var(--panel);border:1px solid var(--line);font-size:14px;max-width:100%}
.columns{display:grid;grid-template-columns:minmax(0,1.9fr) minmax(300px,1fr);gap:24px;align-items:start}
.sources{padding:21px 23px;font-size:14px;line-height:1.65}
.sources h2{font-size:18px}
.file{margin-top:6px}
.sources section{margin-top:16px;border-top:1px solid var(--line);padding-top:15px}
h3{font-size:15px;margin:0 0 7px}
a{justify-content:space-between;text-decoration:none;color:var(--ink);padding:6px 0}
a time{display:block;font-size:12px}
svg{flex:none}
.posting{white-space:pre-line;max-height:240px;overflow:auto}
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
@media(prefers-reduced-motion:no-preference){
  .spin{animation:spin 1.15s linear infinite}
  .ghost i::after{content:'';position:absolute;inset:0;background:linear-gradient(100deg,transparent,var(--panel),transparent);animation:sweep 1.65s infinite ease-in-out}
}
@keyframes spin{to{transform:rotate(360deg)}}
@keyframes sweep{from{transform:translateX(-100%)}to{transform:translateX(100%)}}
@media(max-width:810px){
  .columns{grid-template-columns:minmax(0,1fr);gap:16px}
  .sources,.ghost{padding:17px}
  .banner{gap:12px;margin:12px 0 16px}
  .guide-view{padding-top:18px}
  .pending{padding:14px;align-items:flex-start;gap:10px}
  .tools select{width:100%}
}
</style>
