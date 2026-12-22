import {parsePage,validateFilings} from './jobcho.js'

// Rows, selected page and source move together. Failed requests never advance the pager.
export function dayView(date,rows=[],source='api',stamp='') {
  return {date, rows, page:1, count:rows.length, source, stamp, all:rows}
}

export function localPage(view,page) {
  if(!Number.isInteger(page) || page<1 || (page>1 && (page-1)*10>=view.all.length)) {
    throw new Error('확인할 수 없는 페이지입니다.')
  }
  return {...view,page,rows:view.all.slice((page-1)*10,page*10)}
}

export function portalDay(data,date) {
  if(data?.source!=='DART_RECENT'|| !Number.isFinite(Date.parse(data.checkedAt)) ||
     data.date!==date || !Array.isArray(data.filings) || !data.filings.length ||
     data.count!==data.filings.length || !Number.isSafeInteger(data.originalCount) ||
     data.originalCount<data.count || new Set(data.filings.map(r=>r.rceptNo)).size!==data.count) {
    throw new Error('공개 목록의 기준일 또는 건수가 다릅니다.')
  }
  const view=dayView(date,data.filings,'portal',data.checkedAt)
  for(let page=1;page<=Math.ceil(data.count/10);page++){
    parsePage({date,page,count:data.count,filings:localPage(view,page).rows},date,page)
  }
  return localPage(view,1)
}

export function officialDay(data,date) {
  if(data?.source!=='OPENDART_DAY')throw new Error('저장 목록의 출처가 다릅니다.')
  return {...portalDay({...data,source:'DART_RECENT',originalCount:data.count},date),source:'saved'}
}

export function matchesPage(archive,current) {
  if(!current)return true
  if(archive.count!==current.count || archive.date!==current.date)return false
  const previous=localPage(archive,current.page)
  return previous.rows.length===current.rows.length &&
    previous.rows.every((row,i)=>row.rceptNo===current.rows[i].rceptNo)
}

function nextFilings(data,rows) {
  const size=Math.min(3,data.count-data.page*10)
  if(size<=0 || !data.version || !Array.isArray(data.preview) || data.preview.length!==size)return []
  try {
    validateFilings([...rows,...data.preview])
    return data.preview
  } catch {
    // A bad preview must not hide a valid current page.
    return []
  }
}

export async function readDay({date,page,signal,current,getDay,backup,prefix}) {
  try {
    const data=await getDay(date,page,signal,prefix?.version)
    if(signal.aborted)return null
    const version=typeof data.version==='string'?data.version:''
    const skipped=data.skipped??0
    if(skipped && (skipped!==3 || !version || prefix?.version!==version ||
        prefix.date!==date || prefix.page!==page || prefix.count!==data.count ||
        prefix.rows.length!==skipped || !Array.isArray(data.filings)))return null
    const rows=parsePage(skipped?{...data,filings:[...prefix.rows,...data.filings]}:data,date,page)
    const replaced=version && current?.version && current.version!==version && !skipped
    if(page>1 && current && current.count!==data.count && !replaced)return null
    return {date,rows,page,count:data.count,source:'api',stamp:'',all:null,
      version,ahead:nextFilings(data,rows)}
  } catch {
    if(signal.aborted || current?.rows.length || page!==1 || !backup) return null
    const saved=await backup(date)
    return signal.aborted?null:saved
  }
}
