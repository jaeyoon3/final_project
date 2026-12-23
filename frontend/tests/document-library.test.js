import assert from 'node:assert/strict'
import test from 'node:test'
import { applicationLibrary } from '../src/api/applicationLibrary.js'

const doc = { documentId: 7, fileName: '포트폴리오.pdf' }

function setup(t, respond) {
  const controller = new AbortController()
  const { signal } = controller
  const library = applicationLibrary((work, supplied) => {
    assert.equal(supplied, signal)
    return work('test-session')
  })
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(options.signal, signal)
    assert.equal(options.headers.Authorization, 'Bearer test-session')
    assert.equal(options.credentials, 'omit')
    assert.equal(options.cache, 'no-store')
    return respond(url, options)
  })
  return { library, signal, controller }
}

test('the library exposes usage and date, supports older lists and discards private storage fields', async t => {
  const listed = { ...doc, applicationCount: 2, createdAt: '2026-12-22T09:30:00' }
  const { library, signal } = setup(t, (url, { method }) => {
    assert.equal(url, '/api/documents')
    assert.equal(method, 'GET')
    return Response.json([
      { ...listed, userId: 1, filePath: 'internal.pdf' },
      { ...doc, documentId: 8 },
      { ...doc, documentId: 9, applicationCount: 0 },
    ])
  })
  const [current, legacy, unused] = await library.listDocuments(signal)
  assert.deepEqual(current, listed)
  assert.equal(legacy.documentId, 8)
  assert.equal(legacy.fileName, doc.fileName)
  assert.ok(legacy.applicationCount == null && legacy.createdAt == null)
  assert.equal(unused.applicationCount, 0)
})

test('rename sends only the new name and delete accepts an empty 204 response', async t => {
  const fileName = '백엔드 지원.pdf'
  const calls = []
  const { library, signal } = setup(t, (url, { method, headers, body }) => {
    assert.equal(url, '/api/documents/7')
    calls.push(method)
    if (method === 'PATCH') {
      assert.equal(headers['Content-Type'], 'application/json')
      assert.deepEqual(JSON.parse(body), { fileName })
      return Response.json({ ...doc, fileName })
    }
    assert.equal(body, undefined)
    return new Response(null, { status: 204 })
  })
  const renamed = await library.renameDocument(7, fileName, signal)
  assert.equal(renamed.documentId, 7)
  assert.equal(renamed.fileName, fileName)
  await library.deleteDocument(7, signal)
  assert.deepEqual(calls, ['PATCH', 'DELETE'])
})

test('linked documents and unavailable documents retain their distinct error statuses', async t => {
  const { library, signal } = setup(t, url => new Response(null, { status: url.endsWith('/7') ? 409 : 404 }))
  await assert.rejects(library.deleteDocument(7, signal), { status: 409 })
  await assert.rejects(library.deleteDocument(8, signal), { status: 404 })
  await assert.rejects(library.renameDocument(8, doc.fileName, signal), { status: 404 })
})

test('a mismatched rename response cannot replace another document', async t => {
  const { library, signal } = setup(t, () => Response.json({ ...doc, documentId: 8 }))
  await assert.rejects(library.renameDocument(7, doc.fileName, signal), { status: 502 })
})

test('invalid document IDs never reach the server', async t => {
  const { library, signal } = setup(t, () => assert.fail('unexpected request'))
  const invalid = { name: 'TypeError', message: /항목 번호/ }
  for (const id of [0, -1, 1.5, '7', Number.MAX_SAFE_INTEGER + 1]) {
    await assert.rejects(async () => library.renameDocument(id, doc.fileName, signal), invalid)
    await assert.rejects(async () => library.deleteDocument(id, signal), invalid)
  }
  assert.equal(fetch.mock.callCount(), 0)
})

test('upload and download use the same authenticated document and preserve the original bytes', async t => {
  const file = new File(['%PDF-test'], doc.fileName, { type: 'application/pdf' })
  const { library, signal } = setup(t, async (url, { method, headers, body }) => {
    if (method === 'POST') {
      assert.equal(url, '/api/documents')
      assert.deepEqual([...body.keys()], ['file'])
      assert.equal(body.get('file').name, file.name)
      assert.equal(await body.get('file').text(), await file.text())
      return Response.json(doc, { status: 201 })
    }
    assert.equal(method, 'GET')
    assert.equal(url, '/api/documents/7/content')
    assert.equal(headers.Accept, 'application/pdf')
    return new Response(file)
  })
  const saved = await library.uploadDocument(file, signal)
  const blob = await library.readDocument(saved.documentId, signal)
  assert.equal(blob.type, 'application/pdf')
  assert.deepEqual(await blob.arrayBuffer(), await file.arrayBuffer())
})

test('leaving the document list cancels an in-flight read', async t => {
  const { library, signal, controller } = setup(t, (_, { signal }) => new Promise((resolve, reject) => {
    signal.addEventListener('abort', () => reject(signal.reason), { once: true })
  }))
  const pending = library.listDocuments(signal)
  controller.abort()
  await assert.rejects(pending, { name: 'AbortError' })
})
