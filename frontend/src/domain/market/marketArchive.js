import { dayView, localPage, portalDay, officialDay, matchesPage } from './dayList.js'
import { archiveRows, fillMissing } from './history.js'
import { parseActivity, dayMs } from './jobcho.js'
import { marketDays } from './market.js'

// Only instantiated by the development build. No local requests or shared state at module load.
export function createMarketArchive(clock) {
  const history = new Map()
  let snapshot

  async function readJson(path, signal, cache = 'no-store') {
    const response = await fetch('./.local/' + path, { mode: 'same-origin', cache, signal })
    return response.ok ? response.json() : null
  }

  async function officialSnapshot(dates, signal) {
    try {
      const data = await readJson('opendart/activity.json', signal)
      if (data?.source !== 'OPENDART_ACTIVITY' || data.end > dates.at(-1) || data.end < dates[0]) return []
      return parseActivity({ ...data, checkedAt: data.days[0].checkedAt }, data.end, 365)
        .filter(row => row.date >= dates[0] && row.date <= dates.at(-1))
    } catch { return [] }
  }

  async function latestSnapshot(dates) {
    try {
      snapshot ??= readJson('market-archive.json', undefined, 'default')
      const data = await snapshot
      const days = marketDays(data.preview)
      const end = days.at(-1).date
      if (end > dates.at(-1) || end < dates[0] || !data.activity?.length || data.activity.length > 365) return null
      return {
        days,
        stamp: clock.format(new Date(data.preview.checkedAt)),
        activity: parseActivity({ days: data.activity, checkedAt: data.checkedAt }, end, data.activity.length),
      }
    } catch { return null }
  }

  // Prefer OpenDART counts. Public list counts only fill dates that are still unknown.
  async function fillActivity(dates, counts, recovered, signal) {
    const official = await officialSnapshot(dates, signal)
    if (signal.aborted) return []
    fillMissing(counts, official)
    if (Object.keys(counts).length < dates.length) {
      const saved = await latestSnapshot(dates)
      if (signal.aborted) return []
      if (saved) fillMissing(counts, saved.activity.filter(row => row.date >= dates[0] && row.date <= dates.at(-1)))
    }
    if (Object.keys(counts).length < dates.length) {
      try {
        const rows = archiveRows(await readJson('history/index.json', signal), dates)
        if (signal.aborted) return []
        for (const row of rows) history.set(row.date, row)
        for (const date of fillMissing(counts, rows)) recovered[date] = true
      } catch { /* Optional local archive unavailable. */ }
    }
    return official
  }

  async function savedApiList(date, dates, signal) {
    if (!dates.includes(date)) return null
    try {
      const data = await readJson('opendart/' + date + '.json', signal)
      return officialDay(data, date)
    } catch { return null }
  }

  async function savedList(date, signal) {
    const entry = history.get(date)
    if (!entry) return null
    try {
      const data = await readJson('history/' + date + '.json', signal, 'default')
      if (entry.checkedAt !== data.checkedAt || entry.count !== data.count ||
          entry.originalCount !== data.originalCount) return null
      return portalDay(data, date)
    } catch { return null }
  }

  async function cachedPage(date, page, dates, count, recovered, signal) {
    if (date !== dates.at(-1) && page === 1) {
      const stored = await savedApiList(date, dates, signal)
      if (stored && stored.count === count && Date.now() - Date.parse(stored.stamp) < dayMs) return stored
    }
    return recovered && !signal.aborted ? savedList(date, signal) : null
  }

  async function backupDay(date, dates, signal) {
    const saved = await savedApiList(date, dates, signal) || await savedList(date, signal)
    if (saved || signal.aborted) return saved
    try {
      const data = await readJson('dart-recent.json', signal, 'default')
      if (data?.date === date) return portalDay(data, date)
    } catch { /* The 28-day preview is independent of the public list. */ }
    if (signal.aborted) return null
    const preview = await latestSnapshot(dates)
    const found = preview?.days.find(day => day.date === date)
    return found?.filings.length ? dayView(date, found.filings, 'preview', preview.stamp) : null
  }

  async function nextPage(date, page, dates, current, signal) {
    const saved = await savedApiList(date, dates, signal)
    if (!saved || !matchesPage(saved, current) || page > Math.ceil(saved.count / 10)) return null
    return localPage(saved, page)
  }

  return { fillActivity, cachedPage, backupDay, nextPage, clear: () => history.clear() }
}
