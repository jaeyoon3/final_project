import assert from 'node:assert/strict'
import test from 'node:test'
import {verifiedWider, recentInterests} from '../src/domain/company/updates.js'
const doc=(no,publishedOn)=>({rceptNo:no,publishedOn,sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+no})
const a=doc('20261116001319','2026-11-16'), b=doc('20260814002448','2026-08-14'), c=doc('20260515001191','2026-05-15')
const reports=[a,b,c].map(d=>({id:d.rceptNo}))
const h={topic:'클라우드',section:'연구 주제',description:'문구 변경',previousQuote:'클라우드',currentQuote:'클라우드 플랫폼',tags:['클라우드']}
const response={current:a,previous:b,wider:{current:a,previous:c,highlights:[h],issues:[]},interests:[{topic:'클라우드',section:'사업의 개요',quote:'클라우드 플랫폼을 운영합니다.'}]}

test('wider compares the newest and third verified receipts and retains both source links',()=>{
  assert.deepEqual(verifiedWider(response,reports),response.wider)
  for(const previous of [a,b,{...c,sourceUrl:b.sourceUrl},doc('20260415001191','2026-04-15')]){
    assert.equal(verifiedWider({...response,wider:{...response.wider,previous}},reports),null)
  }
  assert.equal(verifiedWider({...response,wider:{...response.wider,current:b}},reports),null)
})

test('a wider comparison can cross December but may not reuse a previous period as current',()=>{
  const current=doc('20260316000832','2026-03-16')
  const previous=doc('20251114000003','2025-11-14')
  const wide={...response.wider,current,previous:doc('20250813000003','2025-08-13')}
  assert.deepEqual(verifiedWider({current,previous,wider:wide},[{id:current.rceptNo}]),wide)
})

test('current interests cannot be sourced from another receipt, fabricated URL or empty quote',()=>{
  assert.deepEqual(recentInterests(response,reports),response.interests)
  assert.deepEqual(recentInterests({...response,current:b},reports),[])
  assert.deepEqual(recentInterests({...response,current:{...a,sourceUrl:'https://example.org/'}},reports),[])
  assert.deepEqual(recentInterests({...response,interests:[{...response.interests[0],quote:''}]},reports),[])
})
