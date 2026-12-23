import { demo } from '../config/deployment.js'
import { companyKeyword } from '../domain/company/companyLookup.js'

const companies = '/api/v1/companies'

async function read(url, signal, method = 'GET') {
  if (demo || globalThis.location?.protocol === 'file:') throw new Error('이 화면은 샘플 데이터만 사용합니다.')
  const response = await fetch(url, {
    method,
    headers: { Accept: 'application/json' },
    mode: 'same-origin',
    signal,
  })
  let data
  try {
    data = await response.json()
  } catch (error) {
    if (error.name !== 'SyntaxError') throw error
    if (response.ok) throw new Error('기업 API가 올바른 응답을 보내지 않았습니다.')
  }
  if (!response.ok) {
    const error = new Error(data?.message || '기업 정보를 불러오지 못했습니다.')
    error.status = response.status
    error.field = data?.field
    error.code = data?.code
    throw error
  }
  return data
}

export async function searchCompanies(keyword, cursor = null, signal = undefined) {
  const query = new URLSearchParams({ keyword: companyKeyword(keyword), size: '10' })
  // An empty cursor is invalid. Only send the token returned for this search.
  if (cursor) query.set('cursor', cursor)
  return read(companies + '/scroll?' + query, signal)
}

function companyUrl(companyId) {
  if (!/^[1-9]\d*$/.test(String(companyId))) {
    throw new TypeError('기업 번호를 확인해 주세요.')
  }
  return companies + '/' + companyId
}

export async function getCompany(companyId, signal = undefined) {
  return read(companyUrl(companyId), signal)
}

export async function refreshCompany(companyId, signal = undefined) {
  return read(companyUrl(companyId) + '/refresh', signal, 'POST')
}

export function getActivity(end, days, signal) {
  return read('/api/v1/disclosures/activity?' + new URLSearchParams({end, days}), signal)
}

export function getDay(date, page, signal, version) {
  const query = new URLSearchParams({date, page, preview: 'true'})
  if (version) query.set('version', version)
  return read('/api/v1/disclosures/day?' + query, signal)
}

export function getMarket(signal) {
  return read('/api/v1/disclosures/market?excludeEquity=true', signal)
}

export function checkCalendar(companyId, year, signal) {
  if (!Number.isInteger(year)) throw new TypeError('연도를 확인해 주세요.')
  return read(companyUrl(companyId) + '/disclosures/calendar/check?year=' + year + '&excludeEquity=true', signal, 'POST')
}

export function getChanges(companyId, year, signal) {
  if (!Number.isInteger(year)) throw new TypeError('연도를 확인해 주세요.')
  return read(companyUrl(companyId) + '/disclosures/changes?year=' + year, signal)
}

export async function getCalendar(companyId, year, signal) {
  if (!Number.isInteger(year)) throw new TypeError('연도를 확인해 주세요.')
  return read(companyUrl(companyId) + '/disclosures/calendar?year=' + year + '&excludeEquity=true', signal)
}

// Only link to the backend's inline viewer or the public DART filing viewer.
const originalPath = /^\/api\/v1\/companies\/[1-9]\d*\/disclosures\/[1-9]\d*\/original$/
const dartViewer = /^https:\/\/dart\.fss\.or\.kr\/dsaf001\/main\.do\?rcpNo=\d+$/

export function originalLink(disclosure) {
  const { originalUrl, sourceUrl } = disclosure ?? {}
  if (typeof originalUrl === 'string' && originalPath.test(originalUrl)) {
    return originalUrl + '?download=false'
  }
  return typeof sourceUrl === 'string' && dartViewer.test(sourceUrl) ? sourceUrl : null
}
