import { weekdayGrid } from '../calendar/weekdayGrid.js'

const dayMs = 86400000

// A day with several receipts counts only once, including days above the darkest level.
export function activitySummary(grids) {
  let receipts = 0, activeDays = 0
  for (const grid of grids) {
    for (const count of Object.values(grid.counts)) {
      if (!count) continue
      receipts += count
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
  const dates = Array.from({length: (end - start) / dayMs}, (_, index) =>
    new Date(start + index * dayMs).toISOString().slice(0, 10))
  const counts = Object.fromEntries(dates.map(date => [date, 0]))
  for (const {date} of rows) if (Object.hasOwn(counts, date)) counts[date]++
  return { ...weekdayGrid(dates), counts }
}

export function monthTotals(year, rows) {
  return Array.from({length:12}, (_,i) => {
    const key = year + '-' + String(i+1).padStart(2,'0')
    return { key, count: rows.filter(row=>row.date?.startsWith(key)).length }
  })
}
