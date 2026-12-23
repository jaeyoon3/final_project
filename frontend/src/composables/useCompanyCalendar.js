import { computed, ref, onScopeDispose } from 'vue'
import { checkCalendar, getCalendar } from '../api/api.js'
import { addedFilings } from '../domain/company/updates.js'
import { calendarMessage, hasDartCode } from '../domain/company/filings.js'

// A single company owns at most one in-flight year request.
export function useCompanyCalendar(company, year, detail) {
  const hasCode = computed(() => hasDartCode(company.value))
  const calendar=ref(null),calendarError=ref(''),calendarBusy=ref(false)
  const recent=ref(null), checked=ref(false)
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
    if(!hasCode.value || !id || !detail.value)return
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
  onScopeDispose(() => calendarRequest?.abort())
  const message = count => calendarMessage({
    company: company.value, year: year.value, busy: calendarBusy.value,
    error: calendarError.value, calendar: calendar.value, count,
  })
  return { calendar, calendarError, calendarBusy, recent, checked, hasCode, chooseYear, loadYear, clearCalendar, message }
}
