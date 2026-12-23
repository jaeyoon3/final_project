import {verifyPage} from './savedGuide.js'

const labels = {COVER_LETTER:'자기소개서',RESUME:'이력서'}

// A recommendation can only cite the selected PDF within the referenced experience.
export function writingRows(guide, document) {
  const entries=[]
  for (const suggestion of guide.writingSuggestions || []) {
    const {kind,experienceRef,documentCitationId,reason}=suggestion
    const label=labels[kind]
    if (typeof label!=='string'|| !suggestion.suggestion?.trim() || !reason?.trim())continue
    const experience=guide.recommendedExperiences.find(e=>e.id===experienceRef)
    const evidence=experience?.evidence?.find(e=>e.type==='DOCUMENT'&&e.id===documentCitationId
      && e.documentId===guide.applicationInput.selectedDocumentId)
    if(!evidence?.quote || !Number.isInteger(evidence.page) || evidence.page<1)continue
    const verified=evidence.validationStatus==='PDF_TEXT_MATCHED' && evidence.documentId===document.documentId && verifyPage(document.pages,evidence)
    entries.push({label,kind,experienceRef,evidence,verified,suggestion:suggestion.suggestion,reason})
  }
  return entries
}
