import test from 'node:test'
import assert from 'node:assert/strict'
import { dayView, localPage, portalDay, officialDay, matchesPage, readDay } from '../src/dayList.js'

import { createDayPrefetch } from '../src/dayPrefetch.js'

const date='2026-12-21'
const rows=Array.from({length:83},(_,i)=>{
  const rceptNo='20261221'+String(i+1).padStart(6,'0')
  return {rceptNo,title:'보고서 '+i,corpCode:'00126380',companyName:'기업',
    sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+rceptNo}
})
const saved={source:'DART_RECENT',date,checkedAt:'2026-12-21T15:25:00+09:00',originalCount:88,count:83,filings:rows}
const remote=async(d,p)=>({date:d,page:p,count:83,filings:rows.slice(10*(p-1),10*p)})
const fail=async()=>{throw Error('network')}
const options={date,page:1,signal:new AbortController().signal,getDay:remote,backup:()=>null}

test('live paging accepts the next ten reports and a three-report last page',async()=>{
  const first=await readDay(options)
  const second=await readDay({...options,current:first,page:2})
  assert.equal(second.page,2)
  assert.deepEqual(second.rows,rows.slice(10,20))
  assert.equal((await readDay({...options,current:second,page:9})).rows.length,3)
})

test('a failed, inconsistent or aborted page cannot replace the current list or advance its number',async()=>{
  const current=await readDay(options)
  for(const getDay of [fail,async()=>({...await remote(date,2),count:84}),async()=>({...await remote(date,2),filings:[]})]){
    const next=await readDay({...options,current,page:2,getDay,backup:()=>assert.fail('do not mix sources')})
    assert.equal(next,null)
    assert.equal(current.page,1)
    assert.deepEqual(current.rows,rows.slice(0,10))
  }
  const stopped=new AbortController()
  stopped.abort()
  assert.equal(await readDay({...options,signal:stopped.signal}),null)
})

test('a cached preview advertises only the ten available rows',async()=>{
  const preview=await readDay({...options,getDay:fail,backup:()=>dayView(date,rows.slice(0,10),'preview')})
  assert.equal(preview.count,10)
  assert.throws(()=>localPage(preview,2))
})

test('portal snapshot must be complete and coherent, with exact source and day and unique original links',()=>{
  const view=portalDay(saved,date)
  const all=Array.from({length:9},(_,i)=>localPage(view,i+1).rows).flat()
  assert.deepEqual(all,rows)
  assert.throws(()=>portalDay(saved,'2026-12-20'))
  assert.throws(()=>portalDay({...saved,count:82},date))
  assert.throws(()=>portalDay({...saved,filings:[...rows.slice(0,82),rows[0]]},date))
  assert.throws(()=>portalDay({...saved,filings:[...rows.slice(0,82),{...rows.at(-1),sourceUrl:'https://example.org'}]},date))
  assert.throws(()=>localPage(view,10))
})

const official={source:'OPENDART_DAY',date,checkedAt:saved.checkedAt,count:83,filings:rows}

test('verified OpenDART lists retain their identity, timestamp and all pages offline',async()=>{
  const view=await readDay({...options,getDay:fail,backup:d=>officialDay(official,d)})
  assert.equal(view.source,'saved')
  assert.equal(view.date,date)
  assert.equal(view.stamp,official.checkedAt)
  assert.equal(view.count,83)
  assert.deepEqual(view.rows,rows.slice(0,10))
  assert.deepEqual(localPage(view,9).rows,rows.slice(80))
})

test('OpenDART rejects cross-source, wrong-date and incomplete or corrupt archives even on the last page',()=>{
  assert.throws(()=>officialDay(saved,date))
  assert.throws(()=>officialDay(official,'2026-12-20'))
  for(const change of [
    {checkedAt:'invalid'}, {count:82}, {filings:rows.slice(0,-1)},
    {filings:[...rows.slice(0,-1),rows[0]]},
    {filings:[...rows.slice(0,-1),{...rows.at(-1),sourceUrl:rows[0].sourceUrl}]}
  ])assert.throws(()=>officialDay({...official,...change},date))
})

test('live page and offline snapshot must agree on date, count and ordered receipts before switching',async()=>{
  const archive=officialDay(official,date)
  assert.equal(matchesPage(archive,null),true)
  for(const page of [1,2,9]){
    const current=await readDay({...options,page})
    assert.equal(matchesPage(archive,current),true)
    for(const change of [
      {date:'2026-12-20'}, {count:84}, {rows:current.rows.slice(1)},
      {rows:[...current.rows].reverse()}, {rows:rows.slice(20,20+current.rows.length)}
    ])assert.equal(matchesPage(archive,{...current,...change}),false)
  }
})

test('prefetch only moves one page at a time, keeps three recent pages and expires after a minute',async()=>{
  const calls=[]
  let now=100
  const cache=createDayPrefetch((d,p)=>{calls.push(p);return remote(d,p)},()=>now)
  let current=await readDay(options)
  cache.prepare(current)
  for(const page of [2,3,4]){
    const next=await cache.take(current,page)
    assert.equal(next.page,page)
    assert.equal(cache.take(current,page),next)
    assert.deepEqual(calls,Array.from({length:page-1},(_,i)=>i+2))
    if(page<4){current=next;cache.prepare(next)}
  }
  assert.equal(cache.take(current,1),null)
  assert.equal(cache.take(current,2).page,2)
  now+=60_000
  assert.equal(cache.take(current,2),null)
})

test('the last page looks back and single-page or non-API views make no speculative requests',async()=>{
  const calls=[]
  const cache=createDayPrefetch((d,p)=>{calls.push(p);return remote(d,p)})
  const last=await readDay({...options,page:9})
  cache.prepare(last)
  assert.equal((await cache.take(last,8)).page,8)
  for(const source of ['favorites','saved','portal','preview','api']){
    cache.prepare(dayView(date,source==='api'?rows.slice(0,10):rows,source))
  }
  assert.equal(cache.take(last,8),null)
  assert.deepEqual(calls,[8])
})

test('a wrong date, changed total, invalid receipt or failed prefetch cannot populate the cache',async()=>{
  const first=await readDay(options)
  const good=await remote(date,2)
  for(const getDay of [fail,async()=>({...good,date:'2026-12-20'}),async()=>({...good,count:84}),
    async()=>({...good,filings:Array(10).fill(rows[0])})]){
    const cache=createDayPrefetch(getDay)
    cache.prepare(first)
    assert.equal(await cache.take(first,2),null)
    assert.equal(cache.take(first,2),null)
  }
})

test('a refresh or changed aggregate cancels the pending request and discards previous pages',async()=>{
  const first=await readDay(options)
  let signal
  const cache=createDayPrefetch((d,p,s)=>{signal=s;return remote(d,p)})
  cache.prepare(first)
  const inflight=cache.take(first,2)
  cache.clear()
  assert.equal(signal.aborted,true)
  assert.equal(await inflight,null)
  cache.prepare(first)
  assert.equal(cache.take({...first,count:84},2),null)
  assert.equal(signal.aborted,true)
  assert.equal(cache.take(first,1),null)
})
