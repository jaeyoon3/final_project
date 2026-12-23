<script setup>
import BaseCard from '../common/BaseCard.vue'
import GuideContext from './GuideContext.vue'
import {ref,shallowRef} from 'vue'
import {Copy,Check,PenLine} from 'lucide-vue-next'
defineProps({entries:{type:Array,default:()=>[]}})
const copied=shallowRef(null),error=ref(false)
async function copy(entry){
  error.value=false
  try{
    await navigator.clipboard.writeText(entry.suggestion)
    copied.value=entry
  }catch{error.value=true}
}
</script>

<template>
  <BaseCard class="writing" v-if="entries.length">
    <h3><PenLine :size="18" aria-hidden="true"/>자기소개서·이력서 문장 다듬기</h3>
    <article v-for="entry in entries" :key="entry.kind+'-'+entry.experienceRef">
      <h4>{{entry.label}}</h4>
      <GuideContext v-bind="entry.context"/>
      <div class="before">PDF {{entry.evidence.page}}쪽 · {{entry.verified?'원문 확인됨':'원문 대조 필요'}}</div>
      <blockquote>{{entry.evidence.quote}}</blockquote>
      <dl>
        <template v-if="entry.focus"><dt>강조할 점</dt><dd>{{entry.focus}}</dd></template>
        <dt>수정 이유</dt><dd>{{entry.reason}}</dd>
        <template v-if="entry.nextStep"><dt>보완할 점</dt><dd>{{entry.nextStep}}</dd></template>
      </dl>
      <div class="after">
        <div class="line">
          <strong>추천 문장</strong>
          <button v-if="entry.verified" type="button" :aria-label="entry.label+' 추천 문장 복사'" @click="copy(entry)">
            <Check v-if="copied===entry" :size="15"/><Copy v-else :size="15"/>
            {{copied===entry?'복사 완료':'문장 복사'}}
          </button>
        </div>
        <p>{{entry.suggestion}}</p>
      </div>
    </article>
    <p v-if="error" role="alert">직접 문장을 선택해 복사해 주세요.</p>
    <small>원문 일치는 인용한 문장만 확인해요. 추천 문장의 역할과 수치가 실제 경험에 맞는지 검토하세요.</small>
  </BaseCard>
</template>

<style scoped>
.writing{padding:22px 25px;overflow-wrap:anywhere}
h3,.line,button{display:flex;align-items:center;gap:7px}
h3{font-size:17px;margin:0 0 15px}
h4{margin:0;font-size:16px}
.line{justify-content:space-between;flex-wrap:wrap}
button,.before,small{font-size:13px;color:var(--muted)}
button{padding:5px;border-radius:6px}
button:hover{background:var(--panel)}
svg,button:hover,.after strong{color:var(--accent)}
.before{margin-top:12px}
blockquote,p{margin:4px 0 0;line-height:1.65;white-space:pre-line}
blockquote{padding-left:12px;border-left:3px solid var(--line)}
dl{display:grid;grid-template-columns:max-content minmax(0,1fr);gap:8px 14px;font-size:14px;line-height:1.65;margin:14px 0}
dt{font-weight:700}
dd{margin:0;white-space:pre-line}
.after{background:var(--tint);padding:12px 16px;border-radius:10px;margin:12px 0}
strong{font-size:14px}
article+article{margin-top:22px;padding-top:18px;border-top:1px solid var(--line)}
small{display:block;line-height:1.6;margin-top:16px}
@media(max-width:640px){.writing{padding:16px}}
@media(max-width:420px){dl{grid-template-columns:minmax(0,1fr);gap:2px}dd+dt{margin-top:6px}}
</style>
