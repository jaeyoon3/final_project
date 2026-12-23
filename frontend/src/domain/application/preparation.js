import {fromApi} from '../company/filings.js'
import {recommend} from '../documents/portfolio.js'

export function savedReferences(disclosures=[]){
  return fromApi({disclosures:disclosures.map(d=>({...d,
    sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+d.rceptNo,
  }))})
}

export function preparationInput(companyId,role,posting,documents,evidence,options){
  const byId=new Map(options.map(row=>[row.id,row]))
  const disclosures=evidence.ids.map(receipt=>{
    const row=byId.get(receipt)
    if(!row||!/^\d{14}$/.test(receipt)||!row.date||!row.title)
      throw new Error('선택한 공시의 접수번호와 날짜를 확인할 수 없어요. 공시를 다시 선택해 주세요.')
    return {rceptNo:receipt,publishedOn:row.date,title:row.title.trim().slice(0,300)}
  })
  return {companyId,roleName:role.trim(),postingText:posting.trim()||null,
    documentIds:documents.map(d=>d.documentId),disclosures,
    keywords:[...evidence.keywords],recentIssues:[...evidence.recentIssues]}
}

// Compare pages across files, then restore the selected file's own page number.
export function practiceGuide(documents,role,posting,references,evidence,angle){
  const pages=documents.flatMap(doc=>doc.pages)
  const topics=references.map(r=>[r.title,r.body].filter(Boolean).join(' ').slice(0,1600))
  const guide=recommend(pages,role,posting,[angle?.item.currentQuote,...topics].filter(Boolean).join(' '),
    [angle?.words,...evidence.keywords,...evidence.recentIssues].filter(Boolean).join(' '))
  if(!guide)return null
  let page=guide.page
  for(const document of documents){
    if(page<=document.pages.length)return {...guide,page,fileName:document.fileName,
      original:document.pages[page-1], reason:guide.reason.replace(/^PDF \d+쪽/, 'PDF '+page+'쪽')}
    page-=document.pages.length
  }
  return null
}
