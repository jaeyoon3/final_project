import { terms } from '../documents/portfolio.js'

// Use only the selected, verified report(s). A topic from one report is not a change.
function candidates({ previous, current, highlights = [], issues = [], interests = [] }) {
  const changes = previous?.rceptNo && previous.rceptNo !== current.rceptNo
    ? [...highlights, ...issues]
      .filter(item => item.kind !== 'REMOVED' && item.topic?.trim() && item.previousQuote?.trim()
        && item.currentQuote?.trim() && item.previousQuote.trim() !== item.currentQuote.trim())
      .map(item => ({ item, previous }))
    : []
  const topics = interests.filter(item => item.topic?.trim() && item.quote?.trim())
    .map(item => ({ item:{ ...item, currentQuote:item.quote }, previous:null }))
  return [...changes, ...topics]
}

// A word found in the role takes precedence over the posting, then the PDF.
// Rank distinct words from the actual excerpt, never generated labels or tags.
function matches(quote, inputs) {
  const hits = []
  for (const [key, word] of terms(quote)) {
    const sources = inputs.filter(source => source.tokens.has(key))
    if (sources.length) hits.push({
      word, labels:sources.map(source => source.label),
      score:sources.reduce((sum, source) => sum + source.weight, 0),
    })
  }
  return hits.sort((a, b) => b.score - a.score)
}

export function careerFocus(comparison, receipt, role, posting = '', pages = []) {
  if (!receipt || receipt !== comparison?.current?.rceptNo || !role?.trim()) return null
  const inputs = [
    { label:'지원 직무명', tokens:terms(role), weight:4 },
    { label:'채용 공고', tokens:terms(posting), weight:2 },
    { label:'PDF', tokens:terms(pages.join(' ').slice(0, 150000)), weight:1 },
  ]
  let best = null
  for (const candidate of candidates(comparison)) {
    const hits = matches(candidate.item.currentQuote, inputs)
    const score = hits[0]?.score ?? 0
    if (!best || score > best.score || (score === best.score && hits.length > best.hits.length)) {
      best = { ...candidate, hits, score }
    }
  }
  if (!best) return null

  const { item, previous, hits } = best
  const hit = hits[0]
  return {
    current:comparison.current, previous, item, matched:!!hit,
    words:hits.map(match => match.word).join(' '),
    idea:hit
      ? '공시 원문과 ' + hit.labels.join('·') + '에 ‘' + hit.word + '’ 표현이 함께 나와요.'
      : '입력한 자료와 겹치는 표현을 찾지 못했어요. 공시 원문을 읽고 공고의 담당 업무와 비교해 보세요.',
    question:hit
      ? '공시에서 확인한 ‘' + hit.word + '’ 관련 업무를 맡는다면 무엇부터 확인하시겠어요?'
      : '‘' + item.topic + '’ 내용이 지원 직무와 관련 있는지 어떻게 확인하시겠어요?',
  }
}

// A match on another page cannot support advice about this specific PDF quote.
export function writingPoint(focus, quote) {
  if (!focus?.item?.currentQuote || !quote?.trim()) return null
  const evidence = terms(focus.item.currentQuote)
  const shared = [...terms(quote)].find(([key]) => evidence.has(key))
  return shared ? '공시와 PDF에 함께 나오는 ‘' + shared[1] +
    '’ 관련 경험에서 직접 맡은 일과 결과를 설명해 보세요.' : null
}
