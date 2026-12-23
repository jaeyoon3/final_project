import test from 'node:test'
import assert from 'node:assert/strict'
import {writingRows} from '../src/domain/guide/writing.js'
const paper={documentId:4,pages:['중복 요청을 검출했습니다.','잠금 검사']}
const reference={validationStatus:'PDF_TEXT_MATCHED',type:'DOCUMENT',id:'D1',quote:'중복 요청을 검출했습니다.',page:1,documentId:4}
const entry={kind:'COVER_LETTER',experienceRef:'E1',documentCitationId:'D1',reason:'역할 강조',suggestion:'중복 요청을 검출했습니다.'}
const guide={applicationInput:{selectedDocumentId:4},recommendedExperiences:[{id:'E1',evidence:[reference]}],writingSuggestions:[entry,{...entry,kind:'RESUME'}]}
test('cover letter and resume revisions link to the exact cited PDF page',()=>{
  const rows=writingRows(guide,paper)
  assert.deepEqual(rows.map(row=>row.label),['자기소개서','이력서'])
  assert.ok(rows.every(row=>row.verified && row.evidence===reference))
})
test('a different document or page never receives a verified badge',()=>{
  for(const doc of [{...paper,documentId:5},{...paper,pages:paper.pages.slice().reverse()}])
    assert.ok(writingRows(guide,doc).every(row=>!row.verified))
})
test('missing or unrelated evidence cannot become advice in an older saved guide',()=>{
  for(const item of [{kind:'OTHER'},{experienceRef:'E2'},{documentCitationId:'P1'},{suggestion:' '}])
    assert.deepEqual(writingRows({...guide,writingSuggestions:[{...entry,...item}]},paper),[])
  assert.deepEqual(writingRows({...guide,writingSuggestions:undefined},paper),[])
})
