// The session owns the bearer. No arbitrary URL, account ID or PDF path is accepted here.
function id(value) {
  if (!Number.isSafeInteger(value) || value < 1) throw new TypeError('항목 번호를 확인해 주세요.')
  return value
}
function statusError(status) {
  const messages = {
    400: '입력 내용이나 PDF 형식을 확인해 주세요.',
    401: '로그인 시간이 지났습니다. 다시 로그인해 주세요.',
    404: '현재 로그인한 계정에서 이 자료를 찾을 수 없어요. 저장한 계정과 지원 목록을 확인해 주세요.',
    409: '다른 화면에서 수정된 지원입니다. 저장된 지원을 다시 불러와 주세요.',
    413: '10MB 이하의 PDF만 저장할 수 있어요.',
    422: '지원 직무, 공고 본문, 선택한 PDF를 확인해 주세요.',
  }
  return Object.assign(new Error(messages[status] || '서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.'),{status})
}

function validDocument(row){
  id(row?.documentId)
  if(typeof row.fileName!=='string'||!row.fileName.trim()) throw statusError(502)
  return {documentId:row.documentId,fileName:row.fileName}
}

export function applicationLibrary(withSession) {
  const request=(path,signal,{method='GET',payload,upload,pdf=false,status=200}={})=>withSession(async token=>{
    const headers={Authorization:'Bearer '+token,Accept:pdf?'application/pdf':'application/json'}
    let body
    if(upload){
      body=new FormData()
      body.append('file',upload,upload.name)
    }else if(payload){
      headers['Content-Type']='application/json'
      body=JSON.stringify(payload)
    }
    const response=await fetch('/api/'+path,{method,headers,signal,body,credentials:'omit',mode:'same-origin',
      cache:'no-store',redirect:'error'})
    if(response.status!==status){
      const err=statusError(response.status)
      if(path.startsWith('documents/')){
        if(response.status===409)err.message='지원 이력에 연결된 문서는 삭제할 수 없어요.'
        if(response.status===404)err.message='문서를 찾지 못했어요. 목록을 새로고침해 주세요.'
        if(response.status===400 && method==='PATCH')err.message='사용할 수 없는 파일 이름이에요. 다른 이름으로 시도해 주세요.'
      }
      if(path.endsWith('/guides/from-saved')){
        const code=await response.json().then(data=>data.code).catch(()=>null)
        const messages={
          ERR_AI_INVALID_RESULT:'AI 답변에서 근거를 확인하지 못해 결과를 저장하지 않았어요.',
          ERR_AI_UNAVAILABLE:'AI 서비스에 연결하지 못했어요. 지원 정보는 저장됐습니다.',
          ERR_DOCUMENT_UNREADABLE:'서버에서 분석할 PDF를 읽을 수 없어요. 다른 파일을 선택해 주세요.',
          ERR_DB_UNAVAILABLE:'결과 저장을 확인하지 못했어요. 내 지원을 다시 열어 확인해 주세요.',
        }
        err.message=messages[code] || (response.status===404?'분석 서비스 또는 선택한 자료를 찾을 수 없어요.':err.message)
      }
      throw err
    }
    if(status===204)return
    if(!pdf)return response.json()
    if(response.headers.get('content-type')?.split(';')[0].trim()!=='application/pdf')throw statusError(502)
    return response.blob()
  },signal)
  return Object.freeze({
    async listDocuments(signal){
      const result=await request('documents',signal)
      if(!Array.isArray(result))throw statusError(502)
      return result.map(row=>{
        const doc=validDocument(row)
        if(Number.isSafeInteger(row.applicationCount) && row.applicationCount>=0)doc.applicationCount=row.applicationCount
        if(typeof row.createdAt==='string')doc.createdAt=row.createdAt
        return doc
      })
    },
    async uploadDocument(file,signal){
      return validDocument(await request('documents',signal,{method:'POST',upload:file,status:201}))
    },
    readDocument(documentId,signal){
      return request('documents/'+id(documentId)+'/content',signal,{pdf:true})
    },
    async renameDocument(documentId,fileName,signal){
      const changed=validDocument(await request('documents/'+id(documentId),signal,{method:'PATCH',payload:{fileName}}))
      if(changed.documentId!==documentId)throw statusError(502)
      return changed
    },
    deleteDocument(documentId,signal){
      return request('documents/'+id(documentId),signal,{method:'DELETE',status:204})
    },
    async listApplications(page,signal){
      if(!Number.isSafeInteger(page)||page<0)throw new TypeError('페이지 번호를 확인해 주세요.')
      const result=await request('v1/applications?page='+page+'&size=20',signal)
      if(!Array.isArray(result.items))throw statusError(502)
      return result
    },
    readApplication(applicationId,signal){
      return request('v1/applications/'+id(applicationId),signal)
    },
    deleteApplication(applicationId,signal){
      return request('v1/applications/'+id(applicationId),signal,{method:'DELETE',status:204})
    },
    readGuide(guideId,signal){
      return request('v1/guides/'+id(guideId),signal)
    },
    deleteGuide(guideId,signal){
      return request('v1/guides/'+id(guideId),signal,{method:'DELETE',status:204})
    },
    analyzeApplication(application,documentId,signal,forceRegenerate=false){
      return request('v1/applications/'+id(application.applicationId)+'/guides/from-saved',signal,{
        method:'POST',status:201,payload:{expectedRevision:id(application.revision),documentId:id(documentId),...(forceRegenerate===true?{forceRegenerate:true}:{})},
      })
    },
    saveApplication(payload,previous,signal){
      const {roleName,postingText,documentIds,disclosures,keywords,recentIssues}=payload
      const fields={roleName,postingText,documentIds:documentIds.map(id),disclosures,keywords,recentIssues}
      if(previous) return request('v1/applications/'+id(previous.applicationId),signal,{
        method:'PATCH',payload:{...fields,expectedRevision:id(previous.revision)},
      })
      return request('v1/applications',signal,{method:'POST',status:201,payload:{...fields,companyId:id(payload.companyId)}})
    },
  })
}
