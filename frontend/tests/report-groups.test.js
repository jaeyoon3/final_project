import assert from 'node:assert/strict'
import test from 'node:test'
import {reportGroups} from '../src/domain/company/updates.js'

test('new and omitted language stays visible alongside metrics',()=>{
  const current=[{kind:'CHANGED'},{kind:'ADDED'},{kind:'REMOVED'},{kind:'ADDED'}]
  const metrics=[{topic:'종속기업'}]
  const g=reportGroups(current,metrics,[])
  assert.deepEqual(g.ADDED,[current[1],current[3]])
  assert.deepEqual(g.REMOVED,[current[2]])
  assert.deepEqual(g.NUMBER,metrics)
  assert.deepEqual(g.ALL,[...current,...metrics])
})

test('supplemental changes are attributed to their own pair and excluded from current-period filters',()=>{
  const earlier=[{kind:'ADDED'},{kind:'REMOVED'}]
  const g=reportGroups([{kind:'ADDED'}],[{},{}],earlier)
  assert.equal(g.ADDED.length,1)
  assert.equal(g.REMOVED.length,0)
  assert.deepEqual(g.EARLIER,earlier)
  assert.equal(g.ALL.length+g.EARLIER.length,5)
})
