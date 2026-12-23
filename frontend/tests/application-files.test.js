import assert from 'node:assert/strict'
import test from 'node:test'
import { findExistingPdf, loadStoredPdfs } from '../src/domain/application/applicationFiles.js'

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

test('the picker reads only newly added PDFs, preserving draft order and picking up renamed originals', async () => {
  const current = [{ ...rows[0], pages:['preserved'] }]
  const renamed = { ...rows[0], fileName:'수정된 이름.pdf' }
  const draft = [rows[1],renamed,{documentId:11,fileName:renamed.fileName}]
  const calls = []
  const library = { async readDocument(id) { calls.push(id); return new Blob([String(id)]) } }
  const result = await loadStoredPdfs(draft,library,signal(),async file => [await file.text()],current)
  assert.deepEqual(calls,[9,11])
  assert.deepEqual(result,[
    { ...rows[1],pages:['9'] },
    { ...renamed,pages:['preserved'] },
    { ...draft[2],pages:['11'] },
  ])
  assert.equal(current[0].fileName,rows[0].fileName)
})

test('a failed last PDF cannot replace the documents already attached to the application', async () => {
  const current = [{ ...rows[0],pages:['unchanged'] }]
  const previous = structuredClone(current)
  const draft = [...rows,{documentId:14,fileName:'추가.pdf'}]
  const library = { async readDocument(id) {
    if (id === 14) throw new Error('unavailable')
    return new Blob(['new'])
  } }
  await assert.rejects(loadStoredPdfs(draft,library,signal(),async () => ['parsed'],current),/unavailable/)
  assert.deepEqual(current,previous)
})

test('closing the picker while parsing a PDF stops the pending selection', async () => {
  const controller = new AbortController()
  const library = { async readDocument() { return new Blob(['text']) } }
  await assert.rejects(loadStoredPdfs(rows,library,controller.signal,async () => {
    controller.abort()
    return ['unused']
  },[{...rows[0],pages:['preserved']}]), { name:'AbortError' })
})
