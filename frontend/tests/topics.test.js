import test from 'node:test'
import assert from 'node:assert/strict'
import {toggleTopic} from '../src/domain/company/updates.js'

test('opening another report topic preserves all previous selections',()=>{
  const expanded=new Set()
  for(const i of [0,1,2]) toggleTopic(expanded,i)
  assert.deepEqual([...expanded],[0,1,2])
  toggleTopic(expanded,1)
  assert.deepEqual([...expanded],[0,2])
  toggleTopic(expanded,1)
  assert.equal(expanded.size,3)
})
test('row zero toggles independently and other reports have separate state',()=>{
  const expanded=new Set([0]), otherReport=new Set()
  toggleTopic(expanded,1)
  toggleTopic(expanded,0)
  assert.deepEqual([...expanded],[1])
  toggleTopic(expanded,1)
  assert.equal(expanded.size,0)
  toggleTopic(expanded,2)
  assert.equal(otherReport.size,0)
})
