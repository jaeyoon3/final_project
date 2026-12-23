import { originalLink } from '../../api/api.js'
import { koreaToday } from '../market/jobcho.js'

// These are report periods, not receipt months. An August correction of last
// year's annual report must not displace the first-quarter filing from May.
function parseReportTitle(title) {
  if (typeof title !== 'string') return null
  const compact = title.replace(/\s/g, '')
  const match = /^(\[기재정정\])?((?:사업|반기|분기)보고서)(?:\((\d{4}\.(?:0[1-9]|1[0-2]))\))?$/.exec(compact)
  // Legacy rows use the publication month. A bare correction is ambiguous.
  if (!match || (match[1] && !match[3])) return null
  return { correction:!!match[1], kind:match[2], period:match[3] || '' }
}

export function isPastReportYear(year) {
  return Number.isInteger(year) && year > 0 && year < Number(koreaToday().slice(0,4))
}

export function topicReportLabel(year, title) {
  if (!isPastReportYear(year)) return '최신 보고서'
  const report = parseReportTitle(title)
  if (!report?.period) return year + '년 접수 ' + (report?.kind || '보고서')
  const [periodYear, month] = report.period.split('.')
  return periodYear + '년 ' + Number(month) + '월 ' + report.kind + (report.correction ? '(기재정정)' : '')
}

export function periodicReports(rows) {
  const periods = new Map()
  for (const row of rows) {
    if (row.type !== '정기보고서' || !row.title || !/^\d{14}$/.test(row.id)
        || !/^\d{4}-\d{2}-\d{2}$/.test(row.date)) continue
    const period = reportDate(row)
    if (!period || period > row.date.slice(0,7)) continue
    const last = periods.get(period)
    if (!last || last.date < row.date || (last.date === row.date && last.id < row.id)) periods.set(period, row)
  }
  return [...periods.keys()].sort().reverse().map(period => periods.get(period))
}

function reportDate(row) {
  const period = parseReportTitle(row.title)?.period
  if (period == null && row.title != null) return null
  return period?.replace('.', '-') || (row.publishedOn ?? row.date)?.slice(0,7)
}

function trusted(doc) {
  return typeof doc?.rceptNo === 'string' && /^\d{14}$/.test(doc.rceptNo)
    && originalLink({ sourceUrl:doc.sourceUrl })?.endsWith('=' + doc.rceptNo)
}

function matches(doc, row) {
  return trusted(doc) && row?.id === doc.rceptNo && (!row.date || row.date === doc.publishedOn)
    && (!row.title || row.title === doc.title)
}

// The browser has only the selected year's list. The company-scoped changes
// endpoint may also supply evidence from the immediately preceding calendar.
function priorYear(doc, latest) {
  if (!trusted(doc) || !latest || !/^\d{4}-\d{2}-\d{2}$/.test(doc.publishedOn)) return false
  return Number(doc.publishedOn.slice(0,4)) === Number(latest.id.slice(0,4)) - 1
    && doc.rceptNo.startsWith(doc.publishedOn.replaceAll('-', ''))
    && (!latest.title || parseReportTitle(doc.title) !== null)
    && reportDate(doc) <= doc.publishedOn.slice(0,7)
}

export function verifiedCurrent(response, reports) {
  return matches(response?.current, reports[0])
}

export function verifiedPair(response, reports) {
  const previous = response?.previous
  if (!verifiedCurrent(response, reports) || !previous || previous.rceptNo === response.current.rceptNo) return false
  if (matches(previous, reports[1])) return true
  // A late correction may belong to a period older than last year's latest report.
  return priorYear(previous, reports[0]) && reportDate(previous) < reportDate(response.current)
    && (!reports[1] || reportDate(reports[1]) < reportDate(previous))
}

export function verifiedSupplement(pair, response, reports, anchor) {
  if (!pair || !verifiedPair(response, reports) || !trusted(pair.current) || !trusted(pair.previous)) return false
  if (pair.current.rceptNo !== anchor?.rceptNo || pair.current.publishedOn !== anchor.publishedOn
      || pair.current.title !== anchor.title || pair.previous.rceptNo === response.previous.rceptNo
      || pair.previous.rceptNo === response.current.rceptNo) return false
  const older = pair.previous
  return reportDate(older) < reportDate(response.previous)
    && (reports.some(row => matches(older, row)) ||
        (priorYear(older, reports[0]) && !reports.some(row => reportDate(row) === reportDate(older))))
}

// checkedAgainst lists completed comparisons with the current filing. The
// earlier update compares two older filings and is not evidence for this list.
export function checkedReports(response, reports) {
  const checked = response?.checkedAgainst
  if (!Array.isArray(checked) || checked.length < 2 || !['CHANGED','NO_MATCH'].includes(response.status)
      || !verifiedPair(response, reports)) return []
  const { current, previous } = response
  const first = checked[0]
  if (!trusted(first) || first.rceptNo !== previous.rceptNo || first.title !== previous.title
      || first.publishedOn !== previous.publishedOn) return []
  const rows = [{ report:previous, label:'직전' }]
  const seen = new Set([current.rceptNo, previous.rceptNo])
  for (const report of checked.slice(1)) {
    if (!trusted(report) || seen.has(report.rceptNo) || typeof report.publishedOn !== 'string'
        || !verifiedSupplement({ current, previous:report }, response, reports, current)
        || reportDate(report) >= reportDate(rows.at(-1).report)) continue
    if (rows.length === 2 && parseReportTitle(report.title)?.kind !== parseReportTitle(current.title)?.kind) continue
    rows.push({ report, label:rows.length === 1 ? '두 기간 전' : '같은 유형' })
    seen.add(report.rceptNo)
    if (rows.length === 3) break
  }
  return rows.length > 1 ? rows : []
}
