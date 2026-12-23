import test from 'node:test'
import assert from 'node:assert/strict'
import { createMarketArchive } from '../src/domain/market/marketArchive.js'
import { jobYear } from '../src/domain/market/jobcho.js'

const dates = jobYear('2026-06-30').dates
const date = dates.at(-2)
const filings = Array.from({ length: 11 }, (_, i) => {
  const rceptNo = date.replaceAll('-', '') + String(100000 + i)
  return { rceptNo, corpCode: '00126380', companyName: '기업', title: '공시 ' + i,
    sourceUrl: 'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + rceptNo }
})

function setup(t, files) {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(options.mode, 'same-origin')
    const data = files[url]
    return { ok: !!data, json: async () => data }
  })
  return { archive: createMarketArchive(new Intl.DateTimeFormat('ko-KR')), signal: new AbortController().signal }
}

test('saved API pages require a fresh matching count or a matching previous page', async t => {
  const saved = { source: 'OPENDART_DAY', date, checkedAt: new Date().toISOString(), count: 11, filings }
  const { archive, signal } = setup(t, { ['./.local/opendart/' + date + '.json']: saved })
  const first = await archive.cachedPage(date, 1, dates, 11, false, signal)
  assert.equal(first.source, 'saved')
  assert.equal(first.rows.length, 10)
  assert.equal(await archive.cachedPage(date, 1, dates, 9, false, signal), null)
  const next = await archive.nextPage(date, 2, dates, first, signal)
  assert.deepEqual(next.rows, filings.slice(10))
  const mismatch = { ...first, rows: [...first.rows].reverse() }
  assert.equal(await archive.nextPage(date, 2, dates, mismatch, signal), null)
  saved.checkedAt = '2020-01-01T00:00:00Z'
  assert.equal(await archive.cachedPage(date, 1, dates, 11, false, signal), null)
})

test('a dated portal manifest fills only missing counts and cannot cross filter resets', async t => {
  const row = { source: 'DART_RECENT', date, checkedAt: '2026-06-30T00:00:00Z', count: 11, originalCount: 15 }
  const { archive, signal } = setup(t, {
    './.local/history/index.json': { [date]: row, [dates[0]]: { ...row, date: dates[0] } },
    ['./.local/history/' + date + '.json']: { ...row, filings },
  })
  const counts = { [dates[0]]: 0 }, recovered = {}
  await archive.fillActivity(dates, counts, recovered, signal)
  assert.deepEqual(counts, { [dates[0]]: 0, [date]: 11 })
  assert.deepEqual(recovered, { [date]: true })
  assert.equal((await archive.backupDay(date, dates, signal)).source, 'portal')
  archive.clear()
  assert.equal(await archive.backupDay(date, dates, signal), null)
})
