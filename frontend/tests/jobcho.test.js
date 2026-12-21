import test from 'node:test'
import assert from 'node:assert/strict'
import {jobYear,parseActivity,parsePage,favoriteDays,activityCountLabel} from '../src/jobcho.js'
import {earlierHighlights} from '../src/updates.js'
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
test('rolling year aligns seven rows by calendar weekday, including leap day',()=>{
  for(const end of [date,'2024-06-09','2026-01-01']){
    const {dates,columns,offset}=jobYear(end)
    assert.equal(new Set(dates).size,365)
    assert.equal(dates.at(-1),end)
    assert.equal(columns,53)
    assert.ok(dates.every((d,i)=>new Date(d).getUTCDay()===(i+offset)%7))
  }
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
