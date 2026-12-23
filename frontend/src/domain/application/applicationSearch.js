// Search covers all of the signed-in user's records, not just the visible page.
export async function loadApplications(library, signal) {
  const records = new Map()
  const incomplete = () => new Error('지원 목록을 모두 불러오지 못했어요. 새로고침해 주세요.')
  let total, pageSize
  for (let index = 0; ; index++) {
    signal?.throwIfAborted()
    const { items, page = index, size = 20, totalElements } = await library.listApplications(index, signal)
    signal?.throwIfAborted()
    if (!index) {
      total = totalElements
      pageSize = size
    }
    if (!Number.isSafeInteger(total) || total < 0 || !Number.isSafeInteger(size) || size < 1 ||
        page !== index || size !== pageSize || totalElements !== total ||
        !Array.isArray(items) || items.length > size) throw incomplete()
    const before = records.size
    for (const row of items) {
      if (!Number.isSafeInteger(row?.applicationId) || row.applicationId < 1) throw incomplete()
      if (!records.has(row.applicationId)) records.set(row.applicationId, row)
    }
    if (records.size === total) return [...records.values()]
    // A concurrent edit can shift an offset page. Don't publish partial results or loop forever.
    if (records.size === before || items.length < size || (index + 1) * size >= total) throw incomplete()
  }
}

export function applicationState(row) {
  if (!row.guides?.length) return 'draft'
  return row.guides[0].changeReasons?.length || row.changeReasons?.length ? 'changed' : 'ready'
}

const names = new Intl.Collator('ko', { numeric:true, sensitivity:'base' })
const normalize = text => text.normalize('NFKC').toLowerCase().replace(/\s+/g, '')
function matches(row, terms) {
  const fields = [
    row.companyName, row.roleName, row.postingText,
    ...(row.documents ?? []).map(doc => doc.fileName),
    ...(row.keywords ?? []), ...(row.recentIssues ?? []),
  ].filter(Boolean).map(normalize)
  return terms.every(term => fields.some(field => field.includes(term)))
}

// LocalDateTime values from the application API are UTC, like applicationTime in updates.js.
function updated(row) {
  const value = row.updatedAt || row.createdAt
  if (!value) return 0
  return Date.parse(/(?:Z|[+-]\d\d:\d\d)$/i.test(value) ? value : value + 'Z') || 0
}

export function filterApplications(rows, { query = '', status = 'all', sort = 'recent' } = {}) {
  const terms = query.trim().split(/\s+/).filter(Boolean).map(normalize)
  const results = rows.filter(row => (status === 'all' || applicationState(row) === status) &&
    (!terms.length || matches(row, terms)))
  return results.sort((a,b) => {
    if (sort === 'company') {
      const order = names.compare(a.companyName, b.companyName)
      if (order) return order
    }
    if (sort === 'guides') {
      const count = (b.guides?.length ?? 0) - (a.guides?.length ?? 0)
      if (count) return count
    }
    const recent = updated(b) - updated(a) || b.applicationId - a.applicationId
    return sort === 'oldest' ? -recent : recent
  })
}
