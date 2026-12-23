const nonempty = value => typeof value === 'string' && value.trim().length > 0
const clean = text => text.trim().replace(/\s+/g, ' ')

// Deep comparison can find text that isn't present in the basic comparison.
// The server verifies the excerpts. Only the calendar supplies the DART links.
export function verifyDetection(response, pair) {
  if (!response || !pair?.previous?.rceptNo || !pair.current?.rceptNo ||
      response.previousRceptNo !== pair.previous.rceptNo || response.currentRceptNo !== pair.current.rceptNo ||
      response.previousRceptNo === response.currentRceptNo || !nonempty(response.model) ||
      typeof response.reused !== 'boolean' || !Array.isArray(response.items)) return null
  const {status, model, reused} = response
  if (status === 'NO_MATERIAL_CHANGE') return response.items.length ? null : {status, model, reused, items:[]}
  if (status !== 'DETECTED' || !response.items.length || response.items.length > 3) return null
  const items = [], seen = new Set()
  for (const row of response.items) {
    if (row?.kind !== 'CHANGED') return null
    const {section, topic, kind, previousQuote, currentQuote, interpretation, question} = row
    if (![section, topic, previousQuote, currentQuote, interpretation, question].every(nonempty)) return null
    const before = clean(previousQuote), after = clean(currentQuote)
    const key = JSON.stringify([before, after])
    if (before === after || seen.has(key)) return null
    seen.add(key)
    items.push({section, topic, kind, previousQuote, currentQuote, interpretation, question})
  }
  return {status, model, reused, items}
}

export function detectionError(status) {
  switch (status) {
    case 409: return '비교 대상이 바뀌었어요. 보고서를 다시 확인해 주세요.'
    case 422: return '두 보고서에서 추가로 대조할 원문을 찾지 못했어요.'
    case 429: return '지금은 요청이 많아요. 잠시 후 다시 시도해 주세요.'
    case 502: return 'AI가 찾은 변화의 근거를 확인하지 못했어요. 두 보고서의 원문을 확인해 주세요.'
    case 503: return '지금은 AI 변화 감지를 이용할 수 없어요. 기본 비교와 원문은 계속 볼 수 있어요.'
    case 504: return '변화 감지에 시간이 오래 걸리고 있어요. 잠시 후 저장된 결과를 확인해 주세요.'
    default: return 'AI 변화 감지 결과를 받지 못했어요. 다시 요청하면 크레딧이 사용될 수 있어요.'
  }
}
