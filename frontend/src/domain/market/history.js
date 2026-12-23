// The API takes a contiguous window ending on a given date. Work backwards
// so the newest dates are visible while older windows are still being read.
export async function collectActivity(dates, {fetchChunk, accept, signal, separateToday = false}) {
  let complete = true
  let failures = 0
  let end = dates.length
  while (end > 0) {
    if (signal?.aborted) return {complete:false}
    const finish = dates[end-1]
    let start = end-1
    // An unavailable live day must not hide yesterday's committed DB snapshot.
    const limit = separateToday && end === dates.length ? 1 : 28
    while (start > 0 && end-start < limit &&
      Date.parse(dates[start])-Date.parse(dates[start-1]) === 86400000) start--
    const size = end-start
    end = start
    let rows
    try {
      rows = await fetchChunk(finish, size, signal)
    } catch {
      complete = false
      if (signal?.aborted || ++failures >= 2) return {complete:false}
      continue
    }
    if (signal?.aborted) return {complete:false}
    failures = 0
    await accept(rows)
  }
  return {complete:complete && !signal?.aborted}
}

export function mergeActivity(counts, rows) {
  const changed = []
  for (const {date, count} of rows) {
    if (counts[date] === count) continue
    counts[date] = count
    changed.push(date)
  }
  return changed
}

export function fillMissing(counts, rows) {
  return mergeActivity(counts, rows.filter(({date}) => counts[date] == null))
}

// Check the archive manifest before filling gaps. Lists are verified separately.
export function archiveRows(index, dates) {
  return dates.map(date=>{
    const row=index?.[date]
    if(row?.source==='DART_RECENT' && row.date===date &&
       Number.isFinite(Date.parse(row.checkedAt)) &&
       Number.isSafeInteger(row.count) && row.count>=0 &&
       Number.isSafeInteger(row.originalCount) && row.originalCount>=row.count) return row
  }).filter(Boolean)
}
