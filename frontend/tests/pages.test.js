import assert from 'node:assert/strict'
import test from 'node:test'

test('a Pages deployment has fictional companies, sample calendars and no backend access', async t => {
  globalThis.location = { protocol: 'https:', hostname: 'example.github.io' }
  t.after(() => { delete globalThis.location })
  const network = t.mock.method(globalThis, 'fetch', () => assert.fail('Unexpected backend call'))
  const { samples, sampleFilings } = await import('../fixtures/catalog.js')
  const { getCompany, refreshCompany, searchCompanies } = await import('../src/api/api.js')
  const { canAuthenticate } = await import('../src/api/account.js')
  assert.equal(canAuthenticate(), false)
  assert.equal(samples.length, 6)
  assert.equal(new Set(samples.map(item => item.companyId)).size, 6)
  for (const company of samples) {
    assert.match(company.code, /^D\d{3}$/)
    assert.match(company.companyId, /^demo-\d$/)
    const reports = sampleFilings(company, 2026).filter(row => row.type === '정기보고서')
    assert.equal(reports.length, 4)
    assert.ok(reports.every(row => row.body.includes(company.name) && row.link === null))
  }
  assert.ok(sampleFilings(samples[0], 2026).length >= 200)
  await assert.rejects(searchCompanies('전자'), /샘플 데이터/)
  await assert.rejects(getCompany(1), /샘플 데이터/)
  await assert.rejects(refreshCompany(1), /샘플 데이터/)
  assert.equal(network.mock.callCount(), 0)
})
