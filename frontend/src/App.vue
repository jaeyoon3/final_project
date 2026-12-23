<script setup>
import { ref,computed,watch,nextTick,onMounted,onUnmounted } from 'vue'
import { Search, Moon, Sun, Star, ChevronDown, ChevronRight, ChevronLeft, ArrowDownWideNarrow, ArrowUpWideNarrow, GitCompareArrows, BriefcaseBusiness, RefreshCw, X, SlidersHorizontal, Files } from 'lucide-vue-next'
import {types,fromApi,withExcerpts,hasDartCode,calendarMessage} from './domain/company/filings.js'
import {samples,sampleFilings} from '@catalog'
import {getCompany,refreshCompany,getCalendar,checkCalendar} from './api/api.js'
import {addedFilings, formatChecked} from './domain/company/updates.js'
import Changes from './components/company/Changes.vue'
import {periodLabel, compatiblePeriod} from './domain/company/calendar.js'
import CompanyMark from './components/company/CompanyMark.vue'
import CompanySearch from './components/company/CompanySearch.vue'
import FilingDialog from './components/company/FilingDialog.vue'
import Activity from './components/company/Activity.vue'
import Market from './components/market/Market.vue'
import Landing from './pages/Landing.vue'
import MyPage from './pages/MyPage.vue'
import MyApplications from './components/application/MyApplications.vue'
import Guide from './components/application/Guide.vue'
import Account from './components/account/Account.vue'
import {demo as sampleOnly} from './config/deployment.js'

// A primitive local binding lets Vue and Rollup remove the account UI from Pages.
const demo = sampleOnly === true

function saved(key, fallback){
  try { return JSON.parse(localStorage.getItem(key)) ?? fallback } catch { return fallback }
}
function persist(key,value) {
  try {localStorage.setItem(key,JSON.stringify(value))} catch { notice.value='이 탭에서만 유지됩니다.' }
}
const sample=samples.length>0
const mode=sample?'sample':'api'
const darkKey=demo?'forest-pages-dark':'forest-dark'
const dark=ref(saved(darkKey,false))
const company=ref(samples[0]??null), detail=ref(null)
const account=ref(null)
const accountMenu=ref(null)
const myPage=ref(false)
const exploring=ref(false)
const marketSummary=ref({total:null, loading:true})
const exploreTitle=ref(null)
function startExplore(){
  if(sample){modal.value='search';return}
  home()
  exploring.value=true
  nextTick(()=>exploreTitle.value?.focus({preventScroll:true}))
}
function openProfile(){
  if(!account.value)return
  modal.value=''
  myPage.value=true
  window.scrollTo({top:0,behavior:'instant'})
}
watch(account,()=>{myPage.value=false})
const guidePage=ref(false),opening=ref(null)
const practiceFavorites=ref([])
const favorites=ref([]), onlyStars=ref(false)
const storageScope=import.meta.env.VITE_STORAGE_SCOPE || (import.meta.env.DEV ? 'dev' : 'service')
const starsKey=computed(()=>account.value ? 'forest-stars-'+storageScope+'-'+mode+'-'+account.value : null)
watch(starsKey,key=>{
  if(!key){favorites.value=sample?practiceFavorites.value:[];return}
  const list=saved(key,[])
  const valid=Array.isArray(list)?list.filter(item=>item?.mode===mode):[]
  favorites.value=sample?samples.filter(s=>valid.some(row=>row.companyId===s.companyId))
    .map(s=>({...s,mode})):valid.filter(row=>Number.isSafeInteger(row.companyId)&&row.name)
},{immediate:true})
const busy=ref(false), notice=ref(''), modal=ref(''), initial=ref(null)
const currentYear=sample?2026:Number(new Intl.DateTimeFormat('en-US',{timeZone:'Asia/Seoul',year:'numeric'}).format(new Date()))
const calendar=ref(null),calendarError=ref(''),calendarBusy=ref(false)
const interpretation=ref([])
const comparison=ref(null), titleInput=ref(null), titleToggle=ref(null), companyTitle=ref(null)
const recent=ref(null), checked=ref(false)
const year=ref(currentYear),kind=ref(''),period=ref(''),asc=ref(false),page=ref(1)
const query=ref(''), searching=ref(false)
const savedRows=computed(()=>fromApi(detail.value))
const hasCode=computed(()=>hasDartCode(company.value))
const years=computed(()=>{
  if(sample || hasCode.value) return [currentYear,currentYear-1,currentYear-2]
  const values=[...new Set(savedRows.value.map(r=>Number(r.date.slice(0,4))).filter(Boolean))]
  return values.length?values:[new Date().getFullYear()]
})
const rows=computed(()=>sample ? sampleFilings(company.value,year.value) :
 calendar.value?.year===year.value ? withExcerpts(calendar.value,detail.value) :
 savedRows.value.filter(r=>r.date.startsWith(String(year.value))||(!r.date&&year.value===years.value[0])))
const unverified=computed(()=>!sample && !calendar.value && !rows.value.length)
const calendarNotice=computed(()=>calendarMessage({company:company.value,year:year.value,
  busy:calendarBusy.value,error:calendarError.value,calendar:calendar.value,count:rows.value.length}))
const subset=computed(()=>rows.value.filter(row=>!kind.value||row.type===kind.value))
watch(calendar,()=>{comparison.value=null},{flush:'sync'})
watch(comparison,()=>{interpretation.value=[]},{flush:'sync'})
watch(account,(id,previous)=>{
  if(previous && id!==previous && modal.value==='guide'){
    modal.value=''
    notice.value='다시 로그인한 후 저장된 지원과 문서를 확인해 주세요.'
  }
},{flush:'sync'})
const dated=computed(()=>rows.value.filter(r=>r.date.startsWith(period.value)))
const selected=computed(()=>{
  const arr=dated.value.filter(r=>(!kind.value||r.type===kind.value)&&r.title.toLowerCase().includes(query.value.trim().toLowerCase()))
  return asc.value?arr.reverse():arr
})
const pageSize=7
const maxPage=computed(()=>Math.max(1,Math.ceil(selected.value.length/pageSize)))
const shown=computed(()=>selected.value.slice((page.value-1)*pageSize,page.value*pageSize))
const groups=computed(()=>types.map((type,i)=>({type,i,count:dated.value.filter(r=>r.type===type).length})))
const donut=computed(()=>{
  let start=0
  if(!dated.value.length)return 'var(--l0)'
  const pieces=groups.value.filter(g=>g.count).map(g=>{
    const from=start
    start+=360*g.count/dated.value.length
    return 'var(--type'+g.i+') '+from+'deg '+start+'deg'
  })
  return 'conic-gradient('+pieces.join(',')+')'
})
const favoriteIndex=computed(()=>favorites.value.findIndex(x=>x.mode===mode&&x.companyId===company.value.companyId))
const metadata=computed(()=>[company.value.code||company.value.corpCode,company.value.market,company.value.sector||company.value.address].filter(Boolean).join('   ·   '))
function withLogin(message, action){
  if(demo || sample || account.value)return action()
  modal.value=''
  accountMenu.value.requestLogin(message,action)
}
function openFavorites(){
  withLogin('로그인하면 저장한 관심 기업을 볼 수 있어요.',()=>{modal.value='favorites'})
}
function filterFavorites(){
  withLogin('로그인하면 관심 기업의 공시만 모아 볼 수 있어요.',()=>{
    if(exploring.value && !company.value && !myPage.value)onlyStars.value=true
  })
}
function toggleFavorite(){
  const {companyId,name}=company.value
  const add=favoriteIndex.value<0
  withLogin(`로그인하면 ${name} 관심 등록을 완료해요.`,()=>{
    if(company.value?.companyId!==companyId)return
    // A guest may already have saved this company on their account.
    if(add && favoriteIndex.value<0)favorites.value.push({...company.value,mode})
    else if(!add && favoriteIndex.value>=0)favorites.value.splice(favoriteIndex.value,1)
    else return
    if(starsKey.value)persist(starsKey.value,favorites.value)
  })
}
let calendarRequest
function clearCalendar(){
  calendarRequest?.abort()
  recent.value=null
  checked.value=false
  calendar.value=null
  calendarError.value=''
  calendarBusy.value=false
}
async function loadYear(manual=false){
  manual=manual===true
  const id=company.value?.companyId
  if(demo || sample || !hasCode.value || !id || !detail.value)return
  calendarRequest?.abort()
  const req=calendarRequest=new AbortController()
  const before=calendar.value?.year===year.value?calendar.value:null
  recent.value=null
  checked.value=false
  if(calendar.value?.year!==year.value)calendar.value=null
  calendarBusy.value=true
  calendarError.value=''
  try{
    const next=await (manual?checkCalendar:getCalendar)(id,year.value,req.signal)
    if(req.signal.aborted)return
    if(next.year!==year.value||!Array.isArray(next.disclosures))throw new Error()
    if(manual){
      recent.value=addedFilings(before,next)
      checked.value=true
    }
    calendar.value=next
  }catch(error){
    if(!req.signal.aborted)calendarError.value=error.status||'network'
  }finally{ if(!req.signal.aborted)calendarBusy.value=false }
}
function chooseYear(value){
  year.value=value
  loadYear()
}
function toggleTitle(){
  searching.value=!searching.value
  query.value=''
  nextTick(()=>(searching.value?titleInput:titleToggle).value?.focus())
}
let switching,desiredDark=dark.value
function toggleTheme(){
  desiredDark=!desiredDark
  switching?.skipTransition()
  const apply=async()=>{dark.value=desiredDark;await nextTick()}
  if(!document.startViewTransition || matchMedia('(prefers-reduced-motion: reduce)').matches){
    apply()
    return
  }
  const root=document.documentElement
  root.classList.add('theme-snapshot')
  const active=switching=document.startViewTransition(apply)
  active.ready.catch(()=>{})
  active.finished.finally(()=>{
    if(switching===active){root.classList.remove('theme-snapshot');switching=null}
  })
}
function home(){
  onlyStars.value=false
  exploring.value=false
  myPage.value=false
  window.scrollTo({top:0,behavior:'instant'})
  clearCalendar()
  controller?.abort()
  busy.value=false
  notice.value=''
  modal.value=''
  detail.value=null
  company.value=samples[0]??null
  year.value=currentYear
  explore()
}
function explore(){
  kind.value=''; period.value=''; query.value=''; searching.value=false; asc.value=false; page.value=1
}
watch([query,kind,period,asc,year],()=>page.value=1)
watch(year,()=>{period.value='';query.value=''})
watch(dark,v=>{ document.documentElement.classList.toggle('dark',v);persist(darkKey,v) },{immediate:true})
let controller
async function load(next,nextMode,refresh=false){
  if(nextMode!==mode)return
  myPage.value=false
  modal.value=''
  controller?.abort()
  const req=controller=new AbortController()
  notice.value=''
  if(!refresh){
    clearCalendar()
    explore()
    detail.value=null
    company.value=next
    nextTick(()=>{
      window.scrollTo({top:0,behavior:'instant'})
      companyTitle.value?.focus({preventScroll:true})
    })
    year.value=currentYear
  }
  busy.value=false
  if(demo || sample)return
  busy.value=true
  try{
    const data=await (refresh?refreshCompany:getCompany)(next.companyId,req.signal)
    if(req.signal.aborted)return
    detail.value=data
    company.value=data.company
    if(!refresh||!years.value.includes(year.value))year.value=years.value[0]
    loadYear()
    if(data.refreshStatus==='FAILED')notice.value='정기보고서 갱신에 실패했습니다. 연간 공시 조회는 별도로 진행됩니다.'
    else if(refresh)notice.value=data.refreshStatus==='CACHED'?'최근 24시간 안에 확인한 정기보고서입니다.':'정기보고서 확인을 마쳤습니다.'
  }catch(e){ if(!req.signal.aborted)notice.value=refresh?'갱신하지 못했습니다. 기존 자료를 유지합니다.':'서버에서 기업을 불러오지 못했습니다. 연결 상태를 확인해 주세요.' }
  finally{ if(!req.signal.aborted)busy.value=false }
}
function filter(v){
  const next=kind.value===v?'':v
  period.value=compatiblePeriod(rows.value,period.value,next)
  kind.value=next
  query.value=''
}
function openFiling(row){initial.value=row;modal.value='filing'}
watch(modal,key=>{
  if(key!=='guide'){guidePage.value=false;opening.value=null}
},{flush:'sync'})
watch(account,()=>{
  onlyStars.value=false
  if(modal.value==='library'||modal.value==='favorites')modal.value=''
})
watch([company,myPage],()=>{onlyStars.value=false})
function openApplication(row,guideId){
  const owner=account.value
  if(!owner)return
  load({companyId:row.companyId,name:row.companyName},mode)
  initial.value=null
  opening.value={applicationId:row.applicationId,guideId}
  modal.value='guide'
}
function leaveGuide(){
  modal.value=''
  nextTick(()=>companyTitle.value?.focus({preventScroll:true}))
}
function prepare(row){
  initial.value=row||selected.value.find(r=>r.id===comparison.value?.current?.rceptNo)||selected.value.find(r=>r.type==='정기보고서'&&r.body)||selected.value.find(r=>r.type==='정기보고서')||selected.value[0]||rows.value[0]||null
  const {companyId,name}=company.value
  withLogin(`로그인하면 ${name} 지원 준비를 이어서 할 수 있어요. 내 PDF를 저장하고 다음 지원에도 사용할 수 있습니다.`,()=>{
    if(company.value?.companyId===companyId)modal.value='guide'
  })
}
function shortcut(event){
  if(!modal.value &&event.key==='/' && !event.ctrlKey&&!event.metaKey &&!event.target.matches('input,textarea,select')){
    event.preventDefault();modal.value='search'
  }
}
onMounted(()=>window.addEventListener('keydown',shortcut))
onUnmounted(()=>{controller?.abort();calendarRequest?.abort();window.removeEventListener('keydown',shortcut)})
</script>

<template>
  <header><div class="shell top">
    <button class="brand" @click="home" aria-label="커리어숲 홈"><span class="logo"><i v-for="i in 9" :key="i"></i></span>커리어숲</button>
    <button :class="!guidePage&&!myPage&&(exploring||company)?'navon':'explore-link'" @click="startExplore">기업 탐색</button>
    <button class="navfav" @click="openFavorites" aria-label="관심 기업" aria-haspopup="dialog"><Star :size="19"/><span>관심 기업</span><b v-if="favorites.length">{{favorites.length}}</b></button>
    <button v-if="account&&!demo&&!sample" class="my-guides" :class="guidePage?'navon':'navfav'" aria-label="내 지원 가이드" @click="modal='library'"><BriefcaseBusiness :size="18"/><span>내 지원 가이드</span></button>
    <button class="searchbox" @click="modal='search'" aria-label="기업 검색"><Search :size="18"/><span>기업명 검색</span><kbd>/</kbd></button>
    <button class="icon" @click="toggleTheme" :aria-label="dark?'밝은 화면':'어두운 화면'"><Sun v-if="dark" :size="19"/><Moon v-else :size="19"/></button>
    <Account v-if="!demo" ref="accountMenu" @identity="account=$event" @profile="openProfile" />
  </div></header>
  <MyPage v-if="!demo && myPage && account && accountMenu?.user" :user="accountMenu.user" :library="accountMenu.library"
    :account-menu="accountMenu" :expires-at="accountMenu.expiresAt" :busy="accountMenu.busy" @open="openApplication"
    @extend="accountMenu.extend()" @logout="accountMenu.logout()" @home="startExplore" @google="accountMenu.open()"/>
  <Landing v-if="!myPage && !company && !exploring" v-bind="marketSummary" @explore="startExplore" />
  <main v-if="!myPage && !company" v-show="exploring" class="shell">
    <section class="welcome">
      <h1 ref="exploreTitle" tabindex="-1">어느 기업에 지원하시나요?</h1>
      <p>기업 공시와 내 포트폴리오를 연결해 자기소개서와 면접을 준비하세요.</p>
      <button class="start-search" @click="modal='search'"><Search :size="19"/>기업명으로 검색<ChevronRight :size="19"/></button>
      <button v-if="favorites.length" class="saved-link" @click="openFavorites"><Star :size="16"/>관심 기업에서 선택</button>
    </section>
    <Market v-if="!demo && !sample" :active="exploring" @summary="marketSummary=$event" :favorites="favorites"
      :signed-in="!!account" :only-stars="onlyStars" @favorites="filterFavorites" @all="onlyStars=false"
      @select="load" @search="modal='search'" />
  </main>
  <main v-else-if="!myPage && company" v-show="!guidePage" class="shell" :key="company.companyId">
    <section class="company">
      <span v-if="sample" class="badge" :style="{background:company.brand}">{{company.short}}</span>
      <CompanyMark v-else :company="company"/>
      <div class="identity">
        <h1 ref="companyTitle" tabindex="-1"><button @click="modal='search'">{{company.name}}<ChevronDown :size="20"/></button></h1>
        <p>{{metadata||'기업 공시'}}</p>
      </div>
      <button class="btn star" :aria-pressed="favoriteIndex>=0" :aria-label="favoriteIndex>=0?'관심 기업 해제':'관심 기업 등록'" @click="toggleFavorite">
        <Star :size="17" :fill="favoriteIndex>=0?'#ffbe37':'none'" :color="favoriteIndex>=0?'#eb9f0d':'currentColor'"/><span>{{favoriteIndex>=0?'관심 등록됨':'관심 등록'}}</span>
      </button>
      <button class="btn primary" @click="prepare()" :disabled="busy"><BriefcaseBusiness :size="17"/>지원 준비</button>
    </section>
    <div v-if="!demo && !sample" class="api-line">
      <span v-if="!detail">기업 정보</span>
      <span v-else-if="calendarBusy && !unverified" role="status">{{calendarNotice}}</span>
      <span v-else-if="calendar">{{calendar.year}}년 접수 공시 · 지분공시 제외 · OpenDART · {{formatChecked(calendar.checkedAt)}} 확인</span>
      <span v-else-if="rows.length">저장된 최근 공시 중 {{year}}년 {{rows.length}}건</span>
      <span v-else>{{year}}년 공시 조회</span>
      <button class="btn" v-if="!busy && !detail" @click="load(company,'api')">다시 시도</button>
      <div class="sync-actions" v-else-if="hasCode && detail">
        <button class="btn" :disabled="busy||calendarBusy" @click="load(company,'api',true)">{{busy?'갱신 중':'정기보고서 갱신'}}</button>
        <button class="btn" :disabled="busy||calendarBusy" @click="loadYear(true)" title="선택 연도의 공시 목록을 다시 조회합니다. 1분 이내에는 같은 확인 결과를 사용합니다."><RefreshCw :size="15"/>{{calendarBusy?'확인 중':'공시 업데이트 확인'}}</button>
      </div>
    </div>
    <p class="notice" v-if="!sample && detail && !unverified && (calendarError || !hasCode)" role="status">
      {{calendarNotice}} <button v-if="calendarError" @click="loadYear">다시 확인</button>
    </p>
    <p class="notice" v-if="notice" role="status">{{notice}}</p>
    <section class="notice update-result" v-if="checked && calendar" role="status">
      <span>{{recent===null?'선택 연도의 공시 목록을 불러왔습니다.':recent.length?'직전 목록보다 공시 '+recent.length+'건이 추가됐습니다.':'직전 목록 이후 새로 접수된 공시가 없습니다.'}} <small>1분 이내에는 같은 확인 결과를 사용합니다.</small></span>
      <button v-for="filing of recent||[]" :key="filing.id" @click="openFiling(filing)">{{filing.date}} · {{filing.title}}</button>
    </section>
    <div v-if="!sample&&!detail" class="panel placeholder">{{busy?'기업 공시를 불러오는 중입니다.':'기업을 다시 검색해 주세요.'}}</div>
    <div v-else-if="unverified" class="panel placeholder calendar-state" role="status">
      <p>{{calendarNotice}}</p>
      <select v-if="hasCode" class="btn" aria-label="연도 선택" :value="year" @change="chooseYear(Number($event.target.value))">
        <option v-for="y in years" :key="y" :value="y">{{y}}년</option>
      </select>
      <button v-if="calendarError" @click="loadYear">다시 확인</button>
      <button v-else-if="!hasCode" @click="modal='search'">기업 다시 찾기</button>
    </div>
    <template v-else>
      <Activity :company-name="company.name" :rows="subset" :year="year" :years="years" :kind="kind" :period="period"
        @year="chooseYear" @pick="period=$event" @clear-kind="filter('')"/>
      <Changes v-if="!demo && !sample && calendar && rows.length" :company-id="company.companyId" :year="year" :calendar="calendar" :rows="rows"
        :account-id="account" :account-menu="accountMenu" @comparison="comparison=$event" @interpreted="interpretation=$event" @prepare="prepare" @refresh="loadYear(true)"/>
      <div class="lower">
        <section class="panel records">
          <div class="list-head">
            <h2>{{period?periodLabel(period)+' 공시':'공시 내역'}}</h2><small aria-live="polite">{{selected.length.toLocaleString('ko-KR')}}건</small>
            <button class="icon" ref="titleToggle" aria-label="공시 제목 검색" :aria-expanded="searching" @click="toggleTitle"><Search :size="17"/></button>
            <label class="btn select-kind"><SlidersHorizontal :size="15"/>{{kind||'전체 유형'}} <ChevronDown :size="14"/>
              <select :value="kind" aria-label="공시 유형" @change="filter($event.target.value)"><option value="">전체 유형</option><option v-for="v in types" :key="v">{{v}}</option></select>
            </label>
            <button class="icon" :aria-label="asc?'최신순으로':'오래된 순으로'" :title="asc?'최신순으로':'오래된 순으로'" @click="asc=!asc"><ArrowUpWideNarrow v-if="asc" :size="17"/><ArrowDownWideNarrow v-else :size="17"/></button>
          </div>
          <div v-if="searching" class="field-row"><input ref="titleInput" v-model="query" placeholder="공시 제목 검색" aria-label="공시 제목" @keydown.esc="toggleTitle"><button aria-label="검색 닫기" @click="toggleTitle"><X :size="16"/></button></div>
          <div v-if="shown.length">
            <button class="record" v-for="row in shown" :key="row.id" @click="openFiling(row)">
              <time>{{row.date.replaceAll('-','.')||'날짜 미제공'}}</time><span class="tag" :class="'tag'+types.indexOf(row.type)">{{row.type}}</span>
              <span class="subject">{{row.title||'제목 미제공'}}</span><ChevronRight :size="17"/>
            </button>
            <div v-if="maxPage>1" class="pager">
              <button class="icon" :disabled="page===1" aria-label="이전 페이지" @click="page--"><ChevronLeft :size="16"/></button>
              <span>{{page}} <em>/</em> {{maxPage}}</span>
              <button class="icon" :disabled="page>=maxPage" aria-label="다음 페이지" @click="page++"><ChevronRight :size="16"/></button>
            </div>
          </div>
          <div v-else class="placeholder calendar-state"><Files :size="26"/><p>{{!sample && !rows.length ? calendarNotice : '선택한 조건에 맞는 공시가 없습니다.'}}</p><button v-if="period||kind||query" @click="explore()">조건 초기화</button></div>
        </section>
        <aside class="panel distribution">
          <h2>공시 유형별 분포</h2>
          <div class="analysis">
            <button class="donut" :style="{background:donut}" @click="filter('')" aria-label="모든 유형 보기"><span><b>{{dated.length}}</b>전체 공시</span></button>
            <div class="keys">
              <button v-for="g in groups" :key="g.type" :class="{current:kind===g.type}" :aria-pressed="kind===g.type" @click="filter(g.type)">
                <i :style="{background:'var(--type'+g.i+')'}"></i>{{g.type}}<strong>{{g.count}}건</strong>
              </button>
            </div>
          </div>
          <button class="btn compare" :disabled="rows.length<2" @click="openFiling(null)"><GitCompareArrows :size="17"/>공시 비교</button>
        </aside>
      </div>
    </template>
    <footer v-if="!sample">출처 · 금융감독원 OpenDART　지분공시를 제외한 공시를 제목에 따라 분류합니다.</footer>
  </main>
  <CompanySearch v-if="modal==='search'||modal==='favorites'" :samples="samples" :initial-mode="mode" :only-favorites="modal==='favorites'" :favorites="favorites" @select="load" @close="modal=''"/>
  <FilingDialog v-if="modal==='filing'" :rows="rows" :initial="initial" :sample="sample" :name="company.name" @close="modal=''" @prepare="prepare"/>
  <MyApplications v-if="!demo&&account&&modal==='library'" :key="account" :library="accountMenu.library" @open="openApplication" @close="modal=''"/>
  <Guide v-if="modal==='guide' && (demo || sample || account)" :key="company.companyId+'-'+account"
    :opening="opening" @page="guidePage=$event" :company-id="company.companyId" :year="year" :library="demo||sample?null:accountMenu.library"
    :comparison="comparison" :interpretation="interpretation" :loading="calendarBusy" :rows="rows" :initial="initial" :name="company.name" @close="leaveGuide">
    <template v-if="!demo && account && accountMenu" #session>
      <div class="renew" role="status" v-if="accountMenu.feedback || (accountMenu.remaining>0 && accountMenu.remaining<=5)">
        <template v-if="accountMenu.feedback">{{accountMenu.feedback}}</template>
        <template v-else>로그인 만료까지 {{accountMenu.remaining}}분
          <button type="button" :disabled="accountMenu.busy" @click="accountMenu.extend()">시간 연장</button>
        </template>
      </div>
    </template>
  </Guide>
</template>

<style scoped>
.renew{padding:8px var(--pad);border-bottom:1px solid var(--line);color:var(--ink)}
.renew button{color:var(--accent);font-weight:700;margin-inline-start:12px;min-height:32px}
.my-guides svg{display:none}
.explore-link{color:var(--muted);font-weight:630}
@media(max-width:760px){.shell .explore-link{display:none}}
@media(max-width:960px){.my-guides svg{display:block}.my-guides span{display:none}.top .my-guides{display:flex}}
@media(max-width:400px){.shell.top:has(.my-guides){gap:8px}}
.welcome h1:focus,.company h1:focus{outline:none}
.calendar-state{height:auto;min-height:180px;padding:20px;text-align:center;line-height:1.6;word-break:keep-all}
</style>
