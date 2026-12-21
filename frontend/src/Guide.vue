<script setup>
import { computed, watch, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import {ArrowLeft, ArrowRight, BookOpen, ChevronDown, ExternalLink, FileText,
  MessagesSquare, PencilLine, X, Check, FolderOpen} from 'lucide-vue-next'
import { applicationTime } from './updates.js'
import GuidePage from './GuidePage.vue'
import {matchingGuide,existingGuide,unchangedApplication} from './savedGuide.js'
import FocusPanel from './FocusPanel.vue'
import ApplicationEvidence from './ApplicationEvidence.vue'
import ApplicationFiles from './ApplicationFiles.vue'
import { careerFocus, writingPoint } from './careerFocus.js'
import { filingOptions } from './applicationEvidence.js'
import { savedReferences, preparationInput, practiceGuide } from './preparation.js'

const props=defineProps({
  opening:Object,comparison:Object, interpretation:Array, rows:{type:Array,default:()=>[]},initial:Object,
  name:String,companyId:[Number,String],year:Number,library:Object,loading:Boolean,
})
const emit=defineEmits(['close','page'])
const panel=ref(null), content=ref(null), roleInput=ref(null), postingInput=ref(null)
const files=ref(null), picker=ref(null), evidence=ref(null), documents=ref([])
const reading=ref(false), saving=ref(false), restoring=ref(false)
const role=ref(''), posting=ref(''), result=ref(null), source=ref(false)
const error=ref(''), notice=ref(''), historyError=ref(''), history=ref([])
const previous=ref(null), generation=ref(0), historical=ref([])
const chosenId=ref(null), analyzing=ref(false), savedAnalysis=ref(null)
const chosen=computed(()=>documents.value.find(d=>d.documentId===chosenId.value)||documents.value[0])
const readyAnalysis=computed(()=>{
  if(!props.library||!savedAnalysis.value||!previous.value||!chosen.value||!evidence.value)return false
  try{
    return matchingGuide(savedAnalysis.value,previous.value,chosen.value.documentId)
      && unchangedApplication(previous.value,preparationInput(props.companyId,role.value,posting.value,documents.value,evidence.value,options.value))
  }catch{return false}
})
const life=new AbortController()
const locked=computed(()=>reading.value||saving.value||restoring.value)
const options=computed(()=>{
  const extra=[props.comparison?.current,props.comparison?.previous].filter(r=>r?.rceptNo)
  const all=filingOptions([...props.rows,...(props.initial?[props.initial]:[]),...savedReferences(extra),...historical.value])
  return props.library ? all.filter(r=>/^\d{14}$/.test(r.id)&&r.date&&r.title) : all
})
const references=computed(()=>{
  const data=new Map(options.value.map(row=>[row.id,row]))
  return (evidence.value?.ids||[]).map(id=>data.get(id)).filter(Boolean)
})
const pairSelected=computed(()=>[props.comparison?.current,props.comparison?.previous]
  .every(r=>r?.rceptNo && evidence.value?.ids.includes(r.rceptNo)))
const focus=computed(()=>pairSelected.value?careerFocus(props.comparison,props.comparison.current.rceptNo,
  role.value,[posting.value,...evidence.value.keywords].join(' '),documents.value.flatMap(d=>d.pages)):null)
const contextQuestion=computed(()=>{
  const subject=evidence.value?.keywords[0] || references.value[0]?.title
  return subject ? '「'+subject+'」에 주목한 이유와 '+role.value+' 직무에 연결할 경험을 설명해 주세요.'
    :props.name+'의 어떤 과제에 이 경험을 활용할 수 있나요?'
})
const message=err=>err.name==='TypeError'?'서버에 연결하지 못했습니다. 연결 상태를 확인해 주세요.':err.message
function changeView(data){
  result.value=data
  source.value=false
  error.value=''
  nextTick(()=>{
    if(!content.value)return
    content.value.scrollTop=0
    content.value.focus({preventScroll:true})
  })
}
let historyRequest
async function loadHistory(){
  if(!props.library)return
  historyRequest?.abort()
  const request=historyRequest=new AbortController()
  historyError.value=''
  const list=[]
  try{
    for(let page=0;;page++){
      const data=await props.library.listApplications(page,request.signal)
      if(request.signal.aborted)return
      for(const row of data.items)if(row.companyId===props.companyId)
        list.push({applicationId:row.applicationId,roleName:row.roleName,revision:row.revision,updatedAt:row.updatedAt})
      if((page+1)*20>=data.totalElements||data.items.length<20)break
    }
    history.value=list
  }catch{
    if(!request.signal.aborted)historyError.value='저장된 지원 목록을 가져오지 못했어요.'
  }
}
function reset(){
  role.value=posting.value=error.value=notice.value=''
  chosenId.value=savedAnalysis.value=previous.value=evidence.value=null
  documents.value=[]
  historical.value=[]
  generation.value++
}
async function switchRecord(event,guideId=null){
  const id=Number(event.target.value)
  event.target.value=String(previous.value?.applicationId||'')
  if(locked.value)return
  if(!id){reset();return}
  error.value=notice.value=''
  restoring.value=true
  try{
    const record=await props.library.readApplication(id,life.signal)
    if(record.companyId!==props.companyId||record.applicationId!==id)throw new Error('지원한 기업을 확인해 주세요.')
    const rows=savedReferences(record.disclosures||[])
    await files.value.restore(record.documents)
    life.signal.throwIfAborted()
    previous.value=record
    historical.value=rows
    evidence.value={ids:(record.disclosures||[]).map(r=>r.rceptNo),keywords:record.keywords||[],recentIssues:record.recentIssues||[]}
    role.value=record.roleName
    posting.value=record.postingText||''
    generation.value++
    chosenId.value=documents.value[0]?.documentId
    savedAnalysis.value=null
    notice.value='저장한 공시 '+rows.length+'건과 PDF '+record.documents.length+'개를 불러왔어요.'
    if(guideId)await readResult(guideId)
    else if(record.latestGuideId && chosen.value){
      savedAnalysis.value=await existingGuide(props.library,record,chosen.value.documentId,life.signal)
    }
  }catch(err){
    if(!life.signal.aborted)error.value=message(err)
  }finally{restoring.value=false}
}
const fullView=computed(()=>!!(analyzing.value||result.value?.ai))
watch(fullView,show=>{
  emit('page',show)
  if(show)panel.value?.close()
  else if(!life.signal.aborted)panel.value?.showModal()
},{flush:'post'})
async function readResult(id){
  if(!Number.isSafeInteger(id)||!previous.value?.guides?.some(g=>g.guideId===id))return
  restoring.value=true
  error.value=''
  try{
    const ai=await props.library.readGuide(id,life.signal)
    life.signal.throwIfAborted()
    if(ai.guideId!==id||ai.applicationId!==previous.value.applicationId)
      throw new Error('지원 기록과 분석이 일치하지 않습니다.')
    const selected=ai.applicationInput?.selectedDocumentId
    const found=documents.value.find(d=>d.documentId===selected)
    const cited=ai.recommendedExperiences?.flatMap(x=>x.evidence||[]).find(e=>e.type==='DOCUMENT')
    if(found)chosenId.value=selected
    savedAnalysis.value=ai
    notice.value='저장된 분석 · '+(ai.recommendationBasis==='POSTING'?'공고 반영':'직무 기준')
    changeView({ai,document:found||{fileName:cited?.fileName||'기존 PDF',pages:[]}})
  }catch(err){if(!life.signal.aborted)error.value=message(err)}
  finally{restoring.value=false}
}
onMounted(async()=>{
  loadHistory()
  const opening=props.opening
  if(!opening?.guideId)panel.value.showModal()
  if(opening){
    await switchRecord({target:{value:opening.applicationId}},opening.guideId)
    if(!life.signal.aborted&&!panel.value.open&&!fullView.value)panel.value.showModal()
  }
})
onBeforeUnmount(()=>{life.abort();historyRequest?.abort();panel.value.close()})

async function submit(showGuide,regenerate=false){
  if(locked.value)return
  error.value=notice.value=''
  const readOnly=!regenerate&&showGuide&&readyAnalysis.value
  if(!picker.value.commitDraft())return
  if(readOnly&&!readyAnalysis.value){
    notice.value='입력이 바뀌었어요. 변경된 내용을 확인한 뒤 분석해 주세요.'
    return
  }
  if(!role.value.trim()){
    roleInput.value.focus()
    error.value='지원 직무를 입력해 주세요.'
    return
  }
  if(/^https?:\/\/\S+$/i.test(posting.value.trim())){
    postingInput.value.focus()
    error.value='공고 링크 대신 본문을 붙여 넣어 주세요.'
    return
  }
  if(!documents.value.length){
    files.value.focus()
    error.value='내 보관함에서 PDF를 선택하거나 새 PDF를 추가해 주세요.'
    return
  }
  if(props.loading && !evidence.value.ids.length){
    error.value='공시 목록이 도착하면 선택을 확인한 후 다시 눌러 주세요.'
    return
  }
  picker.value.freeze()
  saving.value=true
  try{
    if(props.library){
      const payload=preparationInput(props.companyId,role.value,posting.value,documents.value,evidence.value,options.value)
      const saved=unchangedApplication(previous.value,payload)
        ? await props.library.readApplication(previous.value.applicationId,life.signal)
        : await props.library.saveApplication(payload,previous.value,life.signal)
      if(previous.value && unchangedApplication(previous.value,payload) && previous.value.revision!==saved.revision)
        throw new Error('다른 화면에서 수정된 지원입니다. 저장된 지원을 다시 불러와 주세요.')
      life.signal.throwIfAborted()
      if(saved.companyId!==props.companyId||!Number.isSafeInteger(saved.applicationId))throw new Error('저장 결과를 확인하지 못했어요.')
      previous.value=saved
      notice.value='지원 저장 완료 · 공시 '+saved.disclosures.length+'건 · 키워드 '+saved.keywords.length+'개 · 최근 이슈 '+saved.recentIssues.length+'건 · PDF '+saved.documents.length+'개'
      loadHistory()
      if(!showGuide)return
      const file=chosen.value
      const prior=!regenerate&&await existingGuide(props.library,saved,file.documentId,life.signal)
      life.signal.throwIfAborted()
      if(readOnly&&!prior){
        savedAnalysis.value=null
        throw new Error('같은 조건의 저장된 분석을 찾을 수 없어요. 새 분석은 요청하지 않았어요.')
      }
      analyzing.value=!prior
      const ai=prior||await props.library.analyzeApplication(saved,file.documentId,life.signal,regenerate)
      life.signal.throwIfAborted()
      if(!matchingGuide(ai,saved,file.documentId))
        throw new Error('저장된 분석의 지원 버전과 PDF를 확인할 수 없어요. 내 지원을 다시 불러와 주세요.')
      if(!saved.guides?.some(g=>g.guideId===ai.guideId)){
        saved.guides=[{guideId:ai.guideId,createdAt:ai.generatedAt,changeReasons:[],applicationRevision:saved.revision,selectedDocumentId:file.documentId},...(saved.guides||[])]
        saved.latestGuideId=ai.guideId
      }
      savedAnalysis.value=ai
      notice.value=(prior||ai.generation.reused?'저장된 분석':'AI 분석 저장 완료')+
        ' · 공시 '+saved.disclosures.length+'건 · '+(ai.recommendationBasis==='POSTING'?'공고 반영':'직무 기준')
      changeView({ai,document:file})
      return
    }
    if(showGuide){
      const angle=focus.value
      const guide=practiceGuide(documents.value,role.value.trim(),posting.value.trim(),references.value,evidence.value,angle)
      if(!guide){
        error.value='연결할 경험을 찾지 못했어요. 공고나 직무를 보완하거나 다른 PDF를 선택해 주세요.'
        return
      }
      changeView({...guide,focus:angle,point:writingPoint(angle,guide.quote)})
    }
  }catch(err){if(!life.signal.aborted)error.value=message(err)}
  finally{saving.value=analyzing.value=false}
}
</script>

<template>
  <GuidePage v-if="fullView" :company="name" :role="role" :record="previous" :result="result" :pending="analyzing"
    :notice="notice" :loading="locked" :error="error" :allow-retry="readyAnalysis" :document="chosen"
    @back="emit('close')" @edit="changeView(null);notice=''" @retry="submit(true,true)" @read="readResult"/>
  <dialog ref="panel" aria-labelledby="prepare-title" @cancel.prevent="emit('close')"
    @click.self="emit('close')" @keydown.stop>
    <div class="sheet">
      <div class="heading">
        <div>
          <strong>{{ name }}<template v-if="result"> · {{ role }}</template></strong>
          <h2 id="prepare-title">{{ result ? '내 지원 가이드' : '지원 준비' }}</h2>
        </div>
        <button class="icon" aria-label="닫기" @click="emit('close')"><X :size="20" /></button>
      </div>

      <slot name="session" />
      <div ref="content" class="content" tabindex="-1" aria-labelledby="prepare-title">
        <form v-show="!result" id="guide-form" novalidate autocomplete="off" @submit.prevent="submit(!library)"
          :inert="saving||restoring" @input="error=notice=''">
          <div v-if="library && history.length" class="record">
            <label for="saved-application"><FolderOpen :size="15"/>내 지원 불러오기</label>
            <select id="saved-application" :value="previous?.applicationId??''" :disabled="locked" @change="switchRecord">
              <option value="">새 지원 작성</option>
              <option v-for="row of history" :key="row.applicationId" :value="row.applicationId">
                {{row.roleName}} · {{applicationTime(row.updatedAt)}} · {{String(row.applicationId).slice(-4)}}
              </option>
            </select>
          </div>
          <p v-if="historyError" role="alert">{{historyError}} <button type="button" @click="loadHistory">다시 확인</button></p>
          <div>
            <label for="role">지원 직무</label>
            <input id="role" ref="roleInput" v-model.trim="role" maxlength="100" required placeholder="예) IT 백엔드" />
          </div>
          <small v-if="loading" role="status">공시 목록을 확인하고 있어요.</small>
          <ApplicationEvidence :key="generation" ref="picker" v-model="evidence" :rows="options" :initial="initial"
            :comparison="comparison" :saved-interpretation="interpretation" :year="year"/>
          <ApplicationFiles ref="files" v-model="documents" :library="library" :disabled="saving||restoring" @busy="reading=$event"/>
          <div v-if="library&&documents.length>1">
            <label for="primary-file">AI가 분석할 PDF <small>한 번에 1개</small></label>
            <select id="primary-file" :value="chosen?.documentId" @change="chosenId=Number($event.target.value)">
              <option v-for="doc in documents" :key="doc.documentId" :value="doc.documentId">{{doc.fileName}}</option>
            </select>
          </div>
          <div>
            <label for="posting">채용 공고 본문 <small>선택</small></label>
            <textarea id="posting" ref="postingInput" v-model="posting" maxlength="20000" rows="3"
              placeholder="주요 업무, 자격 요건, 우대 사항을 붙여 넣으세요."></textarea>
            <small>링크로는 공고를 가져올 수 없어요. 본문을 비우면 지원 직무를 기준으로 분석해요.</small>
          </div>
          <div v-if="focus" class="match"><FocusPanel :focus="focus"/></div>
          <small v-if="!library">브라우저에서 만드는 연습용 가이드로 PDF를 외부에 전송하지 않아요.</small>
        </form>

        <template v-if="result&&!result.ai">

          <section v-if="result.focus">
            <FocusPanel :focus="result.focus"/>
            <small class="disclaimer">보고서와 직무 키워드를 연결한 연습 제안입니다. 실제 채용 요건은 공고에서 확인하세요.</small>
          </section>
          <section class="basis" v-if="references.length || evidence.keywords.length || evidence.recentIssues.length">
            <h3>지원에 참고한 자료</h3>
            <p v-if="evidence.keywords.length" class="keywords">{{ evidence.keywords.join(' · ') }}</p>
            <ol v-if="evidence.recentIssues.length"><li v-for="line in evidence.recentIssues" :key="line">{{line}}</li></ol>
            <details v-if="references.length">
              <summary>공시 {{references.length}}건 · 원문 보기</summary>
              <div v-for="r in references" :key="r.id">
                <a v-if="r.link" :href="r.link" target="_blank" rel="noopener noreferrer">{{r.date}} · {{r.title}} <ExternalLink :size="13"/></a>
                <span v-else>{{r.date}} · {{r.title}}</span>
              </div>
            </details>
          </section>
          <section>
            <h3><BookOpen :size="18" />추천 경험</h3>
            <blockquote>{{ result.quote }}</blockquote>
            <p>{{ result.reason }}</p>
            <button class="show-source" :aria-expanded="source" aria-controls="guide-source" @click="source = !source">
              <FileText :size="15" /><span>{{ result.fileName }} · {{ result.page }}쪽</span>
              {{ source ? '접기' : '근거 열기' }}<ChevronDown :size="15" :class="{ up: source }" />
            </button>
            <pre v-show="source" id="guide-source" tabindex="0">{{ result.original }}</pre>
          </section>
          <section>
            <h3><PencilLine :size="18" />자기소개서 작성 포인트</h3>
            <p v-if="result.focus && !result.point" class="disclaimer">추천 경험과 이 공시 변화의 직접적인 연결은 약해요. 경험 자체를 중심으로 적어 보세요.</p>
            <p>{{ result.point || result.essay }}</p>
          </section>
          <section>
            <h3><MessagesSquare :size="18" />면접 연습 질문</h3>
            <ol>
              <li v-for="q in [result.focus?.question || result.questions[0], result.focus ? result.questions[0] : contextQuestion, result.questions[1]]" :key="q">{{ q }}</li>
            </ol>
          </section>
        </template>
      </div>

      <div class="actions">
        <small v-if="!result&&library&&!readyAnalysis" class="privacy">분석하면 지원 정보와 PDF 1개를 GMS로 보내고 크레딧을 사용해요.</small>
        <p v-if="notice" class="notice" role="status">{{notice}}</p>
        <p v-if="error" class="warning" role="alert">{{error}}</p>
        <div v-if="!result" class="action-row">
          <button v-if="library" type="button" class="btn" :disabled="locked" @click="submit(false)">{{previous?'수정 저장':'지원 저장'}}</button>
          <button class="btn primary" type="button" :disabled="locked" @click="submit(true)">
            {{restoring?'지원 불러오는 중…':analyzing?'AI 분석 중…':saving?'지원 확인 중…':readyAnalysis?'저장된 분석 보기':library?'AI 분석':'연습 가이드 만들기'}} <ArrowRight :size="17"/>
          </button>
        </div>
        <button v-else class="btn" @click="changeView(null)"><ArrowLeft :size="17" /> 입력 수정</button>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog {
  margin: auto; padding: 0; width: min(690px, calc(100% - 28px)); max-width: none; max-height: none;
  color: var(--ink); background: var(--panel); border: 1px solid var(--line);
  border-radius: 18px; box-shadow: 0 24px 72px #10292030;
}
dialog::backdrop { background: rgb(15 30 24 / 38%); backdrop-filter: blur(3px); }
.sheet {
  --pad: 26px; display: flex; flex-direction: column; max-height: calc(100dvh - 44px);
  font-size: 14px; line-height: 1.55; word-break: keep-all; overflow-wrap: anywhere;
}
.heading, h3, .show-source, .privacy, a { display: flex; align-items: center; gap: 8px; }
.heading { padding: 20px var(--pad) 16px; justify-content: space-between; border-bottom: 1px solid var(--line); }
.heading strong, .show-source, a { color: var(--accent); font-size: 13px; font-weight: 630; }
.heading .icon, svg { flex: none; }
h2 { font-size: 22px; }
h3 { font-size: 16px; margin-bottom: 7px; }
h3 svg, li::marker { color: var(--accent); }
.content { padding: 20px var(--pad); overflow: auto; overscroll-behavior: contain; outline: none; }
form { display: grid; grid-template-columns: minmax(0, 1fr); gap: 17px; }
label { display: block; margin-bottom: 6px; font-weight: 650; }
small, .privacy { color: var(--muted); font-size: 13px; font-weight: 420; }
label small { margin-left: 3px; }
#role, textarea, select {
  display: block; width: 100%; border: 1px solid var(--line); padding: 10px 12px;
  font: inherit; color: var(--ink); letter-spacing: inherit; background: var(--panel); border-radius: 9px;
}
textarea { resize: vertical; min-height: 72px; }
#role:focus, textarea:focus,select:focus {outline:2px solid var(--accent);outline-offset:2px}
.record {display:flex;align-items:center;flex-wrap:wrap;width:100%;border:0;gap:8px 16px;background:var(--page);padding:9px 13px;border-radius:10px}
.record label{display:flex;align-items:center;gap:6px;margin:0;color:var(--accent)}
.record select{width:0;flex:1 1 215px;font-size:13px;min-width:0}
.record svg {flex:none}
.action-row{display:flex;gap:10px}
.actions .action-row button:not(.primary){width:34%;min-width:86px}
.privacy{margin-bottom:8px;font-size:12px}
.notice{margin-bottom:10px;color:var(--accent);font-weight:600;font-size:13px}
.basis summary{cursor:pointer;margin-top:10px;color:var(--accent)}
.keywords{color:var(--accent);font-weight:600}
pre{padding:12px 14px;background:var(--page);border-radius:9px;overflow:auto;margin-top:8px}
.actions { padding: 16px var(--pad) 20px; border-top: 1px solid var(--line); }
.actions .btn { width: 100%; height: 44px; font-size: 15px; font-weight: 630; }
.warning { margin-bottom: 12px; color: light-dark(#a52330, #ffbac0); }
section + section { margin-top: 22px; }
a { width: fit-content; margin-top: 6px; text-decoration: none; }
blockquote {
  margin: 9px 0; padding: 13px 15px; white-space: pre-line; font-size: 15px;
  border-left: 3px solid var(--accent); background: var(--tint); border-radius: 0 9px 9px 0;
}
.show-source { margin-top: 10px; max-width: 100%; white-space: nowrap; }
.show-source span { text-overflow: ellipsis; overflow: hidden; }
.up { transform: rotate(180deg); }
pre { font: inherit; white-space: pre-wrap; max-height: 230px; }
ol { padding: 0 0 0 20px; margin: 0; }
li { margin-top: 7px; padding-left: 3px; }
li::marker { font-weight: 700; }
.spinner { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 540px) {
  .sheet { --pad: 17px; max-height: calc(100dvh - 28px); }
  .heading, .content, .actions { padding-block: 14px; }
  .actions .btn{font-size:13px;padding:0 7px}
  #role, textarea, select { font-size: 16px; }
}
</style>
