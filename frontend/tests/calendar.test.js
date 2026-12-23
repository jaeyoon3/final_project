import test from 'node:test'
import assert from 'node:assert/strict'
import {activitySummary, calendar, compatiblePeriod, monthTotals} from '../src/domain/company/calendar.js'
import {firstVisibleDay, weekdayTarget} from '../src/domain/calendar/weekdayGrid.js'

test('two mobile halves match the full year including leap days',()=>{
  for(const year of [2024,2025,2026,2012,2022]){
    const whole=calendar(year,[])
    const first=calendar(year,[],0,6), second=calendar(year,[],6)
    assert.deepEqual([...first.dates,...second.dates],whole.dates)
    assert.deepEqual([...first.weekdays,...second.weekdays],whole.weekdays)
    assert.equal(whole.dates.length,year%4===0?366:365)
    for(const block of [whole,first,second]){
      assert.equal(block.columns,Math.ceil((block.weekdays.length+block.offset)/5))
      assert.ok(block.weekdays.every((d,i)=>new Date(d).getUTCDay()===(i+block.offset)%5+1))
    }
    assert.equal(whole.months.length,12)
  }
})

test('annual counts retain all filings above the darkest level',()=>{
  const rows=Array.from({length:6},()=>({date:'2026-01-01'}))
  rows.push({date:'2025-12-31'})
  const {counts}=calendar(2026,rows)
  assert.equal(counts['2026-01-01'],6)
  assert.equal(counts['2026-01-02'],0)
  assert.equal(monthTotals(2026,rows)[0].count,6)
})

test('annual activity counts only dates inside the year, once per day, across the mobile split',()=>{
  const rows=Array.from({length:5},()=>({date:'2026-06-30'}))
  rows.push({date:'2026-07-01'},{date:'2025-07-01'},{date:''})
  const expected={receipts:6,activeDays:2}
  assert.deepEqual(activitySummary([calendar(2026,rows)]),expected)
  assert.deepEqual(activitySummary([calendar(2026,rows,0,6),calendar(2026,rows,6)]),expected)
  assert.deepEqual(activitySummary([calendar(2024,rows)]),{receipts:0,activeDays:0})
})

test('a Saturday January 1 and a weekend month start focus the first visible Monday',()=>{
  const grid=calendar(2022,[])
  assert.equal(grid.offset,0)
  assert.equal(grid.weekdays[0],'2022-01-03')
  assert.equal(grid.months[0].column,1)
  assert.equal(firstVisibleDay(grid.weekdays,''),'2022-01-03')
  assert.equal(firstVisibleDay(grid.weekdays,'2022-05'),'2022-05-02')
  assert.equal(firstVisibleDay(grid.weekdays,'2022-05-01'),'2022-05-02')
  assert.equal(grid.months[4].column,grid.weekdays.indexOf('2022-05-02')/5+1)
})

test('weekday keyboard navigation respects Monday and Friday and crosses the mobile split',()=>{
  const grid=calendar(2026,[])
  const move=(date,key)=>grid.weekdays[weekdayTarget(grid,date,key)]
  assert.equal(move('2026-06-30','ArrowRight'),'2026-07-07')
  assert.equal(move('2026-07-01','ArrowUp'),'2026-06-30')
  assert.equal(move('2026-07-01','ArrowLeft'),'2026-06-24')
  assert.equal(move('2026-07-03','ArrowDown'),'2026-07-03')
  assert.equal(move('2026-07-06','ArrowUp'),'2026-07-06')
  assert.equal(move('2026-07-06','Home'),'2026-01-01')
  assert.equal(move('2026-07-06','End'),'2026-12-31')
  assert.equal(move('2026-07-06','Tab'),undefined)
  assert.equal(move(undefined,'ArrowRight'),undefined)
})

test('type selection keeps matching dates and months but clears incompatible periods',()=>{
  const rows=[{date:'2026-05-15',type:'정기보고서'},{date:'2026-05-16',type:'지분공시'}]
  assert.equal(compatiblePeriod(rows,'2026-05-15','정기보고서'),'2026-05-15')
  assert.equal(compatiblePeriod(rows,'2026-05','정기보고서'),'2026-05')
  assert.equal(compatiblePeriod(rows,'2026-05-16','정기보고서'),'')
  assert.equal(compatiblePeriod(rows,'2026-05-16',''),'2026-05-16')
})
