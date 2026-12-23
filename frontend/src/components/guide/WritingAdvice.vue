<script setup>
import {computed,ref} from 'vue'
import {Copy,Check,PenLine} from 'lucide-vue-next'
import {writingRows} from '../../domain/guide/writing.js'
const props=defineProps({guide:Object,document:Object})
const entries=computed(()=>writingRows(props.guide,props.document))
const copied=ref(null),error=ref(false)
async function copy(entry){
  error.value=false
  try{
    await navigator.clipboard.writeText(entry.suggestion)
    copied.value=entry
  }catch{error.value=true}
}
</script>

<template>
  <section class="panel writing" v-if="entries.length">
    <h3><PenLine :size="18"/>자기소개서·이력서 문장 다듬기</h3>
    <article v-for="(entry,index) in entries" :key="index">
      <div class="line">
        <h4>{{entry.label}}</h4>
        <button v-if="entry.verified" type="button" :aria-label="entry.label+' 추천 문장 복사'" @click="copy(entry)">
          <Check v-if="copied===entry" :size="15"/><Copy v-else :size="15"/>
          {{copied===entry?'복사 완료':'문장 복사'}}
        </button>
      </div>
      <div class="before">PDF {{entry.evidence.page}}쪽 · {{entry.verified?'원문 확인됨':'원문 대조 필요'}}</div>
      <blockquote>{{entry.evidence.quote}}</blockquote>
      <div class="after"><strong>추천 문장</strong><p>{{entry.suggestion}}</p></div>
      <p class="why"><strong>수정 이유</strong> {{entry.reason}}</p>
    </article>
    <p v-if="error" role="alert">직접 문장을 선택해 복사해 주세요.</p>
    <small>원문 일치는 인용한 문장만 확인해요. 추천 문장의 역할과 수치가 실제 경험에 맞는지 검토하세요.</small>
  </section>
</template>

<style scoped>
.writing{padding:22px 25px}
h3,.line,button{display:flex;align-items:center;gap:7px}
h3{font-size:17px;margin:0 0 15px}
h4{margin:0;font-size:16px}
.line{justify-content:space-between}
button,.before,small{font-size:13px;color:var(--muted)}
button{padding:5px;border-radius:6px}
button:hover{background:var(--tint)}
svg,button:hover,.after strong{color:var(--accent)}
.before{margin-top:12px}
blockquote,p{margin:4px 0 0;line-height:1.65;white-space:pre-line}
.after{background:var(--tint);padding:12px 16px;border-radius:10px;margin:12px 0}
strong{font-size:14px}
.why{font-size:14px}
.why strong{margin-right:6px}
article+article{margin-top:22px;padding-top:18px;border-top:1px solid var(--line)}
small{display:block;line-height:1.6;margin-top:16px}
@media(max-width:640px){.writing{padding:16px}}
</style>
