import { computed, ref, watch } from 'vue'
import { compatiblePeriod } from '../domain/company/calendar.js'

export function useFilingFilters(rows, year) {
  const kind = ref(''), period = ref(''), asc = ref(false), page = ref(1)
  const query = ref(''), searching = ref(false)
  const subset=computed(()=>rows.value.filter(row=>!kind.value||row.type===kind.value))
  const dated=computed(()=>rows.value.filter(r=>r.date.startsWith(period.value)))
  const selected=computed(()=>{
    const arr=dated.value.filter(r=>(!kind.value||r.type===kind.value)&&r.title.toLowerCase().includes(query.value.trim().toLowerCase()))
    return asc.value?arr.reverse():arr
  })
  const pageSize=7
  const maxPage=computed(()=>Math.max(1,Math.ceil(selected.value.length/pageSize)))
  const shown=computed(()=>selected.value.slice((page.value-1)*pageSize,page.value*pageSize))
  function reset(){
    kind.value=''; period.value=''; query.value=''; searching.value=false; asc.value=false; page.value=1
  }
  watch([query,kind,period,asc,year],()=>page.value=1)
  watch(year,()=>{period.value='';query.value=''})
  function filter(v){
    const next=kind.value===v?'':v
    period.value=compatiblePeriod(rows.value,period.value,next)
    kind.value=next
    query.value=''
  }
  return {
    kind, period, query, asc, page, searching, subset, dated, selected, maxPage, shown, reset, filter,
  }
}
