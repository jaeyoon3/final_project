<script setup>
import { computed, watch, onBeforeUnmount, ref, shallowRef } from 'vue'
import { ArrowUpRight, RefreshCw, ChevronsLeft, ChevronsRight } from 'lucide-vue-next'
import { getCalendar, getActivity, getDay, searchCompanies } from '../../api/api.js'
import FavoriteFilter from './FavoriteFilter.vue'
import JobGrass from '../common/JobGrass.vue'
import JobChoLabel from '../common/JobChoLabel.vue'
import { dayView, localPage, portalDay, officialDay, matchesPage, readDay } from '../../domain/market/dayList.js'
import { createDayPrefetch } from '../../domain/market/dayPrefetch.js'
import { vCompanyScroll } from '../../directives/companyScroll.js'
import { archiveRows, collectActivity, mergeActivity, fillMissing } from '../../domain/market/history.js'
import { jobYear, koreaToday, parseActivity, favoriteDays } from '../../domain/market/jobcho.js'
import { periodLabel } from '../../domain/company/calendar.js'
import { companyMatch, marketDays, landingSummary } from '../../domain/market/market.js'

const props = defineProps({ active:{type:Boolean, default:true}, favorites:{type:Array,default:()=>[]}, signedIn:Boolean, onlyStars:Boolean })
const emit = defineEmits(['select','search','summary','favorites','all'])
const opening = ref('')
const unavailable = ref('')
let lookup
function cancelLookup() {
  lookup?.abort()
  opening.value = unavailable.value = ''
}
async function showCompany(row) {
  cancelLookup()
  const task = lookup = new AbortController()
  opening.value = row.rceptNo
  try {
    const page = await searchCompanies(row.corpCode, null, task.signal)
    if (task.signal.aborted) return
    const company = companyMatch(page, row.corpCode)
    if (company) emit('select', company, 'api')
    else unavailable.value = row.companyName + '의 고유번호 ' + row.corpCode + '가 기업 목록에 없습니다. 공시 제목으로 원문을 확인하세요.'
  } catch {
    if (!task.signal.aborted) unavailable.value = '기업 정보를 불러오지 못했습니다. 기업명을 다시 눌러 주세요.'
  } finally {
    if (!task.signal.aborted) opening.value = ''
  }
}
const onlyStars=computed(()=>props.signedIn && props.onlyStars), chosen=ref([])
const starList=computed(()=>props.favorites.filter(c=>/^\d{8}$/.test(c.corpCode)))
const targets=computed(()=>chosen.value.length?starList.value.filter(c=>chosen.value.includes(c.companyId)):starList.value)
const end=ref(koreaToday())
const year=computed(()=>jobYear(end.value))
const counts=ref({}), selected=ref(''), busy=ref(false), error=ref(false)
const byDay=ref(new Map()), listing=ref(false), listError=ref(0)
const view=shallowRef(null)
const prefetch=createDayPrefetch()
const prefix=shallowRef(null)
const visible=computed(()=>prefix.value ?? view.value)
const page=computed(()=>visible.value?.page ?? 1)
const pageRows=computed(()=>visible.value?.rows ?? [])
const placeholders=computed(()=>prefix.value?Math.min(10,prefix.value.count-(page.value-1)*10)-pageRows.value.length:0)
const portal=computed(()=>view.value?.source==='portal')
const savedApi=computed(()=>view.value?.source==='saved')
const preview=computed(()=>view.value?.source==='preview')
const known=computed(()=>Object.keys(counts.value).length)
const total=computed(()=>Object.values(counts.value).reduce((n,x)=>n+x,0))
const count=computed(()=>counts.value[selected.value]??0)
const last=computed(()=>view.value?Math.ceil(view.value.count/10):0)
const fmt=n=>n.toLocaleString('ko-KR')
const localEnabled=import.meta.env.DEV && import.meta.env.VITE_MARKET_ARCHIVE==='1'
const historyDays=ref({})
const recovered=ref({})
const restored=computed(()=>Object.keys(recovered.value))
const restoredTotal=computed(()=>restored.value.reduce((n,d)=>n+counts.value[d],0))
const sourceLink=computed(()=>'https://dart.fss.or.kr/dsac001/mainAll.do?selectDate='+selected.value.replaceAll('-','.'))
const summary=computed(()=>{
  if(!known.value)return '공시 활동'
  if(!restored.value.length)return (known.value<365?'확인분 ':'')+fmt(total.value)+'건'
  return known.value+'일 확인'
})
function fromApi(rows) {
  mergeActivity(counts.value,rows)
  if(view.value?.source==='api' && view.value.count!==count.value)prefetch.clear()
  for(const row of rows)delete recovered.value[row.date]
}
async function officialSnapshot(signal){
  if(!localEnabled)return []
  try{
    const response=await fetch('./.local/opendart/activity.json',{mode:'same-origin',cache:'no-store',signal})
    if(!response.ok)return []
    const data=await response.json()
    if(data.source!=='OPENDART_ACTIVITY' || data.end>end.value || data.end<year.value.dates[0])return []
    return parseActivity({...data,checkedAt:data.days[0].checkedAt},data.end,365)
      .filter(row=>row.date>=year.value.dates[0] && row.date<=end.value)
  }catch{return []}
}
async function savedApiList(date){
  if(!localEnabled || !year.value.dates.includes(date))return null
  try{
    const response=await fetch('./.local/opendart/'+date+'.json',{mode:'same-origin',cache:'no-store'})
    if(!response.ok)return null
    return officialDay(await response.json(),date)
  }catch{return null}
}
async function loadHistory(signal){
  if(!localEnabled || onlyStars.value || signal.aborted)return
  try{
    const response=await fetch('./.local/history/index.json',{mode:'same-origin',cache:'no-store',signal})
    if(!response.ok)return
    const rows=archiveRows(await response.json(),year.value.dates)
    if(signal.aborted || onlyStars.value)return
    for(const row of rows)historyDays.value[row.date]=row
    for(const date of fillMissing(counts.value,rows))recovered.value[date]=true
  }catch{ /* Missing local archive or cancelled request. */ }
}
async function savedList(date){
  const entry=historyDays.value[date]
  if(!localEnabled || !entry)return null
  try{
    const response=await fetch('./.local/history/'+date+'.json',{mode:'same-origin'})
    if(!response.ok)return null
    const data=await response.json()
    if(entry.checkedAt!==data.checkedAt || entry.count!==data.count ||
       entry.originalCount!==data.originalCount)return null
    return portalDay(data,date)
  }catch{return null}
}
const clock=new Intl.DateTimeFormat('ko-KR',{timeZone:'Asia/Seoul',month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit',hour12:false})
let request,detail,archive
async function latestLocalSnapshot(){
  // Development only. A dated, public DART response may be kept outside the source tree.
  if(!import.meta.env.DEV || import.meta.env.VITE_MARKET_ARCHIVE!=='1')return null
  try{
    if(!archive)archive=fetch('./.local/market-archive.json',{mode:'same-origin'}).then(r=>r.json())
    const data=await archive
    const days=marketDays(data.preview)
    const finish=days.at(-1).date
    if(finish>end.value || finish<year.value.dates[0] || !data.activity?.length || data.activity.length>365)return null
    return {days,stamp:clock.format(new Date(data.preview.checkedAt)),
      activity:parseActivity({days:data.activity,checkedAt:data.checkedAt},finish,data.activity.length)}
  }catch{return null}
}
async function backupDay(date){
  if(localEnabled){
    const savedApi=await savedApiList(date)
    if(savedApi)return savedApi
    const historical=await savedList(date)
    if(historical)return historical
    try{
      const response=await fetch('./.local/dart-recent.json',{mode:'same-origin'})
      if(response.ok){
        const data=await response.json()
        if(data.date===date)return portalDay(data,date)
      }
    }catch{ /* The 28-day OpenDART preview is independent of this optional public list. */ }
  }
  const saved=await latestLocalSnapshot()
  const found=saved?.days.find(d=>d.date===date)
  return found?.filings.length?dayView(date,found.filings,'preview',saved.stamp):null
}
async function showDay(date,index=1,refresh=false){
  cancelLookup()
  detail?.abort()
  const task=detail=new AbortController()
  if(refresh || date!==selected.value)prefetch.clear()
  if(date!==selected.value)view.value=null
  selected.value=date
  prefix.value=null
  listing.value=false
  listError.value=0
  if(!count.value){prefetch.clear();view.value=null;return}
  if(!props.active)return
  if(onlyStars.value){
    const rows=byDay.value.get(date)||[]
    view.value=localPage(dayView(date,rows,'favorites'),index)
    return
  }
  if((portal.value || savedApi.value) && !refresh){
    view.value=localPage(view.value,index)
    return
  }
  const warm=prefetch.take(view.value,index)
  if(warm && !warm.partial){
    view.value=warm
    prefetch.remember(warm)
    return
  }
  prefix.value=warm
  listing.value=true
  try{
    const stored=!refresh && date!==end.value && index===1?await savedApiList(date):null
    const current=stored && stored.count===count.value && Date.now()-Date.parse(stored.stamp)<86400000
    const cached=current?stored:!refresh && recovered.value[date]?await savedList(date):null
    if(task.signal.aborted)return
    let next=cached||await readDay({date,page:index,signal:task.signal,current:view.value,
      getDay,backup:backupDay,prefix:warm})
    if(task.signal.aborted)return
    if(!next && index>1 && view.value?.source==='api'){
      const archived=await savedApiList(date)
      if(task.signal.aborted)return
      if(archived && matchesPage(archived,view.value) && index<=Math.ceil(archived.count/10))
        next=localPage(archived,index)
    }
    if(!next){listError.value=index;return}
    view.value=next
    if(next.source==='api')fromApi([{date,count:next.count}])
    prefetch.remember(next)
  }finally{
    if(!task.signal.aborted){
      prefix.value=null
      listing.value=false
    }
  }
}
async function load(reset=false){
  prefix.value=null
  prefetch.clear()
  cancelLookup()
  request?.abort()
  detail?.abort()
  const task=request=new AbortController()
  const signal=task.signal
  const doRefresh=!!selected.value && !reset
  const today=koreaToday()
  if(reset || end.value!==today){
    end.value=today
    selected.value=''
    view.value=null
    counts.value={}
    historyDays.value={}
    recovered.value={}
    byDay.value=new Map()
  }
  listing.value=error.value=false
  listError.value=0
  busy.value=true
  const {dates,weekdays}=year.value
  const initial=()=>weekdays.findLast(d=>counts.value[d]) || weekdays.at(-1)
  try{
    if(onlyStars.value){
      if(!targets.value.length)return
      const items=[]
      const years=[...new Set(dates.map(d=>Number(d.slice(0,4))))].reverse()
      // Bound company calls. A partial failure must never look like zero filings.
      for(const y of years){
        const targetYear=[]
        for(const company of targets.value){
          const calendar=await getCalendar(company.companyId,y,signal)
          if(signal.aborted)return
          targetYear.push({company,calendar,year:y})
        }
        items.push(...targetYear)
        byDay.value=favoriteDays(items,dates[0],today)
        for(const date of dates.filter(d=>Number(d.slice(0,4))===y))counts.value[date]=byDay.value.get(date)?.length||0
        if(y===years[0] || !selected.value)showDay(selected.value||initial())
      }
      return
    }
    const apiDays=await officialSnapshot(signal)
    if(signal.aborted)return
    fillMissing(counts.value,apiDays)
    const saved=known.value<365?await latestLocalSnapshot():null
    if(signal.aborted)return
    if(saved)fillMissing(counts.value,saved.activity.filter(row=>row.date>=dates[0] && row.date<=today))
    if(known.value<365)await loadHistory(signal)
    if(signal.aborted)return
    if(!selected.value && known.value)showDay(initial())
    const {complete}=await collectActivity(dates,{
      signal,
      fetchChunk:async(end,size,s)=>{
        const data=await getActivity(end,size,s)
        return parseActivity(data,end,size).map(row=>{
          const copy=apiDays.find(day=>day.date===row.date)
          return copy && Date.parse(copy.checkedAt)>Date.parse(data.checkedAt) ? copy : row
        })
      },
      accept(rows){
        fromApi(rows)
        if(!selected.value || rows.some(row=>row.date===selected.value && !listing.value && !view.value))
          showDay(selected.value||initial(),1,true)
      }
    })
    if(signal.aborted)return
    if(!selected.value && known.value)showDay(initial())
    if(!complete)error.value=true
    if(doRefresh && selected.value && !listing.value && view.value && !onlyStars.value)
      showDay(selected.value,1,true)

  }catch{
    if(!signal.aborted)error.value=true
  }finally{ if(!signal.aborted)busy.value=false }
}
watch(()=>props.favorites,()=>{
  if(onlyStars.value || chosen.value.length)chosen.value=[]
},{deep:true})
watch([onlyStars,chosen],()=>load(true),{immediate:true})
// The landing page needs the market aggregate, never a filtered subtotal or a list of documents.
watch([total,known,busy,onlyStars], ([sum,days,loading,filtered])=>{
  const value=landingSummary(sum,days,loading,filtered)
  if(value)emit('summary',value)
},{immediate:true})
watch(()=>props.active,active=>{
  if(!active){
    cancelLookup()
    detail?.abort()
    prefetch.clear()
    prefix.value=null
    listing.value=false
  }else if(selected.value && !view.value)showDay(selected.value)
})
onBeforeUnmount(()=>{request?.abort();detail?.abort();prefetch.clear();cancelLookup()})
</script>

<template>
  <section class="market panel" aria-labelledby="market-label">
    <div class="market-head">
      <h2 id="market-label"><JobChoLabel /></h2>
      <strong>{{summary}}</strong>
      <div class="scope" :class="{star:onlyStars}" role="group" aria-label="기업 범위">
        <button :aria-pressed="!onlyStars" @click="emit('all')">전체 기업</button>
        <button :aria-pressed="onlyStars" @click="emit('favorites')">{{signedIn ? '관심 기업 ' + starList.length : '관심 기업'}}</button>
      </div>
      <button class="reload" type="button" :disabled="busy" @click="load()" aria-label="공시 활동 새로고침"><RefreshCw :size="16"/></button>
    </div>
    <div class="range">{{onlyStars?'관심 기업 '+targets.length+'곳':'전체 기업'}} · 최근 365일 · {{year.dates[0]}} – {{end}} · 지분공시 제외
      <span v-if="!busy && known && known<365"> · 빈 테두리는 미확인</span>
      <span v-if="busy"> · {{onlyStars?'관심 기업을 모으고 있어요':known+' / 365일 집계 중'}}</span>
    </div>
    <div v-if="restored.length" class="range sources">
      <span>OpenDART {{known-restored.length}}일 · {{fmt(total-restoredTotal)}}건</span>
      <span>DART 공개 목록 {{restored.length}}일 · {{fmt(restoredTotal)}}건</span>
    </div>
    <FavoriteFilter v-if="onlyStars && starList.length>1" v-model="chosen" :companies="starList" />
    <p v-else-if="onlyStars && starList.length" class="range">{{starList[0].name}} · 관심 기업 1곳</p>
    <p v-if="onlyStars && !starList.length" role="status">기업 화면에서 별을 누르면 공시를 한곳에 모아 볼 수 있어요. <button @click="emit('search')">기업 찾기</button></p>
    <template v-else>
      <JobGrass :year="year" :counts="counts" :selected="selected" :busy="busy" @pick="showDay"/>
      <p v-if="error" class="partial" role="status">
        {{ known === 365 ? '최신 집계를 받지 못해 마지막 확인 자료를 표시해요.' : (365-known)+'일의 공시 건수를 확인하지 못했어요.' }}
        <button @click="load()">다시 시도</button>
      </p>
    </template>
    <template v-if="selected">
      <div class="summary" aria-live="polite" :aria-busy="listing">
        <h3>{{periodLabel(selected)}} 접수 공시</h3>
        <span>{{portal?'DART 목록 ':'총 '}}{{ fmt((portal||savedApi)?view.count:count) }}건</span>
        <div class="pagination">
          <template v-if="last>1">
            <button v-if="last>3" :disabled="page===1||listing" @click="showDay(selected,1)" aria-label="첫 공시 페이지"><ChevronsLeft :size="15"/></button>
            <button :disabled="page===1||listing" @click="showDay(selected,page-1)" aria-label="이전 공시 페이지">‹</button>
            <span>{{page}} / {{last}}</span>
            <button :disabled="page===last||listing" @click="showDay(selected,page+1)" aria-label="다음 공시 페이지">›</button>
            <button v-if="last>3" :disabled="page===last||listing" @click="showDay(selected,last)" aria-label="마지막 공시 페이지"><ChevronsRight :size="15"/></button>
          </template>
        </div>
      </div>
      <p v-if="portal" class="partial" role="status">
        <a :href="sourceLink" target="_blank" rel="noopener noreferrer">DART 최근공시</a>
        {{clock.format(new Date(view.stamp))}} 확인분 · 접수일과 제목으로 지분 변동을 걸렀어요.
        <template v-if="!recovered[selected]">JOB초 {{fmt(count)}}건과 집계 시각·범위가 달라요.</template>
        <button v-if="!listError" :disabled="listing" @click="showDay(selected,1,true)">OpenDART 재조회</button>
      </p>
      <p v-else-if="savedApi" class="partial" role="status">
        OpenDART 저장본 · {{clock.format(new Date(view.stamp))}} 수집
        <template v-if="view.count!==count"> · JOB초 {{fmt(count)}}건과 확인 시각이 달라요.</template>
        <button v-if="!listError" :disabled="listing" @click="showDay(selected,1,true)">최신 목록 확인</button>
      </p>
      <p v-else-if="preview" class="partial" role="status">
        {{view.stamp}} 기준 {{pageRows.length}}건만 확인할 수 있어요.
        <button v-if="!listError" :disabled="listing" @click="showDay(selected,1,true)">전체 목록 다시 확인</button>
      </p>
      <div class="market-list">
        <p v-if="listing && !pageRows.length" role="status">공시 목록을 확인하고 있습니다.</p>
        <p v-if="listError" class="partial" role="status">
          {{pageRows.length ? (listError===page||portal||preview||savedApi?'목록을 갱신하지 못해 기존 내용을 유지합니다.':listError+'페이지를 불러오지 못해 '+page+'페이지를 유지합니다.') : '목록을 불러오지 못했습니다.'}}
          <button @click="showDay(selected,listError,true)">다시 시도</button>
          <button v-if="listError>1" @click="showDay(selected,1,true)">처음부터 갱신</button>
        </p>
        <p v-if="unavailable" role="status">{{unavailable}}</p>
        <div class="market-row" v-for="r in pageRows" :key="r.rceptNo">
          <button type="button" :aria-busy="opening===r.rceptNo" :aria-label="r.companyName+' 기업 보기'"
            :title="r.companyName+' · '+r.corpCode+' 기업 보기'" @click="showCompany(r)">
            <span v-company-scroll class="company-clip"><span class="company-name">{{ r.companyName }}</span></span>
          </button>
          <a :href="r.sourceUrl" target="_blank" rel="noopener noreferrer" :aria-label="r.companyName+' '+r.title+' DART 원문 새 창으로 열기'">
            <span>{{r.title}}</span><ArrowUpRight :size="17"/>
          </a>
        </div>
        <div v-for="n in placeholders" :key="'loading-'+n" class="market-row market-skeleton" aria-hidden="true">
          <i></i><i></i>
        </div>
        <p v-if="!count">이날 표시할 공시가 없습니다. <a v-if="recovered[selected]" :href="sourceLink" target="_blank" rel="noopener noreferrer">DART 공개 목록 확인</a></p>
        <p v-else-if="(listError && !pageRows.length) || preview" class="partial">
          <a :href="sourceLink" target="_blank" rel="noopener noreferrer">DART에서 이 날짜의 전체 목록 보기 ↗</a>
        </p>
      </div>
    </template>
  </section>
  <footer>출처 · 금융감독원 OpenDART{{restored.length || portal?' 및 DART 최근공시':''}}</footer>
</template>

<style scoped>
.market{padding:24px 28px 9px}
.market-head,.legend-line,.legend-line div,.summary{display:flex;align-items:center;gap:12px}
.market-head strong{font-size:14px;color:var(--accent)}
.checked,.summary span,.legend-line,p{font-size:14px;color:var(--muted)}
.sources{display:flex;gap:3px 18px;flex-wrap:wrap}
.range{margin-top:6px;color:var(--muted);font-size:13px;font-variant-numeric:tabular-nums}
.scope{display:grid;grid-template-columns:1fr 1fr;background:var(--page);border:1px solid var(--line);border-radius:10px;position:relative;padding:3px;margin-left:auto;isolation:isolate}
.scope:before{content:'';position:absolute;left:3px;top:3px;bottom:3px;width:calc(50% - 3px);background:var(--panel);border-radius:7px;box-shadow:0 1px 4px #24384b25;z-index:-1;transition:transform var(--enter) var(--ease-out)}
.scope.star:before{transform:translateX(100%)}
.scope button{font-weight:650;color:var(--muted);font-size:14px;padding:5px 12px}
.scope button[aria-pressed=true]{color:var(--ink)}

.reload,.pagination button{display:grid;place-items:center;width:30px;height:30px;border-radius:8px;color:var(--muted)}
.pagination{display:flex;align-items:center;min-height:30px;margin-left:auto;gap:6px;font-variant-numeric:tabular-nums}
.pagination button{font-size:22px;line-height:1}
.pagination span{white-space:nowrap}
@media(max-width:520px){.pagination{flex:1 0 100%;justify-content:flex-end;gap:3px}}
.pagination button:disabled{opacity:.45}
.reload:hover,.pagination button:not(:disabled):hover{background:var(--page);color:var(--accent)}
.summary{position:relative;border-top:1px solid var(--line);margin:18px -28px 0;padding:17px 28px;gap:9px}
.summary h3{font-size:17px;line-height:30px}
.summary[aria-busy=true]::after{content:'';position:absolute;inset:auto 0 0;height:2px;background:var(--accent);animation:page-wait 1.2s ease-in-out .16s infinite backwards}
@keyframes page-wait{0%,100%{opacity:0}50%{opacity:.85}}
@media(prefers-reduced-motion:reduce){.summary[aria-busy=true]::after{animation:none}}
.market-list{--row-height:51px;display:flow-root;min-height:calc(10 * var(--row-height))}
.market-row{display:grid;min-height:var(--row-height);grid-template-columns:minmax(140px,22%) minmax(0,1fr);gap:18px;border-top:1px solid var(--line);overflow-wrap:anywhere}
.market-skeleton{align-items:center}
.market-skeleton i{display:block;width:48%;height:12px;border-radius:5px;background:var(--line);opacity:.55}
.market-skeleton i+i{width:62%}
.market-row button,.market-row a{display:flex;gap:9px;align-items:center;min-height:50px;padding:11px 0;text-align:left;text-decoration:none;color:inherit}
.market-row button{font-weight:650;width:fit-content;max-width:100%;min-width:0}
.company-clip{min-width:0;overflow:hidden;white-space:nowrap}
.company-name{display:block;overflow:hidden;text-overflow:ellipsis}
@media(prefers-reduced-motion:no-preference){
  .company-name{width:max-content;animation:company-pan var(--name-duration) linear infinite alternate}
  .market-row button:is(:hover,:focus-visible) .company-name{animation-play-state:paused}
  @keyframes company-pan{
    0%,15%{transform:translateX(0)}
    85%,100%{transform:translateX(var(--name-shift))}
  }
}
.market-row button[aria-busy=true]{cursor:progress;opacity:.65}
.partial a{color:inherit;text-underline-offset:3px}
.market-row svg{color:var(--muted);margin-left:auto;flex:none}
.market-row :is(button,a):is(:hover,:focus-visible),.market-row a:is(:hover,:focus-visible) svg,p button{color:var(--accent)}
.market-row :is(button,a):is(:hover,:focus-visible){text-decoration:underline;text-underline-offset:4px}
.market-row a:hover svg{transform:translate(2px,-2px)}
p{margin:18px 0 23px;line-height:1.7}
p button{font-weight:650}
.partial{margin:9px 0 12px;font-size:13px}
.partial button{margin-left:6px}
@media(max-width:940px){.timeline{grid-template-columns:repeat(14,minmax(0,1fr));row-gap:12px}.timeline i{height:28px}}
@media(max-width:640px){
  .market{padding:16px 16px 4px}.summary{padding:15px 16px;margin:14px -16px 0}.summary span{font-size:12px}
  .market-head{gap:3px 8px;flex-wrap:wrap}.market-head h2{font-size:17px}.market-head strong{font-size:12px}
  .scope{order:4;flex-basis:100%;margin-top:7px}.scope button{min-height:33px;font-size:13px}
  .reload{margin-left:auto}.range{font-size:12px}.summary{flex-wrap:wrap}.summary h3{font-size:15px}
  .market-row{grid-template-columns:1fr;gap:0;font-size:14px;padding:4px 0}
  .market-list{--row-height:81px}
  .market-row button,.market-row a{padding:6px 0;min-height:36px}.market-row button{color:var(--accent)}
}
</style>
