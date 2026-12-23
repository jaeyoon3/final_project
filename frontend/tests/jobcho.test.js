import test from 'node:test'
import assert from 'node:assert/strict'
import {jobYear,parseActivity,parsePage,favoriteDays,activityCountLabel} from '../src/domain/market/jobcho.js'
import {earlierHighlights} from '../src/domain/company/updates.js'
const date='2026-12-21'
const make=(publishedOn,n)=>({publishedOn,title:'사업보고서',rceptNo:n,sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+n})
const company={name:'기업',corpCode:'00126380'}
const row=make(date,'20261221000001')
test('JOB초 distinguishes loading, unavailable and confirmed zero even during refresh',()=>{
  assert.equal(activityCountLabel(undefined,true),'집계 중')
  assert.equal(activityCountLabel(undefined,false),'미확인')
  assert.equal(activityCountLabel(null,false),'미확인')
  assert.equal(activityCountLabel(0,true),'0건')
  assert.equal(activityCountLabel(0,false),'0건')
  assert.equal(activityCountLabel(1200,false),'1,200건')
})
test('JOB초 keeps 365 days of data and aligns Monday to Friday in five rows',()=>{
  for(const end of ['2024-06-03','2024-06-04','2024-06-05','2024-06-06','2024-06-07','2024-06-08','2024-06-09']){
    const {dates,weekdays,columns,offset}=jobYear(end)
    assert.equal(new Set(dates).size,365)
    assert.equal(dates.at(-1),end)
    assert.ok(weekdays.includes('2024-02-29'))
    const weekend=['2024-06-08','2024-06-09'].includes(end)
    assert.equal(weekdays.length,weekend?260:261)
    assert.equal(weekdays.at(-1),weekend?'2024-06-07':end)
    assert.equal(columns,weekend?52:53)
    assert.ok(weekdays.every((d,i)=>new Date(d).getUTCDay()===(i+offset)%5+1))
  }
})
test('JOB초 labels a weekend month start at its first visible weekday',()=>{
  const {weekdays,months,offset}=jobYear('2026-12-22')
  for(const first of ['2026-02-02','2026-03-02','2026-08-03','2026-11-02']){
    const label=months.find(m=>m.text===Number(first.slice(5,7))+'월')
    assert.equal(label.column,1+(weekdays.indexOf(first)+offset)/5)
  }
  assert.equal(jobYear('2026-08-01').months.at(-1).text,'7월')
})
test('missing data does not become a zero day, paging verifies the source and receipt',()=>{
  const day={date,count:1}
  const r={checkedAt:date,days:[day]}
  assert.equal(parseActivity(r,date,1)[0].count,1)
  assert.throws(()=>parseActivity(r,date,2))
  const page={...day,page:1,filings:[{...row,companyName:company.name,corpCode:company.corpCode}]}
  assert.equal(parsePage(page,date,1).length,1)
  assert.throws(()=>parsePage(page,date,2))
  assert.throws(()=>parsePage({...page,count:3},date,1))
  assert.throws(()=>parsePage({...page,filings:[{...page.filings[0],sourceUrl:'https://example.org'}]},date,1))
})
test('favorites combine company calendars without counting a receipt twice',()=>{
  const first={company,calendar:{year:2026,disclosures:[row]},year:2026}
  const second={...first,company:{name:'기업2',corpCode:'00164779'},calendar:{year:2026,disclosures:[make(date,'20261221000002')]}}
  const result=favoriteDays([first,first,second],date,date)
  assert.deepEqual(result.get(date).map(r=>r.companyName),['기업2','기업'])
  assert.throws(()=>favoriteDays([{...first,year:2025}],date,date))
})
test('prior changes cite a distinct older pair linked to the current period',()=>{
  const previous=make('2026-08-14','20260814003699'),old=make('2026-05-06','20260506000001')
  const earlier={current:previous,previous:old,highlights:[{kind:'ADDED',topic:'품질',description:'추가',section:'계약',previousQuote:'원래',currentQuote:'변경',tags:['계약']}]}
  const reports=[row,previous,old].map(r=>({id:r.rceptNo}))
  assert.equal(earlierHighlights({current:row,previous,earlier},reports).length,1)
  assert.deepEqual(earlierHighlights({current:row,previous,earlier:{...earlier,current:row}},reports),[])
})
