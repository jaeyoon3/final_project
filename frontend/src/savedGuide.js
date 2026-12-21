// The owner API may return an older saved guide. Check its snapshot before display.
export function matchingGuide(guide,application,documentId) {
  return guide?.schemaVersion==='guide-response-v4' && Number.isSafeInteger(guide.guideId)
    && guide.applicationId===application.applicationId && guide.applicationInput?.applicationRevision===application.revision
    && guide.applicationInput.selectedDocumentId===documentId && guide.changeReasons?.length===0
    && guide.generation?.savedToDatabase===true && Array.isArray(guide.recommendedExperiences)
    && Array.isArray(guide.interviewQuestions) && Array.isArray(guide.companyIssues)
}
export function unchangedApplication(record,payload) {
  if(!record||!payload || payload.companyId!==record.companyId || record.roleName!==payload.roleName ||
      (record.postingText||null)!==payload.postingText)return false
  const same=(a,b)=>a.length===b.length && a.every((v,i)=>v===b[i])
  return same(record.documents.map(d=>d.documentId).sort(),payload.documentIds.slice().sort())
    && same(record.keywords||[],payload.keywords) && same(record.recentIssues||[],payload.recentIssues)
    && same((record.disclosures||[]).map(r=>r.rceptNo),payload.disclosures.map(r=>r.rceptNo))
}
export async function existingGuide(library,record,documentId,signal) {
  for(const row of record.guides||[]) {
    if(row.changeReasons?.length!==0||row.selectedDocumentId&&row.selectedDocumentId!==documentId
        ||row.applicationRevision&&row.applicationRevision!==record.revision)continue
    const guide=await library.readGuide(row.guideId,signal)
    if(guide.guideId===row.guideId && matchingGuide(guide,record,documentId)
        && /^gpt-6\.1-sol(?:-|$)/i.test(guide.generation.modelId))return guide
  }
  return null
}
export function verifyPage(pages,citation) {
  const plain=text=>text?.normalize('NFC').replace(/\s+/g,'')
  const quote=plain(citation.quote)
  return !!quote && !!plain(pages[citation.page-1])?.includes(quote)
}
