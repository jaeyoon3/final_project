import { originalLink } from '../../api/api.js'
import { demo } from '../../config/deployment.js'

export const briefTopics = [
  { focus:'BUSINESS', label:'사업 내용', hint:'사업 활동과 더 확인할 점을 정리해요.' },
  { focus:'INTERVIEW', label:'면접 준비', hint:'공시를 바탕으로 면접 질문과 질문의 배경을 정리해요.' },
]

export function briefPath({companyId, year, focus}) {
  if (!Number.isSafeInteger(companyId) || companyId < 1 || !Number.isInteger(year) ||
      year < 1900 || year > 9999 || !briefTopics.some(item => item.focus === focus)) {
    throw new TypeError('기업과 접수 연도, 분석할 주제를 확인해 주세요.')
  }
  return 'v1/companies/' + companyId + '/disclosures/brief?' + new URLSearchParams({year, focus})
}

export async function readBrief(selection, signal) {
  if (demo || globalThis.location?.protocol === 'file:') return null
  const response = await fetch('/api/' + briefPath(selection), {
    method:'GET', mode:'same-origin', headers:{Accept:'application/json'},
    credentials:'omit', redirect:'error', cache:'no-store', signal,
  })
  if (response.status === 204) return
  if (response.status !== 200) throw Object.assign(new Error(), {status:response.status})
  return response.json()
}

const nonempty = value => typeof value === 'string' && !!value.trim()

export function hasBriefSources(calendar, {companyId, year}) {
  return calendar?.year === year && (calendar.companyId == null || calendar.companyId === companyId)
    && Array.isArray(calendar.disclosures) && calendar.disclosures.length > 0
}

// Render the calendar's DART link, never a URL supplied by the generated text.
function checkedSource(row, calendar) {
  if (typeof row?.rceptNo !== 'string' || !/^\d{14}$/.test(row.rceptNo)) return null
  const source = calendar.disclosures.find(doc => doc?.rceptNo === row.rceptNo)
  if (!source || !nonempty(source.title) || source.title !== row.title || source.publishedOn !== row.publishedOn ||
      typeof source.publishedOn !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(source.publishedOn) ||
      !source.publishedOn.startsWith(calendar.year + '-') || !row.rceptNo.startsWith(source.publishedOn.replaceAll('-','')) ||
      source.sourceUrl !== row.sourceUrl || !originalLink({sourceUrl:source.sourceUrl})?.endsWith('=' + source.rceptNo)) return null
  const {rceptNo, title, publishedOn, sourceUrl} = source
  return {rceptNo, title, publishedOn, sourceUrl}
}

export function verifyBrief(response, selection, calendar) {
  if (!hasBriefSources(calendar, selection) || !response ||
      response.year !== selection.year || response.focus !== selection.focus ||
      !Array.isArray(response.items) || response.items.length > 3) return null
  const {status, sourceType, model, reused, items} = response
  if (!['PERIODIC','OTHER','MIXED'].includes(sourceType) || !nonempty(model) || typeof reused !== 'boolean') return null
  // Older single-source responses only listed citations. Do not infer coverage
  // of the entire year's calendar from those citations.
  const reviewed = response.sources === undefined && sourceType !== 'MIXED' ? items : response.sources
  if (!Array.isArray(reviewed) || reviewed.length > 4) return null
  const sources = new Map()
  for (const row of reviewed) {
    const source = checkedSource(row, calendar)
    if (!source) return null
    sources.set(source.rceptNo, source)
  }
  const result = {status, sourceType, model, reused, sources:[...sources.values()], items:[]}
  if (status === 'NO_INSIGHT' || status === 'NO_SOURCE') return items.length ? null : result
  if (status !== 'SUMMARIZED' || !items.length) return null
  const seen = new Set()
  for (const row of items) {
    const source = checkedSource(row, calendar)
    if (!source || !sources.has(source.rceptNo) || ![row.section,row.quote,row.question,row.summary].every(nonempty)) return null
    const key = JSON.stringify([source.rceptNo,row.section,row.quote.trim().replace(/\s+/g,' ')])
    if (seen.has(key)) return null
    seen.add(key)
    const {section, quote, question, summary} = row
    result.items.push({...source,section,quote,question,summary})
  }
  return result
}

export function briefError(status) {
  switch (status) {
    case 401: return '로그인한 뒤 다시 시도해 주세요.'
    case 409: return '분석한 공시가 현재 목록과 일치하지 않아요. 공시를 다시 확인해 주세요.'
    case 422: return '선택한 주제를 분석할 공시 원문이 부족해요.'
    case 429: return '요청이 많아요. 잠시 후 다시 시도해 주세요.'
    case 502: return '공시 원문이나 AI 답변의 근거를 확인하지 못했어요.'
    case 503: return '지금은 공시 분석을 이용할 수 없어요.'
    case 504: return '분석이 늦어지고 있어요. 잠시 후 저장된 결과를 확인해 주세요.'
    default: return '공시 분석 결과를 불러오지 못했어요. 잠시 후 다시 확인해 주세요.'
  }
}
