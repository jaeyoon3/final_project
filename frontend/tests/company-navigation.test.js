import assert from 'node:assert/strict'
import test from 'node:test'
import { companyIdFromPath, companyParent } from '../src/router/companyNavigation.js'

test('the same company keeps its originating tab regardless of changes to the star', () => {
  assert.deepEqual(companyParent('#/explore',true),{tab:'#/explore',label:'기업 탐색'})
  assert.deepEqual(companyParent('#/favorites',true),{tab:'#/favorites',label:'관심 기업'})
  assert.equal(companyParent('#/favorites',false,true).tab,'#/favorites')
  assert.equal(companyParent('#/explore',false).tab,'#/explore')
})

test('saved analysis and profile return to their own section, with a public fallback after logout', () => {
  for(const from of ['#/guides','#/guides/8/11','#/profile','#/favorites']){
    assert.equal(companyParent(from,true).tab,from.startsWith('#/guides')?'#/guides':from)
    assert.equal(companyParent(from,false).tab,'#/explore')
  }
  assert.equal(companyParent('',true).label,'홈')
  for(const from of [null,'#/guides/1/no','#/unknown'])assert.equal(companyParent(from,true).tab,'#/explore')
})

test('detail paths accept one positive numeric id or a sample id, not other member paths',()=>{
  assert.equal(companyIdFromPath('#/companies/1001'),1001)
  assert.equal(companyIdFromPath('#/companies/demo-2'),'demo-2')
  for(const path of ['#/favorites','#/guides/1/6','#/companies/0','#/companies/9007199254740992','#/companies/2/3'])
    assert.equal(companyIdFromPath(path),null)
})
