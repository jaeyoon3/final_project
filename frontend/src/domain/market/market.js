import { originalLink } from '../../api/api.js'

const ms = 86400000
const validDay = date => {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return false
  const time = Date.parse(date)
  return Number.isFinite(time) && new Date(time).toISOString().slice(0, 10) === date
}

// A shared name cannot identify a legal entity.
export function companyMatch(page, code) {
  if (!/^\d{8}$/.test(code) || !Array.isArray(page?.items)) return null
  const exact = page.items.filter(item => item.corpCode === code && Number.isSafeInteger(item.companyId) && item.companyId > 0)
  return exact.length === 1 ? exact[0] : null
}

export function marketDays(response) {
  if (!Number.isFinite(Date.parse(response?.checkedAt)) || response?.days?.length !== 28 ||
      !Array.isArray(response.days)) throw new Error('공시 조회 기간을 확인할 수 없습니다.')
  const receipts = new Set()
  return response.days.map(({date, count, filings}, index, days) => {
    if (!validDay(date) || (index && Date.parse(date) - Date.parse(days[index - 1].date) !== ms) ||
        !Number.isSafeInteger(count) || count < 0 || !Array.isArray(filings) ||
        filings.length !== Math.min(10, count)) throw new Error('일별 공시가 누락되었습니다.')
    for (const row of filings) {
      if (!/^\d{8}$/.test(row.corpCode) || !/^\d{14}$/.test(row.rceptNo) || !row.companyName?.trim() || !row.title?.trim() ||
          receipts.has(row.rceptNo) || !originalLink({sourceUrl:row.sourceUrl}) ||
          !row.sourceUrl.endsWith('=' + row.rceptNo)) throw new Error('공시의 출처를 확인할 수 없습니다.')
      receipts.add(row.rceptNo)
    }
    return {date, count, filings}
  })
}

// A verified 365-day snapshot is usable while the network refresh is in progress.
export function landingSummary(sum, days, loading, filtered) {
  if (filtered) return null
  return {
    total: days ? sum : null,
    partial: days > 0 && days < 365,
    loading: loading && days < 365,
    unavailable: !loading && days === 0,
  }
}

export function marketLevel(count, peak) {
  return count && peak ? Math.min(4, Math.ceil(4 * count / peak)) : 0
}
