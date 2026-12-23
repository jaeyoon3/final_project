import { demo } from '../../config/deployment.js'

export function interpretationPath({companyId, year, previousRceptNo, currentRceptNo}, operation = 'interpret') {
  if (!['interpret','deep'].includes(operation) ||
      !Number.isSafeInteger(companyId) || companyId < 1 || !Number.isInteger(year) ||
      year < 1900 || year > 9999 || previousRceptNo === currentRceptNo ||
      ![previousRceptNo, currentRceptNo].every(n => typeof n === 'string' && /^\d{14}$/.test(n))) {
    throw new TypeError('비교할 보고서를 다시 확인해 주세요.')
  }
  const params = new URLSearchParams({year, previousRceptNo, currentRceptNo})
  return `v1/companies/${companyId}/disclosures/changes/${operation}?${params}`
}

// A cache miss is normal. This request never starts generation or sends credentials.
export async function publicInterpretation(selection, signal, operation) {
  if (demo || globalThis.location?.protocol === 'file:') return null
  const response = await fetch('/api/' + interpretationPath(selection, operation), {
    method:'GET', headers:{Accept:'application/json'}, mode:'same-origin',
    credentials:'omit', redirect:'error', cache:'no-store', signal,
  })
  return response.status === 200 ? response.json() : null
}

// Inputs come from verifiedHighlights / verifiedChanges / verifiedWider. Never
// combine the previous update (earlier) with the newest filing's evidence.
export function interpretationPair(view, highlights, issues, wider, active) {
  if (!view || active === 'EARLIER') return null
  const expanded = !highlights.length && wider && (active === 'WIDER' || active === 'ALL')
  const {previous, current} = expanded ? wider : view
  const evidence = expanded ? [...wider.highlights, ...wider.issues] : [...highlights, ...issues]
  return evidence.length ? {previous, current, evidence} : null
}

// Show the quotes and links already checked against the local calendar. A valid
// receipt alone does not prove that the AI's explanation cites one of our rows.
export function verifyInterpretation(result, pair) {
  if (!pair?.evidence?.length || result?.previousRceptNo !== pair.previous.rceptNo ||
      result?.currentRceptNo !== pair.current.rceptNo ||
      !nonempty(result.model) || typeof result.reused !== 'boolean' ||
      !Array.isArray(result.items) || result.items.length > Math.min(pair.evidence.length, 3)) return null
  // Older responses contained verified items without a status. An empty array
  // is a successful review only when the server explicitly marks it as such.
  const { status = 'INTERPRETED', model, reused } = result
  if (status === 'NO_MATERIAL_CHANGE') return result.items.length ? null : {status, model, reused, items:[]}
  if (status !== 'INTERPRETED' || !result.items.length) return null
  const items = []
  const seen = new Set()
  for (const item of result.items) {
    if (!nonempty(item?.interpretation) || !nonempty(item?.question)) return null
    const row = pair.evidence.find(e =>
      e.topic === item.topic && (e.kind || (e.section ? 'CHANGED' : 'NUMBER')) === item.kind &&
      (!e.section || e.section === item.section) &&
      e.previousQuote === item.previousQuote && e.currentQuote === item.currentQuote)
    if (!row || seen.has(row)) return null
    seen.add(row)
    items.push({...row, interpretation:item.interpretation, question:item.question})
  }
  return {status, model, reused, items}
}

function nonempty(value) {
  return typeof value === 'string' && value.trim().length > 0
}

export function interpretationError(status) {
  switch (status) {
    case 409: return '비교 대상이 바뀌었어요. 보고서를 다시 확인해 주세요.'
    case 422: return '이 두 보고서에서는 AI가 해석할 근거를 충분히 찾지 못했어요.'
    case 429: return '지금은 요청이 많아요. 잠시 후 다시 시도해 주세요.'
    case 502: return 'AI 답변의 근거를 확인하지 못했어요. 아래에서 원문을 확인해 주세요.'
    case 503: return '지금은 AI 해석을 이용할 수 없어요. 기본 비교와 원문은 계속 볼 수 있어요.'
    default: return 'AI 해석을 받지 못했어요. 다시 요청하면 크레딧이 사용될 수 있어요.'
  }
}
