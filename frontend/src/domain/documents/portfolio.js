// Some Korean PDFs use a standard character map instead of embedding a Unicode map.
// Package those maps with the viewer so even a file:// build can read them offline.
class KoreanCMaps {
  async fetch({ name }) {
    const maps = import.meta.glob('/node_modules/pdfjs-dist/cmaps/{Adobe-Korea1*,KSC*,UniKS*}.bcmap', {
      query: '?url&inline', import: 'default',
    })
    const load = maps['/node_modules/pdfjs-dist/cmaps/' + name + '.bcmap']
    if (!load) throw new Error('이 PDF에 사용된 문자 인코딩을 지원하지 않습니다.')
    const data = await load()
    const bytes = atob(data.slice(data.indexOf(',') + 1))
    return { cMapData: Uint8Array.from(bytes, c => c.charCodeAt(0)), isCompressed: true }
  }
}

function pageText(items) {
  // PDF.js already supplies spaces where word gaps occur. Joining glyph runs with
  // an extra space would break Korean words printed as separate drawing commands.
  return items.map(item => (item.str ?? '') + (item.hasEOL ? '\n' : ''))
    .join('').normalize('NFC').replace(/[ \t]+/g, ' ').replace(/ *\n+ */g, '\n').trim()
}

class PortfolioError extends Error {}

// Extraction and preview use the same local worker and bundled Korean CMaps.
// The caller owns the loading task and must destroy it when finished.
export async function openPdfTask(file) {
  if (!file?.size) throw new PortfolioError('내용이 있는 PDF 파일을 선택해 주세요.')
  if (file.size > 10 * 1024 * 1024) throw new PortfolioError('10MB 이하의 PDF를 선택해 주세요.')
  const data = new Uint8Array(await file.arrayBuffer())
  if (!new TextDecoder().decode(data.subarray(0, 1024)).includes('%PDF-')) {
    throw new PortfolioError('PDF 형식을 확인해 주세요. 확장자만 바꾼 파일은 읽을 수 없습니다.')
  }
  const [pdf, worker] = await Promise.all([
    import('pdfjs-dist/build/pdf.mjs'),
    import('pdfjs-dist/build/pdf.worker.min.mjs?url&inline'),
  ])
  pdf.GlobalWorkerOptions.workerSrc = worker.default
  return pdf.getDocument({
    data, CMapReaderFactory: KoreanCMaps, useWorkerFetch: false,
    isEvalSupported: false, useWasm: false, enableXfa: false,
  })
}

export async function extractPages(file) {
  if (!file || !/\.pdf$/i.test(file.name)) {
    throw new PortfolioError('내용이 있는 PDF 파일을 선택해 주세요.')
  }

  let task
  try {
    task = await openPdfTask(file)
    const doc = await task.promise
    if (doc.numPages > 20) throw new PortfolioError('20쪽 이하의 PDF를 선택해 주세요.')
    const pages = []
    for (let n = 1; n <= doc.numPages; n++) {
      const page = await doc.getPage(n)
      const text = await page.getTextContent()
      pages.push(pageText(text.items))
      page.cleanup()
    }
    if (!pages.some(text => /[\p{L}\p{N}]/u.test(text))) {
      throw new PortfolioError('읽을 수 있는 글자가 없습니다. 글자를 선택할 수 있는 PDF로 다시 저장해 주세요.')
    }
    return pages
  } catch (error) {
    if (error instanceof PortfolioError) throw error
    if (error.name === 'PasswordException') {
      throw new PortfolioError('암호로 보호된 파일입니다. 암호가 없는 PDF를 선택해 주세요.')
    }
    throw new PortfolioError('PDF를 읽지 못했습니다. 파일이 정상적으로 열리는지 확인해 주세요.')
  } finally {
    await task?.destroy().catch(() => {})
  }
}

const stopWords = new Set([
  '경험', '개발', '개발자', '직무', '업무', '지원', '필수', '우대', '관련', '활용', '담당',
  '기반', '채용', '서비스', '기술', '요구', '프로젝트', '작업', '필요', '가능', '보유', '역량',
  '문제', '다양한', '통해', '대한', '있는', '하는', '하고', '및', '합니다', '있는분', '포트폴리오',
  '회사', '기업', '공시', '보고서', '주요', '대표', '사업', '개요', '설명', '있으며', '있습니다',
  '내용', '당사', '자료', '본문', '참고사항', '기타', '항목', '위한', '통한', '또는',
  'and', 'the', 'with', 'for', 'from', 'of', 'on', 'to', 'in', 'is', 'are', 'as', 'engineer', 'developer',
])

// Keep the original spelling for display. Only match words supplied by the
// applicant or the source documents, without inferring skills from job titles.
export function terms(text = '') {
  const words = text.normalize('NFKC').match(/[가-힣]+|[A-Za-z][A-Za-z0-9+#]*/g) ?? []
  const result = new Map()
  for (const word of words) {
    const token = word.replace(/^([가-힣]{2,}?)(으로|에서|까지|을|를|이|가|와|과|의|에|로|은|는|했습니다|합니다|하며|하여|하고|하는)$/, '$1')
    const key = token.toLowerCase()
    if (key.length > 1 && !stopWords.has(key)) result.set(key, token)
  }
  return result
}

export function matches(text, keywords) {
  const lower = text.normalize('NFKC').toLowerCase()
  const latin = new Set(lower.match(/[a-z][a-z0-9+#]*/g))
  return [...keywords].filter(([key]) => /[가-힣]/.test(key) ? lower.includes(key) : latin.has(key))
    .map(([, token]) => token)
}

function* excerpts(text) {
  // Keep contact and cover lines out of quotes without rewriting the text around them.
  for (const block of text.split(/^.*(?:@|포트폴리오|이력서|\bportfolio\b).*$/gim)) {
    yield* sentences(block)
  }
}

function* sentences(text) {
  // Keep up to three adjacent sentences, preserving original text and line breaks.
  const starts = []
  for (const match of text.matchAll(/\S[\s\S]*?(?:[.!?](?=\s|$)|$)/g)) {
    const sentence = match[0]
    if (sentence.length > 160 || sentence.split('\n').length > 4) {
      // Slides and bullet lists may have no punctuation. Avoid quoting an entire header.
      starts.length = 0
      for (const line of sentence.split('\n')) {
        for (let i = 0; i + 20 <= line.length; i += 120) yield line.slice(i, i + 160).trim()
      }
      continue
    }
    starts.push(match.index)
    if (starts.length > 3) starts.shift()
    const end = match.index + sentence.length
    for (const start of starts) {
      if (end - start >= 20 && end - start <= 160) yield text.slice(start, end)
    }
  }
}

// Compare distinct words, not keyword repetitions. A posting match has priority
// over any tie-breaker. A company topic by itself is not evidence of job fit.
export function recommend(pages, role = '', posting = '', issue = '', emphasis = '') {
  const groups = [posting, role, issue, emphasis].map(terms)
  let best
  for (const [index, text] of pages.entries()) {
    for (const quote of excerpts(text)) {
      // A list of skills alone is not project evidence.
      if (!/다[.!?]|구현|개선|단축|해결|구축|설계|개발(?!자)|분석|기획|제작|운영|적용|검증|테스트|수행|달성|관리|자동화|[a-z]ed\b/i.test(quote)) continue
      const [job, title, topic, angle] = groups.map(group => matches(quote, group))
      if (!job.length && !title.length) continue
      const score = [job.length, title.length, angle.length, topic.length, Number(/다\.$/.test(quote)), -quote.length]
      const diff = best && score.findIndex((value, i) => value !== best.score[i])
      if (!best || (diff >= 0 && score[diff] > best.score[diff])) {
        best = { page: index + 1, quote, score, job, title, topic }
      }
    }
  }
  if (!best) return null
  const { page, quote, job, title, topic } = best
  const direct = job.length ? job : title
  const focus = direct.slice(0, 3).join(' · ')
  const basis = job.length ? '채용 공고' : '지원 직무명'
  const shared = topic.find(term => direct.includes(term)) ?? topic[0]
  const overlap = shared ? ' 공시에서도 ‘' + shared + '’ 표현을 확인할 수 있습니다.' : ''
  const reason = 'PDF ' + page + '쪽에서 ' + basis + '의 키워드 ‘' + focus + '’ 관련 경험을 찾았습니다.' + overlap
  return {
    page, quote, reason,
    essay: '‘' + focus + '’ 관련 경험에서 맡은 일을 먼저 설명하세요. 본인이 선택한 방법과 그 이유를 적고, 문서에서 확인할 수 있는 결과로 마무리하세요.',
    questions: [
      '‘' + focus + '’ 관련 경험에서 본인이 맡은 일과 직접 내린 결정은 무엇이었나요?',
      '그때 검토한 다른 방법과 최종 선택의 기준은 무엇이었나요?',
      '같은 조건에서 결과를 다시 확인하려면 어떤 기록을 남겨야 할까요?',
    ],
  }
}
