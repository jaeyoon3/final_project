import {onScopeDispose, ref, watch} from 'vue'
import {interpretationError, publicInterpretation, verifyInterpretation} from '../domain/company/interpretation.js'

export function useInterpretation(props, refresh) {
  const busy=ref(false), result=ref(null), expanded=ref(false), error=ref(''), stale=ref(false)
  let request

  function selection(){
    return {
      companyId:props.companyId, year:props.year,
      previousRceptNo:props.pair.previous.rceptNo, currentRceptNo:props.pair.current.rceptNo,
    }
  }

  function cancel(){
    request?.abort()
    request=null
  }

  async function load(generate){
    // The optional public GET must never block or overwrite a user-initiated POST.
    cancel()
    const task=new AbortController()
    request=task
    busy.value=generate
    error.value=''
    const timer=setTimeout(()=>task.abort(),generate ? 100000 : 10000)
    try{
      const response=generate
        ? await props.accountMenu.interpretChanges(selection(),task.signal)
        : await publicInterpretation(selection(),task.signal)
      if(request!==task) return
      task.signal.throwIfAborted()
      result.value=verifyInterpretation(response,props.pair)
      expanded.value=!!result.value
      if(generate && !result.value) error.value=interpretationError(502)
    }catch(e){
      if(request!==task || !generate) return
      stale.value=e.status===409
      error.value=interpretationError(e.status)
    }finally{
      clearTimeout(timer)
      if(request===task){
        request=null
        busy.value=false
      }
    }
  }

  watch([()=>props.companyId,()=>props.year,()=>props.accountId,
    ()=>props.pair.previous.rceptNo,()=>props.pair.current.rceptNo],()=>{
    expanded.value=stale.value=false
    result.value=null
    load(false)
  },{immediate:true})
  onScopeDispose(cancel)

  function interpret(){
    if(busy.value) return
    if(result.value){
      expanded.value=!expanded.value
      return
    }
    if(!props.accountId) return props.accountMenu.open()
    if(stale.value) return refresh()
    return load(true)
  }
  return {busy,result,expanded,error,stale,interpret}
}
