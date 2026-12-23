import { periodicReports } from '../company/reportPeriods.js'

export const maxFilings = 20
export const limits = {
  keywords: {label:'키워드', length:50, count:12},
  recentIssues: {label:'최근 이슈', length:450, count:6},
}

const clean = value => String(value ?? '').trim().replace(/\s+/g,' ')
const key = value => clean(value).normalize('NFKC').toLowerCase()
function unique(values) {
  const byKey=new Map()
  for(const v of values) if(v && !byKey.has(key(v))) byKey.set(key(v),v)
  return [...byKey.values()]
}

// Corrections may have identical titles. Only the receipt identifies a filing.
export function filingOptions(rows) {
  const byId = new Map()
  for(const row of rows) if(row?.id && !byId.has(row.id)) byId.set(row.id,row)
  return [...byId.values()].sort((a,b)=>b.date.localeCompare(a.date)||b.id.localeCompare(a.id))
}

export const filingPresets = [3, 5, 10]

export function suggestedIds(rows, initial, comparison, count = filingPresets[0]) {
  const available = new Set(rows.map(r=>r.id))
  const pair = [comparison?.current?.rceptNo,comparison?.previous?.rceptNo]
  const periodic = rows.some(row=>/^\d{14}$/.test(row.id))
    ? periodicReports(rows) : rows.filter(row=>row.type==='정기보고서')
  const ranked = [initial?.id,...pair,...periodic.slice(0,2).map(r=>r.id),...rows.map(r=>r.id)]
  return [...new Set(ranked.filter(id=>available.has(id)))].slice(0,count)
}

export function matchingFilings(rows, query) {
  const compact = value => key(value).replace(/\s/g,'')
  const term = compact(query)
  return term ? rows.filter(r=>compact([r.title,r.type,r.date,r.id].join(' ')).includes(term)) : rows
}

export function addFilings(ids, rows) {
  return [...new Set([...ids,...rows.map(row=>row.id)])].slice(0,maxFilings)
}

// Prefer the reported subject. Preserve named phrases without a list of industries or occupations.
function subjectKeywords(topic, excerpt) {
  const labels = clean(topic).split(/\s+·\s+/).map(label => label.replace(/\s+체결$/, ''))
  const text = clean(excerpt)
  const names = text.match(/(?<![a-zA-Z0-9])[A-Z][A-Za-z0-9+#-]+(?: [A-Z][A-Za-z0-9+#-]+){0,3}/g) ?? []
  const opening = text.match(/^([가-힣]{2,10} [가-힣]{2,8})(?=\s|$)/)?.[1]
  const sentencePart = /(?:당사|회사|이번|당기|현재|관련|위한|통해|에서|으로|합니다|습니다|있는|하는|또한|특히|이에|따라|다양한|아울러|최근|그리고|해당|등의|대한|주요|기존)(?:\s|$)|[은는을를의과와에](?:\s|$)/
  if (opening && !sentencePart.test(opening) && !labels.some(label=>label.includes(opening))) names.push(opening)
  return unique([...labels, ...names])
    .filter(term => term.length >= 2 && term.length <= limits.keywords.length)
    .filter((term, i, all) => !all.some((other, j) => i !== j && other.startsWith(term+' ')))
    .slice(0, 2)
}

function reportTopic(row) {
  const title = clean(row.title)
  return title.replace(/^\[.*?\]\s*/,'').replace(/^주요사항보고서\s*\((.+)\)$/,'$1')
    .replace(/\s*\(\d{4}[.년].*?\)\s*$/,'').trim()
}

// A saved interpretation can prioritize verified passages, never provide company facts itself.
export function suggestText(selected, comparison, interpretations=[]) {
  const keywords = [], recentIssues = []
  function include(topic, issue, excerpt='') {
    if(!topic || !issue || recentIssues.length>=3 || recentIssues.includes(issue)) return
    const body = clean(issue)
    recentIssues.push(body.length<=450 ? body : body.slice(0,449).replace(/[\uD800-\uDBFF]$/,'')+'…')
    keywords.push(...subjectKeywords(topic, excerpt))
  }
  const ids = new Set(selected.map(row=>row.id))
  const current = comparison?.current?.rceptNo
  const previous = comparison?.previous?.rceptNo
  if(ids.has(current) && ids.has(previous) && current!==previous){
    const changes = [...(comparison.highlights || []), ...(comparison.issues || [])]
      .filter(h=>h.kind!=='REMOVED' && h.description)
    const ranked = (interpretations||[]).map(i=>changes.find(h=>h.topic===i.topic && h.kind===i.kind &&
      h.currentQuote===i.currentQuote && h.previousQuote===i.previousQuote)).filter(Boolean)
    for(const h of [...ranked,...changes]){
      const label = h.kind==='ADDED' ? ' 문구 추가' : ''
      include(h.topic,h.topic+label+' · '+h.description,h.currentQuote)
    }
  }
  if(ids.has(current)){
    for(const item of comparison.interests || []){
      if(!recentIssues.some(issue=>issue.startsWith(item.topic+' · ')))
        include(item.topic,item.topic+' · '+item.quote,item.quote)
    }
  }
  if(!recentIssues.length){
    for(const row of selected){
      const label = reportTopic(row)
      if(label) include(label,row.date+' · '+(clean(row.body) || '공시 제목 · '+row.title))
    }
  }
  return {keywords:unique(keywords),recentIssues}
}

// Keep custom entries and deliberate removals across subsequent calendar/comparison responses.
export function refreshText(value, previous, next, removed) {
  const result = {}
  for(const field of Object.keys(limits)){
    const previousKeys = new Set(previous[field].map(key))
    const manual = value[field].filter(t=>!previousKeys.has(key(t)))
    const auto = next[field].filter(t=>!removed[field].has(key(t)))
    result[field] = unique([...manual,...auto]).slice(0,limits[field].count)
  }
  return result
}

export function emptyRemovals(){
  return {keywords:new Set(),recentIssues:new Set()}
}

export function restoredRemovals(value,previous) {
  const removed=emptyRemovals()
  for(const name of Object.keys(limits)){
    const retained=new Set(value[name].map(key))
    for(const item of previous[name]) if(!retained.has(key(item))) removed[name].add(key(item))
  }
  return removed
}

export function markRemoved(removed,field,text){
  removed[field].add(key(text))
}

export function editEntry(values,field,draft,original=null) {
  const {label,count,length} = limits[field]
  const items = field==='keywords' ? draft.split(/[,，\n]/).map(clean).filter(Boolean) : [clean(draft)].filter(Boolean)
  if(!items.length) throw new Error(label+' 내용을 입력해 주세요.')
  if(items.some(item=>item.length>length)) throw new Error(label+' 하나에 '+length+'자까지 입력할 수 있어요.')
  const other = values.filter(v=>v!==original)
  const taken = new Set(other.map(key))
  if(items.some(v=>taken.has(key(v))) || unique(items).length!==items.length)
    throw new Error('같은 '+label+' 항목이 이미 있어요.')
  if(other.length+items.length>count) throw new Error(label+' 항목은 최대 '+count+'개까지 담을 수 있어요.')
  const index = values.indexOf(original)
  other.splice(index<0?other.length:index,0,...items)
  return other
}
