const dayMs = 86400000

// A day with several receipts counts only once, including days above the darkest level.
export function activitySummary(grids) {
  let receipts = 0, activeDays = 0
  for (const grid of grids) {
    for (const cell of grid.days) {
      if (!cell?.count) continue
      receipts += cell.count
      activeDays++
    }
  }
  return { receipts, activeDays }
}

export function compatiblePeriod(rows, period, kind) {
  if (!period || !kind) return period
  return rows.some(row => row.type === kind && row.date.startsWith(period)) ? period : ''
}

export function periodLabel(period) {
  if (!period) return '연간 전체'
  const [, month, day] = period.split('-').map(Number)
  return day ? month + '월 ' + day + '일' : month + '월'
}

// UTC prevents the user's time zone and daylight-saving time from shifting filing dates.
export function calendar(year, rows, firstMonth = 0, lastMonth = 12) {
  const start = Date.UTC(year, firstMonth, 1)
  const end = Date.UTC(year, lastMonth, 1)
  const offset = (new Date(start).getUTCDay() + 6) % 7
  const columns = Math.ceil(((end - start) / dayMs + offset) / 7)
  const counts = new Map()
  for (const {date} of rows) counts.set(date, (counts.get(date) || 0) + 1)
  const months = []
  const days = Array.from({length: columns * 7}, (_, i) => {
    const time = start + (i - offset) * dayMs
    if (time < start || time >= end) return null
    const date = new Date(time).toISOString().slice(0, 10)
    if (date.endsWith('-01')) months.push({key:date.slice(0,7),column:Math.floor(i/7)+1})
    const count = counts.get(date) || 0
    return { date, count, level: Math.min(count,4) }
  })
  return {months,days,columns}
}

export function monthTotals(year, rows) {
  return Array.from({length:12}, (_,i) => {
    const key = year + '-' + String(i+1).padStart(2,'0')
    return { key, count: rows.filter(row=>row.date?.startsWith(key)).length }
  })
}
