<script setup>
import {computed} from 'vue'
import {ChevronDown, LoaderCircle, ScanSearch, Sparkles} from 'lucide-vue-next'

const props=defineProps({panelId:String,pair:Object,state:Object,deep:Boolean,previousOnly:Boolean,guest:Boolean})
const login=computed(()=>!props.previousOnly && !props.state.result && props.guest)
const action=computed(()=>props.deep?'감지':'해석')
const label=computed(()=>{
  const {busy,result,stale}=props.state
  if(!props.previousOnly){
    if(busy) return action.value+' 중…'
    if(result) return 'AI '+action.value+' 결과'
    if(stale) return '보고서 다시 확인'
  }
  return 'AI로 변화 '+action.value
})
const description=computed(()=>{
  if(props.previousOnly) return '전체를 선택하면 현재 보고서의 변화를 AI로 '+action.value+'할 수 있어요.'
  const {previous,current}=props.pair
  if(props.state.result) return label.value+(props.state.expanded?' 접기':' 펼치기')+' · '+previous.title+' → '+current.title
  const mode=props.deep?'직전 보고서와 같은 절의 원문을 대조해 변화를 찾습니다.':'기본 비교에서 찾은 변화의 의미를 설명합니다.'
  return mode+' '+previous.title+' → '+current.title
})
</script>

<template>
  <button class="btn" type="button" :disabled="state.busy && !previousOnly"
    :aria-disabled="previousOnly || undefined" :title="description" :aria-description="description"
    :aria-expanded="!previousOnly && state.result ? state.expanded : undefined"
    :aria-controls="!previousOnly && state.result ? panelId : undefined"
    :aria-label="login?'로그인 후 '+label:undefined" :aria-haspopup="login?'dialog':undefined"
    @click="!previousOnly && state.interpret()">
    <LoaderCircle v-if="!previousOnly && state.busy" class="spin" :size="16" aria-hidden="true"/>
    <ChevronDown v-else-if="!previousOnly && state.result" :size="16" aria-hidden="true"/>
    <ScanSearch v-else-if="deep" :size="16" aria-hidden="true"/>
    <Sparkles v-else :size="16" aria-hidden="true"/>
    {{label}}
  </button>
</template>

<style scoped>
.btn{width:136px;gap:6px;padding-inline:6px;white-space:nowrap;color:var(--accent);font-weight:650;border-color:color-mix(in srgb,var(--accent) 35%,var(--line))}
.btn:enabled:not([aria-disabled=true]):hover{background:var(--tint);border-color:var(--accent)}
.btn[aria-disabled=true]{color:var(--muted);background:var(--page);border-color:var(--line);cursor:not-allowed}
.btn:disabled{cursor:wait}
.btn[aria-expanded=true] svg{transform:rotate(180deg)}
@media(max-width:640px){.btn{font-size:13px;gap:4px;width:auto;flex:1}}
@media(max-width:355px){.btn:not([aria-expanded]) svg:not(.spin){display:none}}
@media(prefers-reduced-motion:no-preference){
  .btn[aria-expanded] svg{transition:transform .18s ease}
  .spin{animation:forest-spin 1s linear infinite}
}
</style>
