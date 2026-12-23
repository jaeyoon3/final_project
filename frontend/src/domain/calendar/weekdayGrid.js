// Input dates stay intact for totals and API calls. Only visible dates get grid positions.
export function weekdayGrid(dates) {
  const weekdays = dates.filter(date => {
    const day = new Date(date).getUTCDay()
    return day >= 1 && day <= 5
  })
  const offset = weekdays.length ? new Date(weekdays[0]).getUTCDay() - 1 : 0
  const months = []
  for (const [index, date] of weekdays.entries()) {
    const key = date.slice(0, 7)
    if (key + '-01' < dates[0] || weekdays[index - 1]?.startsWith(key)) continue
    const column = Math.floor((index + offset) / 5) + 1
    months.push({ key, text: Number(key.slice(-2)) + '월', column })
  }
  return { dates, weekdays, months, offset, columns: Math.ceil((weekdays.length + offset) / 5) }
}

// Use the full year's weekday index even on a screen split into two half-year panels.
export function weekdayTarget(grid, date, key) {
  const index = grid.weekdays.indexOf(date)
  if (index < 0) return
  const row = (index + grid.offset) % 5
  return {
    ArrowLeft: index - 5, ArrowRight: index + 5,
    ArrowUp: row > 0 ? index - 1 : index, ArrowDown: row < 4 ? index + 1 : index,
    Home: 0, End: grid.weekdays.length - 1,
  }[key]
}

export function firstVisibleDay(weekdays, period) {
  if (weekdays.includes(period)) return period
  const month = period?.slice(0, 7)
  return weekdays.find(day => day.startsWith(month)) ?? weekdays[0]
}
