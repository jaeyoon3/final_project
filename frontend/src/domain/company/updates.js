import { fromApi } from './filings.js'
import { originalLink } from '../../api/api.js'

export function addedFilings(before, after) {
  if (!before || before.year !== after.year) return null
  const receipts = new Set(before.disclosures.map(r => r.rceptNo))
  const added = after.disclosures.filter(r => {
    if (!r.rceptNo || receipts.has(r.rceptNo)) return false
    receipts.add(r.rceptNo)
    return true
  })
  return fromApi({ disclosures:added })
}

export function formatChecked(iso) {
  if (!Number.isFinite(Date.parse(iso))) return ''
  return new Intl.DateTimeFormat('ko-KR',{timeZone:'Asia/Seoul',month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit',hour12:false}).format(new Date(iso))
}

const seoulTime = new Intl.DateTimeFormat('sv-SE', {
  timeZone:'Asia/Seoul',year:'numeric',month:'2-digit',day:'2-digit',
  hour:'2-digit',minute:'2-digit',hourCycle:'h23',
})

// MySQL session and LocalDateTime values are UTC. Keep explicit offsets from guide responses.
export function applicationTime(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(value)) return ''
  const date = new Date(/(?:Z|[+-]\d\d:\d\d)$/i.test(value) ? value : value + 'Z')
  return Number.isFinite(date.getTime()) ? seoulTime.format(date).replaceAll('-', '.') : ''
}

function verifiedPair(response, reports) {
  const [a,b] = [response.current,response.previous]
  if (!a || !b || a.rceptNo===b.rceptNo || !reports.length ||
      a.rceptNo!==reports[0].id ||
      (reports[1] ? b.rceptNo!==reports[1].id :
        !b.publishedOn || Number(b.publishedOn.slice(0,4))!==Number(a.publishedOn?.slice(0,4))-1) ||
      ![a,b].every(d => /^\d{14}$/.test(d.rceptNo) && originalLink({sourceUrl:d.sourceUrl})?.endsWith('='+d.rceptNo))) return false
  return true
}

export function earlierHighlights(response, reports) {
  const pair=response?.earlier
  if (!pair || !verifiedPair(response,reports) || pair.current?.rceptNo!==response.previous.rceptNo ||
      !pair.previous?.publishedOn || pair.previous.publishedOn>pair.current.publishedOn) return []
  const earlier=reports.slice(1,3)
  if (!earlier.length) earlier.push({id:response.previous.rceptNo})
  if (earlier.length===1 && pair.previous.publishedOn.slice(0,4)===pair.current.publishedOn.slice(0,4)
      && reports.length===1) earlier.push({id:pair.previous.rceptNo})
  return verifiedHighlights(pair,earlier)
}

function hasEvidence(v){
  return [v?.topic,v?.description,v?.previousQuote,v?.currentQuote].every(t=>typeof t==='string' && t.trim())
    && v.previousQuote.trim()!==v.currentQuote.trim()
}
export function verifiedChanges(response, reports) {
  if (response?.status !== 'CHANGED' || !verifiedPair(response,reports) || !Array.isArray(response.issues)) return []
  return response.issues.filter(hasEvidence)
}

export function verifiedHighlights(response, reports) {
  if (!Array.isArray(response?.highlights) || !verifiedPair(response,reports)) return []
  return response.highlights.filter(v=>hasEvidence(v) && typeof v.section==='string' && v.section.trim()
    && Array.isArray(v.tags) && v.tags.length && v.tags.every(t=>typeof t==='string' && t.trim()))
}

// Keep the previous pair separate. It must never look like a new change in this period.
export function reportGroups(latest,metrics,prior) {
  const groups={ADDED:[],REMOVED:[],CHANGED:[],NUMBER:metrics,EARLIER:prior}
  for(const item of latest){
    const key=['ADDED','REMOVED'].includes(item.kind)?item.kind:'CHANGED'
    groups[key].push(item)
  }
  return {...groups,ALL:[...latest,...metrics]}
}

export function verifiedWider(response,reports) {
  const w=response?.wider
  if (!w || !verifiedPair(response,reports) || w.current?.rceptNo!==response.current.rceptNo ||
      !w.previous?.publishedOn || w.previous.publishedOn>response.previous.publishedOn ||
      w.previous.rceptNo===response.previous.rceptNo || !/^\d{14}$/.test(w.previous.rceptNo)) return null
  if (reports[2] ? reports[2].id!==w.previous.rceptNo :
      Number(w.previous.publishedOn.slice(0,4))!==Number(w.current.publishedOn?.slice(0,4))-1) return null
  const pair={...w,status:'CHANGED'}
  const slice=[reports[0],{id:w.previous.rceptNo}]
  const highlights=verifiedHighlights(pair,slice)
  const issues=verifiedChanges(pair,slice)
  return highlights.length || issues.length ? {...w,highlights,issues} : null
}

// Each row toggles independently. The parent resets the set for a new report.
export function toggleTopic(expanded,index) {
  if(expanded.has(index)) expanded.delete(index)
  else expanded.add(index)
}

export function recentInterests(response,reports) {
  const current=response?.current
  if(!Array.isArray(response?.interests) || !current || reports[0]?.id!==current.rceptNo ||
     !/^\d{14}$/.test(current.rceptNo) || !originalLink(current)?.endsWith('='+current.rceptNo))return []
  return response.interests.filter(row=>[row?.topic,row?.section,row?.quote]
    .every(t=>typeof t==='string' && t.trim())).slice(0,3)
}
