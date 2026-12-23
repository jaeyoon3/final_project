import test from 'node:test'
import assert from 'node:assert/strict'
import {addedFilings, verifiedChanges, applicationTime} from '../src/domain/company/updates.js'
test('application and guide timestamps use Seoul time even across a UTC day boundary',()=>{
  assert.equal(applicationTime('2026-12-21T08:57:02'),'2026.12.21 17:57')
  assert.equal(applicationTime('2026-12-21T15:03:00Z'),'2026.12.22 00:03')
  assert.equal(applicationTime('2026-12-22T00:03:00+09:00'),'2026.12.22 00:03')
  assert.equal(applicationTime(null),'')
})
const one={rceptNo:'20261201000001',sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261201000001'}
const two={rceptNo:'20261001000001',sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261001000001'}
const snap=disclosures=>({year:2026,disclosures})
test('receipt comparison avoids old, duplicate, first-load and cross-year results',()=>{
  assert.equal(addedFilings(null,snap([one])),null)
  assert.equal(addedFilings({year:2025},snap([one])),null)
  assert.deepEqual(addedFilings(snap([two]),snap([two])),[])
  assert.deepEqual(addedFilings(snap([two]),snap([one,two,one])).map(r=>r.id),[one.rceptNo])
})
test('trend must cite both selected filings, two different quotes and trusted links',()=>{
  const response={status:'CHANGED',current:one,previous:two,issues:[{topic:'기업 수',description:'3개 → 5개',previousQuote:'3개사',currentQuote:'5개사'}]}
  const reports=[{id:one.rceptNo},{id:two.rceptNo}]
  assert.equal(verifiedChanges(response,reports).length,1)
  assert.deepEqual(verifiedChanges(response,reports.toReversed()),[])
  assert.deepEqual(verifiedChanges({...response,current:{...one,sourceUrl:'https://example.com/'}},reports),[])
  assert.deepEqual(verifiedChanges({...response,issues:[{...response.issues[0],currentQuote:''}]},reports),[])
})
