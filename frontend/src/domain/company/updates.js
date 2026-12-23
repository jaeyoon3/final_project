import { fromApi } from './filings.js'
import { verifiedCurrent, verifiedPair, verifiedSupplement } from './reportPeriods.js'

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

export function earlierHighlights(response, reports) {
  const pair=response?.earlier
  return verifiedSupplement(pair,response,reports,response?.previous) ? validHighlights(pair.highlights) : []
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
  return verifiedPair(response,reports) ? validHighlights(response.highlights) : []
}

function validHighlights(rows) {
  if (!Array.isArray(rows)) return []
  return rows.filter(v=>hasEvidence(v) && typeof v.section==='string' && v.section.trim()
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
  if (!verifiedSupplement(w,response,reports,response?.current)) return null
  const highlights=validHighlights(w.highlights)
  const issues=Array.isArray(w.issues)?w.issues.filter(hasEvidence):[]
  return highlights.length || issues.length ? {...w,highlights,issues} : null
}

// Each row toggles independently. The parent resets the set for a new report.
export function toggleTopic(expanded,index) {
  if(expanded.has(index)) expanded.delete(index)
  else expanded.add(index)
}

export function recentInterests(response,reports) {
  if(!Array.isArray(response?.interests) || !verifiedCurrent(response,reports))return []
  return response.interests.filter(row=>[row?.topic,row?.section,row?.quote]
    .every(t=>typeof t==='string' && t.trim())).slice(0,3)
}
