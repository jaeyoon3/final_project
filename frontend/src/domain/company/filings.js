import { originalLink } from '../../api/api.js'

export const types = ['정기보고서', '주요사항', '거래소공시', '기타공시']

export function hasDartCode(company) {
  return typeof company?.corpCode === 'string' && /^[0-9]{8}$/.test(company.corpCode)
}

// Only a successful annual response establishes that a company had no filings.
export function calendarMessage({company, year, busy, error, calendar, count}) {
  if (!hasDartCode(company)) return '기업의 DART 고유번호를 확인할 수 없습니다. 같은 이름의 다른 기업이 있는지 확인해 주세요.'
  if (busy) return year + '년 공시를 확인하고 있습니다.'
  if (error) {
    if (calendar) return '연간 공시를 다시 확인하지 못해 이전에 불러온 목록을 표시합니다.'
    if (error === 422) return '기업의 DART 고유번호를 확인할 수 없습니다.'
    if (error === 429) return '공시 조회 요청이 많습니다. 잠시 후 다시 확인해 주세요.'
    if (error === 503) return '현재 연간 공시 조회를 이용할 수 없습니다. 잠시 후 다시 확인해 주세요.'
    return year + '년 전체 공시를 불러오지 못했습니다. 잠시 후 다시 확인해 주세요.'
  }
  if (calendar?.year === year && count === 0) {
    return year + '년 지분공시를 제외하고 표시할 공시가 없습니다. 다른 연도나 같은 이름의 기업을 확인해 주세요.'
  }
  return ''
}

// The detail API has no category field. Infer a display group only from known report titles.
function classify(title) {
  const key = title.replaceAll(/\s/g, '')
  if (/(사업|반기|분기)보고서/.test(key)) return '정기보고서'
  if (key.includes('주요사항보고서')) return '주요사항'
  if (/기업설명회|공정공시|주주총회|잠정실적|풍문또는보도/.test(key)) return '거래소공시'
  return '기타공시'
}

function newestFirst(a, b) {
  return b.date.localeCompare(a.date)
}

// Match by receipt, never title. Corrections and originals have distinct receipts.
export function withExcerpts(calendar, detail) {
  if (!Array.isArray(calendar?.disclosures)) throw new Error('공시 목록을 확인하지 못했습니다.')
  const saved = new Map((detail?.disclosures ?? []).filter(item => item.rceptNo)
    .map(report => [report.rceptNo, report]))
  const unique = new Map()
  for (const item of calendar.disclosures) {
    if (!item?.rceptNo || !item.publishedOn?.startsWith(calendar.year + '-')) continue
    const full = saved.get(item.rceptNo)
    unique.set(item.rceptNo, { ...item, businessExcerpt: full?.businessExcerpt })
  }
  // The report refresh may have found a new receipt after the annual cache was built.
  // Keep the calendar authoritative for older reports and for all other years.
  if (Date.parse(detail?.lastSuccessfulAt) > Date.parse(calendar.checkedAt)) {
    const checkedDay = new Date(Date.parse(calendar.checkedAt) + 9 * 3600000).toISOString().slice(0, 10)
    for (const [receipt, report] of saved) {
      if (!unique.has(receipt) && report.publishedOn?.startsWith(calendar.year + '-') &&
          report.publishedOn >= checkedDay) unique.set(receipt, report)
    }
  }
  return fromApi({ disclosures: [...unique.values()] })
}

export function fromApi(detail) {
  if (!Array.isArray(detail?.disclosures)) return []
  return detail.disclosures.filter(report => !/대량보유상황보고서|특정증권등(소유상황|거래계획)보고서|최대주주등소유주식변동신고서|의결권대리행사권유|공개매수(신고서|설명서|결과보고서)/.test((report.title || '').replaceAll(/\s/g,''))).map((report, index) => {
    const title = report.title ?? ''
    return {
      id: String(report.rceptNo || report.sourceId || index),
      date: report.publishedOn ?? '',
      type: classify(title),
      title,
      body: report.businessExcerpt ?? '',
      link: originalLink(report),
    }
  }).sort(newestFirst)
}
