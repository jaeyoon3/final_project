import assert from 'node:assert/strict'
import test from 'node:test'
import { findExistingPdf, loadStoredPdfs } from '../src/applicationFiles.js'

const rows = [
  { documentId:7, fileName:'포트폴리오.pdf' },
  { documentId:9, fileName:'자기소개서.pdf' },
]
const signal = () => new AbortController().signal

test('a matching filename reuses only the server PDF with the same bytes', async () => {
  const calls = []
  const library = { async readDocument(id) {
    calls.push(id)
    return new Blob([id === 7 ? 'old' : 'new'])
  } }
  const file = new File(['new'], rows[0].fileName)
  assert.equal(await findExistingPdf(file,rows,library,signal()),null)
  assert.deepEqual(calls,[7])
  const copy = { documentId:12, fileName:rows[0].fileName }
  assert.equal(await findExistingPdf(file,[...rows,copy],library,signal()),copy)
  assert.deepEqual(calls,[7,7,12])
})

test('restoring documents reads existing originals by ID and preserves the document and page order', async () => {
  const library = { async readDocument(id) { return new Blob([String(id)]) } }
  const loaded = await loadStoredPdfs(rows,library,signal(),async file => [file.name,await file.text()])
  assert.deepEqual(loaded,rows.map(doc => ({...doc,pages:[doc.fileName,String(doc.documentId)]})))
})

test('invalid restoration requests cannot fetch a duplicate or more than three documents', async () => {
  const library = { readDocument:() => assert.fail('unexpected read') }
  for (const invalid of [[],[rows[0],rows[0]], [...rows,{documentId:10},{documentId:11}]]) {
    await assert.rejects(loadStoredPdfs(invalid,library,signal(),() => []),/1~3개/)
  }
})

test('a missing document fails the entire restoration without changing the source metadata', async () => {
  const library = { async readDocument(id) {
    if (id === 9) throw new Error('not found')
    return new Blob(['PDF'])
  } }
  const initial = structuredClone(rows)
  await assert.rejects(loadStoredPdfs(rows,library,signal(),async () => ['text']),/not found/)
  assert.deepEqual(rows,initial)
})

test('an account change while a download finishes prevents PDF parsing and further requests', async () => {
  const controller = new AbortController()
  const requests = []
  const library = { async readDocument(id) {
    requests.push(id)
    controller.abort()
    return new Blob(['PDF'])
  } }
  await assert.rejects(loadStoredPdfs(rows,library,controller.signal,() => assert.fail('unexpected parse')),
    {name:'AbortError'})
  assert.deepEqual(requests,[7])
})
