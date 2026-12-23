import test from 'node:test'
import assert from 'node:assert/strict'
import { marketDays, marketLevel, companyMatch, landingSummary } from '../src/domain/market/market.js'
test('home skips favorite results and never treats an unknown day as zero',()=>{
  assert.equal(landingSummary(12,365,false,true),null)
  assert.deepEqual(landingSummary(0,0,true,false),{total:null,loading:true,partial:false,unavailable:false})
  assert.deepEqual(landingSummary(0,0,false,false),{total:null,loading:false,partial:false,unavailable:true})
  assert.deepEqual(landingSummary(0,365,false,false),{total:0,loading:false,partial:false,unavailable:false})
})
test('home waits for chunks, labels incomplete results and can show a complete snapshot during refresh',()=>{
  assert.equal(landingSummary(192,28,true,false).loading,true)
  assert.deepEqual(landingSummary(192,28,false,false),{total:192,loading:false,partial:true,unavailable:false})
  assert.deepEqual(landingSummary(193,365,true,false),{total:193,loading:false,partial:false,unavailable:false})
})
const row={corpCode:'00126380',companyName:'테스트',title:'정기보고서',rceptNo:'20260201000001',sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260201000001'}
const make=()=>({checkedAt:'2026-02-28T11:01:00+09:00', days:Array.from({length:28},(_,i)=>({date:'2026-02-'+String(i+1).padStart(2,'0'),count:i?0:1,filings:i?[]:[{...row}]}))})
test('market checks continuity and preserves real zero-count days',()=>{
  const data=make()
  assert.deepEqual(marketDays(data),data.days)
  data.days[2].date=data.days[3].date
  assert.throws(()=>marketDays(data))
  data.days.pop()
  assert.throws(()=>marketDays(data))
})
test('market only links to the matching DART receipt',()=>{
  const data=make()
  data.days[0].filings[0].sourceUrl='https://example.org/?rcpNo='+row.rceptNo
  assert.throws(()=>marketDays(data))
  data.days[0].filings[0].sourceUrl=row.sourceUrl.slice(0,-1)+'2'
  assert.throws(()=>marketDays(data))
})
test('market links select a legal entity by exact code, never by a shared name',()=>{
  const a={companyId:1,corpCode:'00192365',name:'대원산업'}
  const b={companyId:4,corpCode:'00872063',name:a.name}
  assert.equal(companyMatch({items:[a,b]},b.corpCode), b)
  assert.equal(companyMatch({items:[a]},b.corpCode), null)
  assert.equal(companyMatch({items:[a,a]},a.corpCode), null)
  const bad=make()
  bad.days[0].filings[0].corpCode='123'
  assert.throws(()=>marketDays(bad))
})
test('market intensity compares each day with the highest daily count',()=>{
  assert.deepEqual([0,1,25,26,75,100].map(n=>marketLevel(n,100)), [0,1,1,2,3,4])
  assert.equal(marketLevel(0,0),0)
})
