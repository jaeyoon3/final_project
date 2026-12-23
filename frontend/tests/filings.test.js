import assert from 'node:assert/strict'
import test from 'node:test'
import { calendarMessage, fromApi, hasDartCode, types, withExcerpts } from '../src/domain/company/filings.js'
import { samples as serviceCompanies } from '../src/config/catalog.js'
import { sampleFilings, samples } from '../fixtures/catalog.js'

test('service starts without a preselected fixture or a generated report', () => {
  assert.deepEqual(serviceCompanies, [])
})

test('only a completed annual lookup supports a no-filings message', () => {
  const query = {company:{corpCode:'00192365'}, year:2026, count:0}
  assert.equal(hasDartCode(query.company), true)
  assert.equal(calendarMessage(query), '')
  assert.match(calendarMessage({...query,busy:true}), /확인하고 있습니다/)
  for (const code of [null, undefined, '', '1234', 12345678, '1234567x']) {
    assert.match(calendarMessage({...query,company:{corpCode:code}}), /고유번호/)
  }
  for (const error of [422, 429, 502, 503, 'network']) {
    const message = calendarMessage({...query,error})
    assert.ok(message)
    assert.doesNotMatch(message, /공시가 없습니다/)
  }
  const calendar = {year:2026,disclosures:[]}
  assert.match(calendarMessage({...query,calendar}), /2026년 지분공시를 제외하고 표시할 공시가 없습니다/)
  assert.equal(calendarMessage({...query,calendar,year:2025}), '')
  assert.match(calendarMessage({...query,calendar,error:502}), /이전에 불러온/)
})

test('a stored report count is independent of an annual lookup or a filtered list', () => {
  const query = {company:{corpCode:'00111874'}, year:2026, count:1}
  assert.match(calendarMessage({...query,error:502}), /전체 공시를 불러오지 못했습니다/)
  assert.equal(calendarMessage({...query,calendar:{year:2026}}), '')
})

test('calendar keeps original and amendment distinct, attaches text by receipt and ignores other years', () => {
  const latest={ rceptNo:'20261116001482', publishedOn:'2026-11-16', title:'분기보고서 (2026.09)',
    sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482' }
  const correction={...latest, rceptNo:'20261215000001', title:'[기재정정]분기보고서 (2026.09)',
    publishedOn:'2026-12-15',sourceUrl:null}
  const rows=withExcerpts({year:2026, disclosures:[latest,latest,correction,
      {...latest,publishedOn:'2025-01-11',rceptNo:'20250111000001'}]},
    {disclosures:[{...latest,businessExcerpt:'저장한 발췌'}]})
  assert.deepEqual(rows.map(r=>r.body),['','저장한 발췌'])
  assert.equal(rows[1].link,latest.sourceUrl)
  assert.equal(rows[0].type,'정기보고서')
  assert.deepEqual(withExcerpts({year:2026,disclosures:[]}, {disclosures:[latest]}),[])
})

test('a selected stored report keeps its identity when annual rows arrive', () => {
  const item = {rceptNo: '20261116001482', publishedOn: '2026-11-16', title: '분기보고서'}
  const detail = {disclosures: [{...item, sourceId: 22, businessExcerpt:'발췌'}]}
  assert.equal(fromApi(detail)[0].id, withExcerpts({year:2026,disclosures:[item]},detail)[0].id)
})

test('a more recent refresh can add same-day receipts without restoring older missing items', () => {
  const calendar = {year:2026,checkedAt:'2026-11-15T15:01:00Z',disclosures:[]}
  const detail = {lastSuccessfulAt:'2026-11-16T11:31:00+09:00',disclosures:[
    {rceptNo:'20261116001482', publishedOn:'2026-11-16', title:'분기보고서'},
    {rceptNo:'20261115001482', publishedOn:'2026-11-15', title:'반기보고서'},
    {rceptNo:'20270102001482', publishedOn:'2027-01-02', title:'사업보고서'}
  ]}
  assert.deepEqual(withExcerpts(calendar, detail).map(row=>row.id), ['20261116001482'])
  assert.deepEqual(withExcerpts({...calendar,checkedAt:'2026-11-16T12:00:00+09:00'},detail), [])
})

test('demo calendars are stable, sorted and contain weekday reports from four periods', () => {
  const ids = new Set()
  for (const company of samples) {
    for (const year of [2024, 2025, 2026]) {
      const rows = sampleFilings(company, year)
      assert.deepEqual(rows, sampleFilings(company, String(year)))
      for (const [i, row] of rows.entries()) {
        assert.ok(!ids.has(row.id))
        ids.add(row.id)
        assert.ok(i === 0 || rows[i - 1].date >= row.date)
        assert.equal(row.date.slice(0, 4), String(year))
        assert.ok(row.date <= '2026-12-15')
        assert.ok([1, 2, 3, 4, 5].includes(new Date(row.date).getUTCDay()))
        assert.ok(types.includes(row.type))
        assert.ok(row.title && row.body)
        assert.equal(row.link, null)
      }
      const reports = rows.filter(item => item.type === '정기보고서')
      assert.deepEqual(reports.map(item => item.date.slice(5, 7)), ['11', '08', '05', '03'])
      assert.equal(reports[0].title, '분기보고서 (' + year + '.09)')
      assert.equal(reports[3].title, '사업보고서 (' + (year - 1) + '.12)')
    }
  }
})

test('dense and sparse demos exercise different calendar and filtering states', () => {
  const rows = sampleFilings(samples[0], 2026)
  const days = new Map()
  for (const { date } of rows) days.set(date, (days.get(date) ?? 0) + 1)
  assert.ok(rows.length >= 200 && rows.length <= 250)
  assert.ok(days.size >= 130 && days.size <= 140)
  assert.equal(Math.min(...days.values()), 1)
  assert.ok(Math.max(...days.values()) >= 5)
  assert.equal(new Set(rows.map(row => row.date.slice(5, 7))).size, 12)
  assert.deepEqual(new Set(rows.map(row => row.type)), new Set(types))
  assert.equal(sampleFilings(samples.at(-1), 2026).length, 4)
  assert.deepEqual(sampleFilings({ companyId: 17, name: '삼성전자' }, 2026), [])
  assert.deepEqual(sampleFilings(samples[0], 2023), [])
})

test('detail mapping keeps the original excerpts, same-day order and safe original links', () => {
  const originalUrl = '/api/v1/companies/3/disclosures/9/original'
  const sourceUrl = 'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260310002820'
  const disclosures = [
    { sourceId: 7, publishedOn: '2025-03-12', title: '팀연습전자 사업보고서 (로컬 예시)' },
    { sourceId: 9, publishedOn: '2026-03-10', title: '[기재정정] 사업보고서', businessExcerpt: '발췌\n원문', originalUrl },
    { sourceId: 8, publishedOn: '2026-03-10', title: '기업설명회 개최', sourceUrl },
  ]
  const rows = fromApi({ disclosures })
  assert.deepEqual(rows.map(row => row.id), ['9', '8', '7'])
  assert.equal(disclosures[0].sourceId, 7)
  assert.deepEqual(rows[0], {
    id: '9', date: '2026-03-10', type: '정기보고서', title: '[기재정정] 사업보고서',
    body: '발췌\n원문', link: originalUrl + '?download=false',
  })
  assert.equal(rows[1].type, '거래소공시')
  assert.equal(rows[1].link, sourceUrl)
  assert.equal(rows[2].body, '')
  assert.equal(rows[2].link, null)
})

test('older saved lists must not reintroduce ownership disclosures into the guide', () => {
  const titles=['최대주주등 소유주식 변동신고서','임원ㆍ주요주주특정증권등소유상황보고서','주식등의 대량보유상황보고서','의결권대리행사권유참고서류','공개매수신고서','임원ㆍ주요주주 특정증권등 거래계획보고서']
  assert.deepEqual(fromApi({disclosures:titles.map(title=>({title}))}),[])
  assert.ok(!types.includes('지분공시'))
})
test('missing details never produce invented text, example results or guessed dates', () => {
  assert.deepEqual(fromApi(null), [])
  assert.deepEqual(fromApi({ disclosures: [] }), [])
  assert.deepEqual(fromApi({ disclosures: [{ sourceId: 4, sourceUrl: 'javascript:void(0)' }] }), [
    { id: '4', date: '', type: '기타공시', title: '', body: '', link: null },
  ])
})
