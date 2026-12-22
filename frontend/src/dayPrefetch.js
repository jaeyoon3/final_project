import { readDay } from './dayList.js'

// One market view, one day, at most three pages and one speculative request.
export function createDayPrefetch(getDay, now=Date.now) {
  const pages=new Map()
  let active, pending, expiresAt

  function cancel() {
    pending?.controller.abort()
    pending=null
  }

  function clear() {
    cancel()
    pages.clear()
    active=null
  }

  function remember(view) {
    pages.delete(view.page)
    pages.set(view.page,view)
    if(pages.size>3)pages.delete(pages.keys().next().value)
  }

  function valid(view) {
    return active && view?.source==='api' && active.date===view.date &&
      active.count===view.count && now()<expiresAt
  }

  // A ready page is returned synchronously. Early clicks share the pending request.
  function take(view,page) {
    if(!valid(view)){clear();return null}
    if(pending && pending.page!==page)cancel()
    return pages.get(page) ?? pending?.promise ?? null
  }

  function prepare(view) {
    if(view?.source!=='api' || !view.rows.length){clear();return}
    if(!valid(view)){
      clear()
      expiresAt=now()+60_000
    }
    const {date,page,count}=view
    const direction=active && page<active.page ? -1 : 1
    active=view
    remember(view)

    const last=Math.ceil(count/10)
    const target=[page+direction,page-direction].find(p=>p>=1 && p<=last && !pages.has(p))
    if(pending && pending.page!==target)cancel()
    if(!target || pending)return

    const task=pending={page:target,controller:new AbortController()}
    task.promise=readDay({date,page:target,signal:task.controller.signal,current:view,getDay})
      .then(result=>{
        if(pending!==task)return null
        pending=null
        if(!valid(view) || result?.count!==count)return null
        remember(result)
        return result
      })
  }

  return {prepare,take,clear}
}
