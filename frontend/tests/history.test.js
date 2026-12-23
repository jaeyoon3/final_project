import test from 'node:test'
import assert from 'node:assert/strict'
import { archiveRows, collectActivity, mergeActivity, fillMissing } from '../src/domain/market/history.js'

const dates = Array.from({length:365}, (_,i) =>
  new Date(Date.UTC(2026,0,i+1)).toISOString().slice(0,10))

test('the latest 28 days are published first and the year ends with a single day', async () => {
  const accepted = []
  const signal = new AbortController().signal
  const result = await collectActivity(dates, {
    signal,
    async fetchChunk(end, size, current) {
      assert.equal(current, signal)
      assert.equal(end, dates[364-accepted.length])
      assert.equal(size, Math.min(28,365-accepted.length))
      const index = dates.indexOf(end)
      return dates.slice(index+1-size,index+1)
    },
    accept:rows => accepted.unshift(...rows)
  })
  assert.deepEqual(result, {complete:true})
  assert.deepEqual(accepted, dates)
})

test('the live day can fail without hiding any of the 364 archived days', async () => {
  const calls = [], accepted = []
  const result = await collectActivity(dates, {
    separateToday: true,
    async fetchChunk(end, size) {
      calls.push(size)
      if (end === dates.at(-1)) throw Error('OpenDART offline')
      return dates.slice(dates.indexOf(end) - size + 1, dates.indexOf(end) + 1)
    },
    accept: rows => accepted.unshift(...rows),
  })
  assert.deepEqual(calls, [1, ...Array(13).fill(28)])
  assert.deepEqual(accepted, dates.slice(0, -1))
  assert.equal(result.complete, false)
})

test('an isolated failed window leaves a gap but does not hide older records', async () => {
  let calls = 0
  const accepted = []
  const result = await collectActivity(dates.slice(0,112), {
    async fetchChunk(end) {
      if (++calls % 2) throw Error('unavailable')
      return [end]
    },
    accept:rows => accepted.push(...rows)
  })
  assert.deepEqual(result, {complete:false})
  assert.deepEqual(accepted,[dates[83],dates[27]])
})

test('two consecutive failures stop requests during a sustained outage', async () => {
  let calls = 0
  const result = await collectActivity(dates, {
    async fetchChunk() { calls++; throw Error('offline') },
    accept:() => assert.fail('unverified rows')
  })
  assert.equal(result.complete,false)
  assert.equal(calls,2)
})

test('canceling before or during a request never publishes a late response', async () => {
  const task = new AbortController()
  let calls = 0
  const options = {
    signal:task.signal,
    async fetchChunk() { calls++; task.abort(); return [] },
    accept:() => assert.fail('stale response')
  }
  assert.equal((await collectActivity(dates,options)).complete,false)
  assert.equal((await collectActivity(dates,options)).complete,false)
  assert.equal(calls,1)
})

test('only missing contiguous dates are requested when retrying sparse gaps', async () => {
  const calls = []
  await collectActivity([dates[0],dates[3],dates[4]], {
    async fetchChunk(end,size) { calls.push([end,size]); return [] },
    accept:() => {}
  })
  assert.deepEqual(calls,[[dates[4],2],[dates[0],1]])
})

test('fallback fills unknown dates including zero while live counts can replace old values', () => {
  const [a,b,c,d] = dates
  const counts = {[a]:0,[b]:10}
  const rows = [{date:a,count:7},{date:b,count:4},{date:c,count:0},{date:d,count:9}]
  assert.deepEqual(fillMissing(counts,rows),[c,d])
  assert.deepEqual(counts,{[a]:0,[b]:10,[c]:0,[d]:9})
  assert.deepEqual(mergeActivity(counts,rows),[a,b])
  assert.deepEqual(counts,{[a]:7,[b]:4,[c]:0,[d]:9})
  assert.deepEqual(mergeActivity(counts,rows),[])
})

const entry=(date,count)=>({source:'DART_RECENT',date,checkedAt:'2026-12-21T14:40:00+09:00',
  originalCount:count,count})

test('history manifests supply only requested days in calendar order, preserving a real zero',()=>{
  const [a,b,c,d]=dates
  const index={[d]:entry(d,12),[b]:entry(b,0),[a]:entry(a,3)}
  const verified=archiveRows(index,[a,b,c])
  assert.deepEqual(verified,[index[a],index[b]])
  const counts={[a]:8}
  assert.deepEqual(fillMissing(counts,verified),[b])
  assert.deepEqual(counts,{[a]:8,[b]:0})
})

test('an invalid manifest row stays unknown without suppressing neighboring valid days',()=>{
  const [a,b]=dates
  assert.deepEqual(archiveRows(null,[a,b]),[])
  for(const change of [
    {source:'OPENDART_DAY'}, {date:b}, {checkedAt:'bad'}, {count:-1}, {count:'2'},
    {count:0.5}, {originalCount:1}, {originalCount:NaN}, {originalCount:2**53}
  ]){
    const index={[a]:{...entry(a,2),...change},[b]:entry(b,5)}
    assert.deepEqual(archiveRows(index,[a,b]),[index[b]])
  }
})
