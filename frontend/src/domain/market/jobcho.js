import { originalLink } from '../../api/api.js'
export const dayMs=86400000
export const koreaToday=()=>new Date(Date.now()+9*3600000).toISOString().slice(0,10)
export const iso=(date,n)=>new Date(Date.parse(date)+n*dayMs).toISOString().slice(0,10)

export function activityCountLabel(count,busy) {
  if (count == null) return busy ? '집계 중' : '미확인'
  return count.toLocaleString('ko-KR')+'건'
}

export function jobYear(end) {
  // Keep the full range for API requests and totals. Only the grid skips weekends.
  const dates=Array.from({length:365},(_,i)=>iso(end,i-364))
  const weekdays=dates.filter(date=>{
    const day=new Date(date).getUTCDay()
    return day>=1 && day<=5
  })
  const offset=new Date(weekdays[0]).getUTCDay()-1
  const months=[]
  weekdays.forEach((date,i)=>{
    // If the first falls on a weekend, place the label over the following Monday.
    const first=date.slice(0,8)+'01'
    if(first>=dates[0] && (i===0 || weekdays[i-1]<first))
      months.push({text:Number(date.slice(5,7))+'월',column:Math.floor((offset+i)/5)+1})
  })
  return {dates,weekdays,months,offset,columns:Math.ceil((weekdays.length+offset)/5)}
}

export function parseActivity(response,end,length) {
  if(!Array.isArray(response?.days) || response.days.length!==length ||
    !Number.isFinite(Date.parse(response.checkedAt)) || response.days.some((d,i)=>d.date!==iso(end,1-length+i)
    || !Number.isSafeInteger(d.count) || d.count<0))throw new Error('집계 기간 또는 일별 건수가 일치하지 않습니다.')
  return response.days
}

export function parsePage(data,date,page) {
  if (data?.date!==date || data.page!==page || !Number.isSafeInteger(data.count) || data.count<0 ||
      !Array.isArray(data.filings) || data.filings.length!==Math.min(10,data.count-10*(page-1)))throw new Error('접수 내역을 확인할 수 없습니다.')
  return validateFilings(data.filings)
}

export function validateFilings(filings) {
  const ids=new Set()
  for (const item of filings){
    if (!/^\d{14}$/.test(item.rceptNo) || !/^\d{8}$/.test(item.corpCode) || !item.companyName?.trim() || !item.title?.trim() ||
      !originalLink({sourceUrl:item.sourceUrl})?.endsWith('='+item.rceptNo) || ids.has(item.rceptNo))throw new Error('원문을 확인할 수 없습니다.')
    ids.add(item.rceptNo)
  }
  return filings
}

export function favoriteDays(items,start,end) {
  const seen=new Set()
  const map=new Map()
  for(const {company,calendar,year} of items){
    if (year!==calendar?.year || !Array.isArray(calendar.disclosures)) throw new Error('관심 기업 기간을 확인할 수 없습니다.')
    for(const item of calendar.disclosures){
      const date=item.publishedOn
      if(date<start || date>end || seen.has(item.rceptNo))continue
      if(!date?.startsWith(year+'-') || !/^\d{14}$/.test(item.rceptNo) || !item.title?.trim() ||
        !originalLink({sourceUrl:item.sourceUrl})?.endsWith('='+item.rceptNo)) throw new Error('관심 기업 공시를 확인할 수 없습니다.')
      seen.add(item.rceptNo)
      const list=map.get(date)||[]
      list.push({...item,companyName:company.name,corpCode:company.corpCode})
      map.set(date,list)
    }
  }
  for(const list of map.values())list.sort((a,b)=>b.rceptNo.localeCompare(a.rceptNo))
  return map
}
