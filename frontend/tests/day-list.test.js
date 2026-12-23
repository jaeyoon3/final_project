import test from 'node:test'
import assert from 'node:assert/strict'
import { dayView, localPage, portalDay, officialDay, matchesPage, readDay } from '../src/domain/market/dayList.js'

import { createDayPrefetch } from '../src/domain/market/dayPrefetch.js'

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

const previewResponse=(p,version='A',skipped=0,count=83)=>({
  date,page:p,count,version,skipped,
  filings:rows.slice(10*(p-1)+skipped,Math.min(10*p,count)),
  preview:rows.slice(10*p,Math.min(10*p+3,count))
})
const withPreview=(page,change={},prefix)=>readDay({...options,page,prefix,
  getDay:async()=>({...previewResponse(page),...change})})

test('only the next three rows are ready before a click, the rest arrive without duplicates',async()=>{
  const first=await withPreview(1)
  const cache=createDayPrefetch()
  cache.remember(first)
  const prefix=cache.take(first,2)
  assert.deepEqual(prefix.rows,rows.slice(10,13))
  assert.equal(prefix.partial,true)
  assert.equal(cache.take(first,3),null)
  const second=await withPreview(2,previewResponse(2,'A',3),prefix)
  assert.deepEqual(second.rows,rows.slice(10,20))
  assert.deepEqual(second.ahead,rows.slice(20,23))
  cache.remember(second)
  assert.equal(cache.take(second,1),first)
})

test('only a matching version, date, page and count can complete a prefix',async()=>{
  const cache=createDayPrefetch()
  const first=await withPreview(1)
  cache.remember(first)
  const prefix=cache.take(first,2)
  for(const change of [{version:'B'},{date:'2026-12-20'},{page:3},{count:84},{rows:rows.slice(10,12)}]){
    assert.equal(await withPreview(2,previewResponse(2,'A',3),{...prefix,...change}),null)
  }
  const duplicate={...previewResponse(2,'A',3),filings:rows.slice(12,19)}
  assert.equal(await withPreview(2,duplicate,prefix),null)
  const fresh=await withPreview(2,{version:'B',filings:rows.slice(10,20).reverse()},prefix)
  assert.deepEqual(fresh.rows,rows.slice(10,20).reverse())
  cache.remember(fresh)
  assert.equal(cache.take(fresh,1),null)
})

test('one, two or three final rows already complete the page and never cross the end',async()=>{
  for(const count of [11,12,13,14]){
    const first=await withPreview(1,previewResponse(1,'A',0,count))
    const cache=createDayPrefetch()
    cache.remember(first)
    const tail=cache.take(first,2)
    assert.equal(tail.partial,count>13)
    assert.deepEqual(tail.rows,rows.slice(10,Math.min(count,13)))
    assert.equal(cache.take(first,3),null)
  }
})

test('ignore corrupt or oversized previews and support older servers and local lists',async()=>{
  const cache=createDayPrefetch()
  for(const preview of [rows.slice(10,14),rows.slice(9,12),[{}, {}, {}],null]){
    const first=await withPreview(1,{preview})
    cache.remember(first)
    assert.deepEqual(first.rows,rows.slice(0,10))
    assert.equal(cache.take(first,2),null)
  }
  for(const first of [await readDay(options),portalDay(saved,date),officialDay(official,date),dayView(date,rows,'favorites')]){
    cache.remember(first)
    assert.equal(cache.take(first,2),null)
  }
})

test('the cache holds three visited pages for one minute and clears on scope changes',async()=>{
  let now=100
  const cache=createDayPrefetch(()=>now)
  const pages=await Promise.all([1,2,3,4].map(p=>withPreview(p)))
  pages.forEach(cache.remember)
  assert.equal(cache.take(pages[3],1),null)
  assert.equal(cache.take(pages[3],2),pages[1])
  now+=60_000
  assert.equal(cache.take(pages[3],5),null)
  cache.remember(pages[0])
  cache.clear()
  assert.equal(cache.take(pages[0],2),null)
})
