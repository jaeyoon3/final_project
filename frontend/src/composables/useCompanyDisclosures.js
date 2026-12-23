import { computed, onScopeDispose, ref } from 'vue'
import { demo } from '../config/deployment.js'
import { getCompany, refreshCompany } from '../api/api.js'
import { fromApi, withExcerpts } from '../domain/company/filings.js'
import { useCompanyCalendar } from './useCompanyCalendar.js'

// CompanyPage is keyed by company ID, so switching companies disposes both requests.
export function useCompanyDisclosures(initial, sampleFilings = null) {
  const sample = typeof sampleFilings === 'function'
  const company = ref(initial)
  const detail = ref(null)
  const busy = ref(false)
  const notice = ref('')
  const noticeError = ref(false)
  const currentYear=sample?2026:Number(new Intl.DateTimeFormat('en-US',{timeZone:'Asia/Seoul',year:'numeric'}).format(new Date()))
  const year = ref(currentYear)
  const dates = useCompanyCalendar(company, year, detail)
  const { hasCode, calendar, loadYear, clearCalendar } = dates
  const savedRows=computed(()=>fromApi(detail.value))
  const years=computed(()=>{
    if(sample || hasCode.value) return [currentYear,currentYear-1,currentYear-2]
    const values=[...new Set(savedRows.value.map(r=>Number(r.date.slice(0,4))).filter(Boolean))]
    return values.length?values:[new Date().getFullYear()]
  })
  const rows=computed(()=>sample ? sampleFilings(company.value,year.value) :
   calendar.value?.year===year.value ? withExcerpts(calendar.value,detail.value) :
   savedRows.value.filter(r=>r.date.startsWith(String(year.value))||(!r.date&&year.value===years.value[0])))
  const unverified=computed(()=>!sample && !calendar.value && !rows.value.length)
  // Retain the current calendar during a manual refresh, but never present
  // partial saved rows or zeroes as the totals for a newly selected year.
  const loadingYear=computed(()=>!calendar.value && (dates.calendarBusy.value || (busy.value && !detail.value)))
  const calendarNotice = computed(() => dates.message(rows.value.length))
  let controller
  async function load(refresh = false) {
    if (demo || sample) return
    controller?.abort()
    const req = controller = new AbortController()
    notice.value = ''
    noticeError.value = false
    if (!refresh) clearCalendar()
    busy.value = true
    try {
      const read = refresh ? refreshCompany : getCompany
      const data = await read(initial.companyId, req.signal)

      if(req.signal.aborted)return
      detail.value=data
      company.value=data.company
      if(!refresh||!years.value.includes(year.value))year.value=years.value[0]
      loadYear()
      if (data.refreshStatus === 'FAILED') {
        noticeError.value = true
        notice.value = '정기보고서 갱신에 실패했습니다. 연간 공시 조회는 별도로 진행됩니다.'
      } else if (refresh) {
        notice.value = data.refreshStatus === 'CACHED' ? '최근 24시간 안에 확인한 정기보고서입니다.' : '최신 정기보고서 원문을 확인했습니다.'
      }
    } catch {
      if (req.signal.aborted) return
      noticeError.value = true
      notice.value = refresh ? '갱신하지 못했습니다. 기존 자료를 유지합니다.' : '서버에서 기업을 불러오지 못했습니다. 연결 상태를 확인해 주세요.'
    }
    finally{ if(!req.signal.aborted)busy.value=false }
  }
  onScopeDispose(() => controller?.abort())
  load()
  return { ...dates, company, detail, busy, notice, noticeError, year, years, rows, unverified, loadingYear, calendarNotice, load }
}
