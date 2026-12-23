import {onScopeDispose, ref, watch} from 'vue'
import {interpretationError, publicInterpretation, verifyInterpretation} from '../domain/company/interpretation.js'
import {detectionError, verifyDetection} from '../domain/company/changeDetection.js'

export function useInterpretation(props, refresh, operation = 'interpret') {
  // Each action has its own request and result. Deep detection stays on the
  // verified primary pair even if the evidence view expands to an older report.
  const deep = operation === 'deep'
  const pair = () => deep ? props.primary : props.pair
  const method = deep ? 'detectChanges' : 'interpretChanges'
  const verify = deep ? verifyDetection : verifyInterpretation
  const describe = deep ? detectionError : interpretationError
  const busy=ref(false), result=ref(null), expanded=ref(false), error=ref(''), stale=ref(false)
  let request

  function selection(){
    return {
      companyId:props.companyId, year:props.year,
      previousRceptNo:pair().previous.rceptNo, currentRceptNo:pair().current.rceptNo,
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
        ? await props.accountMenu[method](selection(),task.signal)
        : await publicInterpretation(selection(),task.signal,operation)
      if(request!==task) return
      task.signal.throwIfAborted()
      result.value=verify(response,pair())
      expanded.value=!!result.value && (generate || !deep || !props.pair)
      if(generate && !result.value) error.value=describe(502)
    }catch(e){
      if(request!==task || !generate) return
      stale.value=e.status===409
      error.value=describe(task.signal.aborted ? 504 : e.status)
    }finally{
      clearTimeout(timer)
      if(request===task){
        request=null
        busy.value=false
      }
    }
  }

  watch([()=>props.companyId,()=>props.year,()=>props.accountId,()=>!!props.accountMenu,
    ()=>pair()?.previous.rceptNo,()=>pair()?.current.rceptNo],()=>{
    // The report header stays mounted when the filter has no interpretable pair.
    cancel()
    busy.value=expanded.value=stale.value=false
    error.value=''
    result.value=null
    if(pair() && props.accountMenu) load(false)
  },{immediate:true})
  onScopeDispose(cancel)

  function interpret(){
    if(busy.value || props.previousOnly || !pair() || !props.accountMenu) return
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
