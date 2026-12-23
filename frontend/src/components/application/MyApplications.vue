<script setup>
import PageHeader from '../common/PageHeader.vue'
import SearchField from '../common/SearchField.vue'
import BaseButton from '../common/BaseButton.vue'
import BaseCard from '../common/BaseCard.vue'
import LoadingSkeleton from '../common/LoadingSkeleton.vue'
import { computed, nextTick, onMounted, ref, useId, watch } from 'vue'
import { ArrowRight, ArrowDownWideNarrow, ChevronDown, ChevronLeft, ChevronRight, FileText,
  FolderOpen, ListFilter, PencilLine, Plus, RefreshCw, Trash2, X } from 'lucide-vue-next'
import { applicationTime } from '../../domain/company/updates.js'
import { useApplicationList } from '../../composables/useApplicationList.js'
import { applicationState } from '../../domain/application/applicationSearch.js'
import GuideDelete from './GuideDelete.vue'

const props=defineProps({
  library:{type:Object,required:true},embedded:Boolean,disabled:Boolean,
  state:{type:Object,default:()=>({})},message:String,
})
const emit=defineEmits(['open','state','new'])
const titleId=useId()
const root=ref(null),heading=ref(null),search=ref(null),removal=ref(null)
const { records, busy, error, notice, query, status, sort, page, expanded, filters, counts, filtered,
  pages, visible, load } = useApplicationList(props, state => emit('state', state))
const locked=computed(()=>props.disabled||busy.value)
const label=row=>row.companyName+' '+row.roleName
const latest=row=>row.latestGuideId??row.guides?.[0]?.guideId
const pdfName=(row,guide)=>row.documents?.find(doc=>doc.documentId===guide.selectedDocumentId)?.fileName
defineExpose({reload:load})
function showPage(index) {
  expanded.value=null
  page.value=index
  nextTick(()=>{root.value?.scrollIntoView({block:'start'});heading.value?.focus({preventScroll:true})})
}
function resetSearch() {
  query.value=''
  status.value='all'
  search.value?.focus()
}
async function removed(item,missing=false) {
  notice.value=missing?'이미 삭제됐거나 찾을 수 없는 기록이에요.'
    : item.single?'선택한 분석을 삭제했어요. 지원 정보는 그대로 남아 있어요.':'지원 기록을 삭제했어요. 보관함의 PDF는 그대로 남아 있어요.'
  records.value=records.value.filter(row=>row.applicationId!==item.applicationId)
  await load()
  heading.value?.focus({preventScroll:true})
}
watch(()=>props.library,()=>{records.value=[];resetSearch();sort.value='recent';load()})
onMounted(()=>{
  if(!props.embedded)heading.value.focus({preventScroll:true})
  load()
})
</script>

<template>
  <component ref="root" :is="embedded?'section':'main'" class="applications" :class="embedded?'embedded':'shell'"
    :aria-label="embedded?'지원 이력':undefined">
    <PageHeader v-if="!embedded" ref="heading" title="내 지원 가이드">
      <template #actions>
        <BaseButton primary @click="emit('new')"><Plus :size="17" aria-hidden="true"/>새 지원 준비</BaseButton>
      </template>
    </PageHeader>
    <BaseCard as="div" class="workspace-list" :embedded="embedded">
      <div class="search-tools">
        <SearchField ref="search" v-model="query" label="내 지원 검색" placeholder="기업명, 직무, 공고, PDF, 키워드로 검색" autocomplete="off"/>
        <label class="order">
          <ArrowDownWideNarrow :size="16" aria-hidden="true"/>
          <select v-model="sort" aria-label="지원 기록 정렬">
            <option value="recent">최근 수정순</option><option value="oldest">오래된 순</option>
            <option value="company">기업명순</option><option value="guides">분석 많은 순</option>
          </select>
          <ChevronDown :size="15" aria-hidden="true"/>
        </label>
        <button class="reload-list" :disabled="locked" title="목록 새로고침" aria-label="목록 새로고침" @click="notice='';load()">
          <RefreshCw :size="16" :class="{spinning:busy}" aria-hidden="true"/>
        </button>
      </div>
      <div class="filters" role="group" aria-label="분석 상태">
        <button v-for="(text,key) in filters" :key="key" :aria-pressed="status===key" @click="status=key">
          {{text}} <span>{{busy&&!records.length?'–':counts[key]}}</span>
        </button>
      </div>
      <div v-if="notice" class="notice" role="status">
        {{notice}}<button type="button" class="icon" aria-label="알림 닫기" @click="notice=''"><X :size="15"/></button>
      </div>
      <div v-if="error" class="empty" role="alert">
        <p>{{error}}</p><button class="btn" @click="load">다시 시도</button>
      </div>
      <div v-else :aria-busy="busy">
        <div v-if="busy&&!records.length" class="list-loading" role="status" aria-label="저장한 지원을 불러오고 있어요.">
          <LoadingSkeleton kind="rows" :rows="embedded ? 3 : 5"/>
        </div>
        <div v-else-if="!records.length" class="empty">
          <FolderOpen :size="32" aria-hidden="true"/>
          <strong>아직 저장한 지원이 없어요.</strong>
          <p>기업 화면에서 지원 준비를 시작하고 직무와 PDF를 저장해 보세요.</p>
        </div>
        <div v-else-if="!visible.length" class="empty" role="status">
          <ListFilter :size="26" aria-hidden="true"/><strong>조건에 맞는 지원 기록이 없어요.</strong>
          <button class="btn" @click="resetSearch">검색 조건 초기화</button>
        </div>
        <div v-else class="results">
          <div class="grid-row captions" aria-hidden="true">
            <span>기업 · 지원 직무</span><span>분석 상태</span><span>최근 수정</span><span>관리</span>
          </div>
          <article v-for="row in visible" :key="row.applicationId" :aria-labelledby="titleId+'-role-'+row.applicationId">
            <div class="grid-row entry">
              <div class="identity">
                <component :is="embedded?'h3':'h2'" :id="titleId+'-role-'+row.applicationId">{{row.companyName}}</component>
                <p>{{row.roleName}}</p>
              </div>
              <div class="state">
                <span :class="applicationState(row)">{{filters[applicationState(row)]}}</span>
              </div>
              <time :datetime="row.updatedAt">{{applicationTime(row.updatedAt).slice(0,10)}}</time>
              <div class="actions">
                <button v-if="latest(row)" :disabled="locked" class="btn view" :aria-label="label(row)+' 가이드 보기'"
                  @click="emit('open',row,latest(row))">가이드 보기<ArrowRight :size="15" aria-hidden="true"/></button>
                <button v-else :disabled="locked" class="btn view" :aria-label="label(row)+' 지원 준비'"
                  @click="emit('open',row,null)"><PencilLine :size="15" aria-hidden="true"/>지원 준비</button>
                <div class="manage">
                  <button v-if="latest(row)" :disabled="locked" class="edit" :aria-label="label(row)+' 지원 수정'"
                    @click="emit('open',row,null)"><PencilLine :size="15" aria-hidden="true"/>수정</button>
                  <button class="remove" :disabled="locked" :aria-label="label(row)+' 지원 기록 삭제'"
                    @click="removal.askApplication(row)"><Trash2 :size="15" aria-hidden="true"/>삭제</button>
                </div>
              </div>
              <button class="unfold" :aria-expanded="expanded===row.applicationId" :aria-controls="expanded===row.applicationId?titleId+'-extra-'+row.applicationId:undefined"
                @click="expanded=expanded===row.applicationId?null:row.applicationId">
                <span>지원 정보 · 분석 {{row.guides?.length||0}}건</span><ChevronDown :size="15" aria-hidden="true"/>
              </button>
            </div>
            <div v-if="expanded===row.applicationId" class="drawer" :id="titleId+'-extra-'+row.applicationId">
              <section v-if="row.guides?.length">
                <h3>분석 이력</h3>
                <div v-for="(guide,i) in row.guides" :key="guide.guideId" class="history-line">
                  <div class="version">
                    <strong>{{row.guides.length-i}}차 분석</strong>
                    <time :datetime="guide.createdAt">{{applicationTime(guide.createdAt)}}</time>
                    <span v-if="pdfName(row,guide)">{{pdfName(row,guide)}}</span>
                  </div>
                  <button :disabled="locked" class="read" :aria-label="(row.guides.length-i)+'차 분석 보기'" @click="emit('open',row,guide.guideId)">보기</button>
                  <button :disabled="locked" class="remove" :aria-label="(row.guides.length-i)+'차 분석 삭제'"
                    @click="removal.askGuide(row,guide)"><Trash2 :size="14" aria-hidden="true"/>삭제</button>
                </div>
              </section>
              <div class="material"><FileText :size="15" aria-hidden="true"/>
                <span>{{row.documents?.map(d=>d.fileName).join(' · ')||'연결된 PDF 없음'}} · 참고 공시 {{row.disclosures?.length||0}}건</span>
              </div>
              <p v-if="row.keywords?.length" class="tags"><span v-for="k in row.keywords" :key="k">{{k}}</span></p>
              <p v-if="row.recentIssues?.length" class="issues">{{row.recentIssues.join(' · ')}}</p>
              <details v-if="row.postingText">
                <summary>채용 공고 전문</summary><p tabindex="0">{{row.postingText}}</p>
              </details>
              <p v-else class="issues">공고 없이 직무 기준으로 준비 중</p>
            </div>
          </article>
        </div>
      </div>
      <nav v-if="pages>1" aria-label="지원 목록 페이지">
        <button class="icon" aria-label="이전 페이지" :disabled="locked||page===1" @click="showPage(page-1)"><ChevronLeft :size="18"/></button>
        <span role="status">{{page}} / {{pages}}</span>
        <button class="icon" aria-label="다음 페이지" :disabled="locked||page>=pages" @click="showPage(page+1)"><ChevronRight :size="18"/></button>
      </nav>
    </BaseCard>
    <GuideDelete ref="removal" :library="library" @deleted="removed" @missing="removed($event,true)"/>
  </component>
</template>

<style scoped>
.applications{min-width:0;scroll-margin-top:16px;overflow-wrap:anywhere;--danger:light-dark(#ad303a,#ff98a0)}
.search-tools,.order,.filters,.filters button,.actions,.actions button,.unfold,.notice,
.history-line,.version,.material,.tags,.remove,nav{display:flex;align-items:center;gap:8px}
.notice{justify-content:space-between}
button:disabled{flex:none}
button:disabled{opacity:.55}
.workspace-list{container:catalog / inline-size;--pad:var(--card-pad)}
.list-loading{padding-inline:var(--pad);--row-height:84px}
.search-tools{padding:21px var(--pad) 0;gap:10px}
.order,.reload-list{border-radius:9px;border:1px solid var(--line);height:40px;color:var(--muted)}
.order:focus-within{border-color:var(--accent);box-shadow:0 0 0 3px var(--tint)}
select{min-width:0;outline:none;appearance:none;border:none;background:none;color:var(--ink);font:inherit;font-size:14px}
.order{position:relative}
.order select{cursor:pointer;height:100%;padding:0 30px 0 36px}
option{background:var(--panel);color:var(--ink)}
.order svg{position:absolute;left:12px;pointer-events:none}
.order svg:last-child{right:10px;left:auto}
.reload-list{display:grid;place-items:center;width:40px}
.filters{margin-top:12px;padding-inline:var(--pad);gap:26px;border-bottom:1px solid var(--line)}
.filters button{gap:6px;font-size:14px;font-weight:620;color:var(--muted);border-bottom:2px solid transparent;min-height:48px}
.filters span{padding:1px 7px;border-radius:9px;background:var(--page);font-size:12px;font-variant-numeric:tabular-nums}
.filters [aria-pressed=true]{color:var(--accent);border-color:currentColor}
.filters [aria-pressed=true] span,.state .ready,.tags span,.notice{color:var(--accent);background:var(--tint)}
.notice{margin:14px var(--pad);padding:6px 12px;font-size:14px;border-radius:9px}
.grid-row{display:grid;grid-template-columns:minmax(0,1fr) 145px 150px 218px;align-items:center;gap:4px 16px;padding-inline:var(--pad)}
.captions{font-size:13px;font-weight:600;color:var(--muted);background:var(--page);padding-block:10px}
.captions span:not(:first-child){text-align:center}
article+article,nav{border-top:1px solid var(--line)}
.entry{padding-block:16px;grid-template-areas:"identity state date actions" "more state date actions"}
.identity{grid-area:identity}
.state{grid-area:state;justify-self:center}
.entry time{grid-area:date;justify-self:center}
.identity :is(h2,h3){font-size:17px;letter-spacing:-.025em}
.identity p{font-size:14px;margin-top:2px}
.state span{display:inline-flex;padding:4px 9px;border-radius:6px;font-size:12px;font-weight:650;white-space:nowrap}
.state .changed{background:light-dark(#fff3dc,#49331c);color:light-dark(#925307,#ffbf7a)}
.state .draft{background:var(--page);color:var(--muted);border:1px solid var(--line)}
time,.version span,.unfold,.actions .edit,.remove{font-size:13px;color:var(--muted)}
time{font-variant-numeric:tabular-nums}
.actions{grid-area:actions;justify-content:center;gap:20px}
.manage{display:flex;flex-direction:column;align-items:center}
.actions button,.remove{gap:5px;white-space:nowrap;min-height:35px;padding-inline:4px;font-weight:600}
.actions .view{min-width:112px;padding:0 12px;height:36px;color:var(--accent);border-color:color-mix(in srgb,var(--accent) 30%,var(--line))}
.actions .view:hover:not(:disabled),.reload-list:hover:not(:disabled){background:var(--tint);border-color:var(--accent)}
.remove:hover,.remove:focus-visible{color:var(--danger)}
.unfold{grid-area:more;width:fit-content;text-align:left;gap:4px;min-height:26px;font-weight:550}
.unfold[aria-expanded=true] svg{transform:rotate(180deg)}
.unfold[aria-expanded=true],.unfold:hover,.actions .edit:hover,.read,summary,.filters button:hover,.reload-list:hover{color:var(--accent)}
.drawer{margin:0 var(--pad) 20px;padding:16px 20px;border-radius:12px;background:var(--page);font-size:14px;line-height:1.6}
.drawer h3{font-size:15px;margin-bottom:6px}
.history-line{border-bottom:1px solid var(--line);padding-block:5px;gap:18px}
.version{min-width:0;flex:1;flex-wrap:wrap;gap:3px 14px}
.version span{overflow:hidden;white-space:nowrap;text-overflow:ellipsis}
.read{font-weight:630;min-height:36px}
.material{align-items:baseline}
.material svg{align-self:flex-start;margin-top:3px}
section+.material{margin-top:14px}
.issues,.tags,details{margin-top:9px}
.issues{color:var(--muted)}
.tags{flex-wrap:wrap;gap:6px}
.tags span{padding:2px 7px;font-size:12px;border-radius:6px}
summary{font-weight:630;cursor:pointer;width:fit-content}
details p{white-space:pre-wrap;margin-top:10px;padding:13px;background:var(--panel);max-height:300px;overflow:auto;border-radius:8px}
.empty{display:grid;justify-items:center;gap:9px;text-align:center;color:var(--muted);padding:68px 20px;font-size:14px;text-wrap:balance}
.empty strong{color:var(--ink);font-size:17px}
.empty svg{color:var(--accent)}
nav{justify-content:center;gap:14px;font-variant-numeric:tabular-nums;font-size:14px;padding:12px}
svg{flex:none}
@media(prefers-reduced-motion:no-preference){.spinning{animation:rotate 1s linear infinite}@keyframes rotate{to{transform:rotate(360deg)}}}
@container catalog (max-width:870px){
  .grid-row{grid-template-columns:minmax(0,1fr) 100px 112px 192px;gap:4px 10px}
  .actions{gap:8px}
}
@container catalog (max-width:735px){
  .search-tools,.entry,.filters{--pad:16px}
  .captions{display:none}
  .entry{grid-template-columns:minmax(0,1fr) max-content;grid-template-areas:"identity state" "more date" "actions actions";gap:6px}
  .state,.entry time{justify-self:end}
  .actions{justify-content:space-between;gap:18px}
  .manage{min-height:70px;justify-content:center}
  .drawer{margin:0 12px 16px;padding:14px}
  .filters{gap:16px}
}
@container catalog (max-width:560px){
  .search-tools{display:grid;grid-template-columns:1fr 40px;padding-top:15px;gap:9px}
  .search-field{grid-column:1/-1}
  .order select{width:100%}
  .filters{display:grid;grid-template-columns:1fr 1fr;gap:0 14px;margin-top:9px}
  .filters button{font-size:13px;min-height:39px;justify-content:space-between}
  .history-line{gap:10px}
  .version{display:grid}
}
@container catalog (max-width:365px){
  .actions{gap:8px}
  .actions .view{padding:0 8px;font-size:13px}
  .entry time,.unfold{font-size:12px}
  .search-tools,.entry,.filters{--pad:12px}
  .version time{font-size:12px}
}
@media(max-width:540px){
}
</style>
