import assert from 'node:assert/strict'
import test from 'node:test'
import { applicationLibrary } from '../src/api/applicationLibrary.js'

function setup(t, status) {
  const { signal } = new AbortController()
  const library = applicationLibrary((work, supplied) => {
    assert.equal(supplied, signal)
    return work('test-session')
  })
  const fetch = t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(options.signal, signal)
    assert.equal(options.method, 'DELETE')
    assert.equal(options.headers.Authorization, 'Bearer test-session')
    assert.equal(options.credentials, 'omit')
    assert.equal(options.mode, 'same-origin')
    assert.equal(options.body, undefined)
    return new Response(null, { status })
  })
  return { library, signal, fetch }
}

test('deleting a single guide and deleting an entire application target separate resources', async t => {
  const { library, signal, fetch } = setup(t, 204)
  assert.equal(await library.deleteGuide(301, signal), undefined)
  assert.equal(await library.deleteApplication(31, signal), undefined)
  assert.deepEqual(fetch.mock.calls.map(call => call.arguments[0]), [
    '/api/v1/guides/301', '/api/v1/applications/31',
  ])
})

test('application and guide deletion reject invalid IDs before contacting the server', t => {
  const { library, signal, fetch } = setup(t, 204)
  for (const id of [null, undefined, 0, -1, 1.5, '31', '31/other', Number.MAX_SAFE_INTEGER + 1]) {
    assert.throws(() => library.deleteApplication(id, signal), TypeError)
    assert.throws(() => library.deleteGuide(id, signal), TypeError)
  }
  assert.equal(fetch.mock.callCount(), 0)
})

test('delete rejects unexpected success codes and preserves auth, missing and server error statuses', async t => {
  for (const status of [200, 401, 404, 503]) {
    const { library, signal, fetch } = setup(t, status)
    await assert.rejects(library.deleteApplication(31, signal), { status })
    await assert.rejects(library.deleteGuide(301, signal), { status })
    assert.equal(fetch.mock.callCount(), 2)
    fetch.mock.restore()
  }
})
