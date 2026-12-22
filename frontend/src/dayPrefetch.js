// The server includes up to three rows of the next page in the current response.
// Only visited pages are cached in full. No speculative page request is needed.
export function createDayPrefetch(now=Date.now) {
  const pages=new Map()
  let expiresAt=0

  function clear() {
    pages.clear()
    expiresAt=0
  }

  function remember(view) {
    if(view?.source!=='api' || !view.rows.length){clear();return}
    const previous=pages.values().next().value
    if(!previous || now()>=expiresAt || previous.date!==view.date ||
       previous.count!==view.count || previous.version!==view.version){
      clear()
      expiresAt=now()+60_000
    }
    pages.delete(view.page)
    pages.set(view.page,view)
    if(pages.size>3)pages.delete(pages.keys().next().value)
  }

  function take(current,page) {
    if(!current || now()>=expiresAt || pages.get(current.page)!==current){
      clear()
      return null
    }
    const visited=pages.get(page)
    if(visited)return visited
    const previous=pages.get(page-1)
    if(!previous?.ahead?.length)return null
    const {date,count,version,ahead:rows}=previous
    const remaining=count-(page-1)*10
    return {date,page,count,version,rows,source:'api',stamp:'',all:null,
      partial:remaining>rows.length, ahead:[]}
  }

  return {remember,take,clear}
}
