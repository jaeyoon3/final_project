<script setup>
import { nextTick, onBeforeUnmount, ref, shallowRef, useId } from 'vue'
import { Trash2 } from 'lucide-vue-next'
import { applicationTime } from '../../domain/company/updates.js'

const props=defineProps({ library:{ type:Object,required:true } })
const emit=defineEmits(['deleted','missing'])
const titleId=useId()
const dialog=ref(null), target=shallowRef(null), busy=ref(false), error=ref('')
let request

async function open(row,guide) {
  if (busy.value || dialog.value.open) return
  const index=guide ? row.guides.findIndex(g=>g.guideId===guide.guideId) : -1
  if (guide && index<0) return
  target.value={
    company:row.companyName, role:row.roleName, applicationId:row.applicationId,
    single:!!guide, guideId:guide?.guideId, count:row.guides?.length || 0,
    version:guide ? row.guides.length-index : null,
    date:applicationTime(guide?.createdAt ?? row.updatedAt),
  }
  error.value=''
  await nextTick()
  dialog.value?.showModal()
}
function askApplication(row) { return open(row) }
function askGuide(row,guide) { if (guide) return open(row,guide) }
defineExpose({askApplication,askGuide})

async function remove() {
  const item=target.value
  if (busy.value || !item || !dialog.value.open) return
  busy.value=true
  error.value=''
  const controller=request=new AbortController()
  try {
    if (item.single) await props.library.deleteGuide(item.guideId,controller.signal)
    else await props.library.deleteApplication(item.applicationId,controller.signal)
    if (controller.signal.aborted) return
    dialog.value.close()
    emit('deleted',item)
  } catch (err) {
    if (controller.signal.aborted) return
    if (err.status===404) {
      dialog.value.close()
      emit('missing',item)
    } else {
      error.value=err.status===401 ? '로그인 시간이 지났어요. 다시 로그인해 주세요.'
        : '삭제 결과를 확인하지 못했어요. 목록을 새로고침해 주세요.'
    }
  } finally {
    if (!controller.signal.aborted) busy.value=false
  }
}
onBeforeUnmount(()=>request?.abort())
</script>

<template>
  <dialog ref="dialog" :aria-labelledby="titleId" :aria-describedby="titleId+'-effect'"
    @cancel="busy && $event.preventDefault()" @click.self="!busy && dialog.close()" @keydown.stop>
    <div v-if="target">
      <h2 :id="titleId">{{ target.single ? '이 분석만 삭제할까요?' : '지원 기록을 삭제할까요?' }}</h2>
      <div class="selection">
        <strong>{{target.company}} · {{target.role}}</strong>
        <span v-if="target.single">{{target.version}}차 분석 · {{target.date}}</span>
        <span v-else>최근 수정 {{target.date}} · 분석 {{target.count}}건</span>
      </div>
      <p :id="titleId+'-effect'">
        <template v-if="target.single">선택한 분석 한 건만 삭제해요. 지원 정보와 {{target.count>1?'다른 분석, ':''}}보관함의 PDF는 남아요.</template>
        <template v-else>이 지원의 공고와 수정 이력, 연결된 모든 분석이 삭제돼요. 보관함의 PDF는 남아요.</template>
        <strong>삭제한 {{target.single?'분석':'기록'}}은 복구할 수 없어요.</strong>
      </p>
      <p v-if="error" role="alert">{{error}}</p>
      <div class="controls">
        <button class="btn" autofocus :disabled="busy" @click="dialog.close()">취소</button>
        <button class="btn destroy" :disabled="busy" @click="remove">
          <Trash2 :size="15" aria-hidden="true"/>{{busy?'삭제 중…':target.single?'이 분석만 삭제':'지원 기록 삭제'}}
        </button>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog{width:min(425px,92%);padding:0;color:var(--ink);background:var(--panel);border:1px solid var(--line);border-radius:16px}
dialog::backdrop{background:#0a151e77;backdrop-filter:blur(3px)}
dialog>div{padding:22px;overflow-wrap:anywhere;word-break:keep-all}
.selection{display:grid;gap:4px;background:var(--page);padding:13px 14px;margin:16px 0;border-radius:9px}
.selection span{font-size:13px;color:var(--muted)}
p{font-size:14px;line-height:1.65}
p strong{display:block}
[role=alert]{margin-top:10px;color:light-dark(#ae3036,#ffa3a8)}
.controls{display:flex;gap:8px;justify-content:flex-end;margin-top:20px}
.controls .destroy{background:#bb303c;border-color:#bb303c;color:white}
.controls .destroy:not(:disabled):hover{background:#a4212f}
button:disabled{opacity:.6}
</style>
