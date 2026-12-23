import { ref, shallowRef, computed, onScopeDispose, watch } from 'vue'
import { applicationState, filterApplications, loadApplications } from '../domain/application/applicationSearch.js'

export function useApplicationList(props, onState) {
  const records=shallowRef([]),busy=ref(true),error=ref(''),notice=ref(props.message||'')
  const query=ref(props.state.query||''),status=ref(props.state.status||'all'),sort=ref(props.state.sort||'recent')
  const page=ref(props.state.page||1),expanded=ref(props.state.expanded||null)
  const filters={all:'전체',ready:'분석 완료',changed:'분석 후 변경',draft:'미분석'}
  const counts=computed(()=>{
    const result={all:0,ready:0,changed:0,draft:0}
    for (const row of matching.value) { result.all++; result[applicationState(row)]++ }
    return result
  })
  const matching=computed(()=>filterApplications(records.value,{query:query.value,sort:sort.value}))
  const filtered=computed(()=>status.value==='all'?matching.value:matching.value.filter(row=>applicationState(row)===status.value))
  const pageSize=10
  const pages=computed(()=>Math.max(1,Math.ceil(filtered.value.length/pageSize)))
  const visible=computed(()=>filtered.value.slice((page.value-1)*pageSize,page.value*pageSize))
  let request
  async function load() {
    request?.abort()
    const controller=request=new AbortController()
    busy.value=true
    error.value=''
    try {
      const rows=await loadApplications(props.library,controller.signal)
      if (controller.signal.aborted) return
      records.value=rows
      page.value=Math.min(page.value,pages.value)
      if (!visible.value.some(row=>row.applicationId===expanded.value)) expanded.value=null
    } catch (err) {
      if (!controller.signal.aborted) {
        records.value=[]
        error.value=err.status===401?'로그인 시간이 지났어요. 다시 로그인해 주세요.':'지원 기록을 불러오지 못했어요.'
      }
    } finally {
      if (!controller.signal.aborted) busy.value=false
    }
  }

  watch([query, status, sort], () => {
    page.value = 1
    expanded.value = null
    notice.value = ''
  }, { flush: 'sync' })
  watch([query, status, sort, page, expanded], ([query, status, sort, page, expanded]) => {
    onState({ query, status, sort, page, expanded })
  }, { flush: 'sync' })
  onScopeDispose(() => request?.abort())
  return { records, busy, error, notice, query, status, sort, page, expanded, filters, counts,
    filtered, pages, visible, load }
}
