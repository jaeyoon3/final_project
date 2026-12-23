import { ref } from 'vue'
import { searchCompanies } from '../api/api.js'
import { companyMatch } from '../domain/market/market.js'

export function useMarketCompany(emit) {
  const opening = ref('')
  const unavailable = ref('')
  let lookup

  function cancelLookup() {
    lookup?.abort()
    opening.value = unavailable.value = ''
  }

  async function showCompany(row) {
    cancelLookup()
    lookup = new AbortController()
    const { signal } = lookup
    opening.value = row.rceptNo
    try {
      const page = await searchCompanies(row.corpCode, null, signal)
      if (signal.aborted) return
      const company = companyMatch(page, row.corpCode)
      if (company) emit('select', company, 'api')
      else unavailable.value = row.companyName + '의 고유번호 ' + row.corpCode + '가 기업 목록에 없습니다. 공시 제목으로 원문을 확인하세요.'
    } catch {
      if (!signal.aborted) unavailable.value = '기업 정보를 불러오지 못했습니다. 기업명을 다시 눌러 주세요.'
    } finally {
      if (!signal.aborted) opening.value = ''
    }
  }

  return { opening, unavailable, showCompany, cancelLookup }
}
