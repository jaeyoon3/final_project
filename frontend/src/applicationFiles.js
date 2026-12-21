// Only compare files with a matching name. A changed PDF can legitimately keep its old name.
export async function findExistingPdf(file, rows, library, signal) {
  let source
  for (const row of rows) {
    if (row.fileName.normalize('NFC') !== file.name.normalize('NFC')) continue
    signal.throwIfAborted()
    const stored = await library.readDocument(row.documentId, signal)
    signal.throwIfAborted()
    if (stored.size !== file.size) continue
    source ??= new Uint8Array(await file.arrayBuffer())
    const candidate = new Uint8Array(await stored.arrayBuffer())
    signal.throwIfAborted()
    if (source.every((byte, i) => byte === candidate[i])) return row
  }
  return null
}

// Build a complete selection first, so one missing or unreadable PDF leaves the form intact.
export async function loadStoredPdfs(rows, library, signal, extract) {
  if (!library || !Array.isArray(rows) || rows.length < 1 || rows.length > 3 ||
      new Set(rows.map(row => row.documentId)).size !== rows.length) {
    throw new Error('지원 문서는 서로 다른 PDF 1~3개를 선택해 주세요.')
  }
  const loaded = []
  for (const { documentId, fileName } of rows) {
    signal.throwIfAborted()
    const blob = await library.readDocument(documentId, signal)
    signal.throwIfAborted()
    const pages = await extract(new File([blob], fileName, { type:'application/pdf' }))
    signal.throwIfAborted()
    loaded.push({ documentId, fileName, pages })
  }
  return loaded
}
