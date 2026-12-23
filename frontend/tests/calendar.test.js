import test from 'node:test'
import assert from 'node:assert/strict'
import {activitySummary, calendar, compatiblePeriod, monthTotals} from '../src/domain/company/calendar.js'

test('two mobile halves match the full year including leap days',()=>{
  for(const year of [2024,2025,2026,2012]){
    const whole=calendar(year,[])
    const halves=[...calendar(year,[],0,6).days,...calendar(year,[],6).days]
    assert.deepEqual(halves.filter(Boolean),whole.days.filter(Boolean))
    assert.equal(whole.days.filter(Boolean).length,year%4===0?366:365)
    assert.equal(whole.days.length,whole.columns*7)
    assert.equal(whole.months.length,12)
  }
})

test('activity intensity caps at four but counts all filings',()=>{
  const rows=Array.from({length:6},()=>({date:'2026-01-01'}))
  rows.push({date:'2025-12-31'})
  const days=calendar(2026,rows).days
  assert.deepEqual(days[3],{date:'2026-01-01',level:4,count:6})
  assert.equal(days[4].count,0)
  assert.equal(monthTotals(2026,rows)[0].count,6)
})

test('annual activity counts only displayed dates, once per day, across the mobile split',()=>{
  const rows=Array.from({length:5},()=>({date:'2026-06-30'}))
  rows.push({date:'2026-07-01'},{date:'2025-07-01'},{date:''})
  const expected={receipts:6,activeDays:2}
  assert.deepEqual(activitySummary([calendar(2026,rows)]),expected)
  assert.deepEqual(activitySummary([calendar(2026,rows,0,6),calendar(2026,rows,6)]),expected)
  assert.deepEqual(activitySummary([calendar(2024,rows)]),{receipts:0,activeDays:0})
})

test('type selection keeps matching dates and months but clears incompatible periods',()=>{
  const rows=[{date:'2026-05-15',type:'정기보고서'},{date:'2026-05-16',type:'지분공시'}]
  assert.equal(compatiblePeriod(rows,'2026-05-15','정기보고서'),'2026-05-15')
  assert.equal(compatiblePeriod(rows,'2026-05','정기보고서'),'2026-05')
  assert.equal(compatiblePeriod(rows,'2026-05-16','정기보고서'),'')
  assert.equal(compatiblePeriod(rows,'2026-05-16',''),'2026-05-16')
})
