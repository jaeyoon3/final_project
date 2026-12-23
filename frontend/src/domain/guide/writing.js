import {verifyPage} from './savedGuide.js'
import {guideContext} from './guideContext.js'

const labels = {COVER_LETTER:'자기소개서',RESUME:'이력서'}

// A recommendation can only cite the selected PDF within the referenced experience.
export function writingRows(guide, document) {
  const entries=[]
  for (const suggestion of guide.writingSuggestions || []) {
    const {kind,experienceRef,documentCitationId,reason}=suggestion
    const label=labels[kind]
    if (typeof label!=='string'|| !suggestion.suggestion?.trim() || !reason?.trim())continue
    const context=guideContext(guide,suggestion)
    const evidence=context.experience?.evidence?.find(e=>e.type==='DOCUMENT'&&e.id===documentCitationId
      && e.documentId===guide.applicationInput.selectedDocumentId)
    if(!evidence?.quote || !Number.isInteger(evidence.page) || evidence.page<1)continue
    const verified=evidence.validationStatus==='PDF_TEXT_MATCHED' && evidence.documentId===document.documentId && verifyPage(document.pages,evidence)
    const {companyIssueRef,focus,nextStep}=suggestion
    entries.push({label,kind,experienceRef,companyIssueRef,context,evidence,verified,
      suggestion:suggestion.suggestion,reason,focus,nextStep})
  }
  return entries
}
