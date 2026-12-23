<script setup>
import { computed, ref, useId } from 'vue'
import { ChevronDown, FileSearch, LoaderCircle } from 'lucide-vue-next'
import { useDisclosureBrief } from '../../composables/useDisclosureBrief.js'
import { briefTopics } from '../../domain/company/disclosureBrief.js'
import DisclosureBriefResult from './DisclosureBriefResult.vue'

const props = defineProps({companyId:Number, year:Number, calendar:Object, accountId:Number, accountMenu:Object, eventsOnly:Boolean})
const emit = defineEmits(['refresh'])
const {available, focus, phase, result, error, reading, generating, login, choose, run}
  = useDisclosureBrief(props, () => emit('refresh'))
const open = ref(false), panelId = useId()
const topic = computed(() => briefTopics.find(item => item.focus === focus.value))
const label = computed(() => ({
  reading:'저장 결과 확인 중', generating:'분석 중…', refresh:'공시 목록 다시 확인', retry:'저장 결과 다시 확인',
}[phase.value] || (login.value ? '로그인 후 분석' : '분석 실행')))
</script>

<template>
  <section class="brief">
    <button type="button" class="toggle" :aria-expanded="open && available" :aria-controls="panelId"
      :disabled="!available" @click="open=!open">
      <FileSearch :size="17" aria-hidden="true"/> AI로 공시 분석
      <small>{{available ? '사업 내용 · 면접 준비' : '분석할 공시 없음'}}</small>
      <LoaderCircle v-if="generating && !open" :size="15" class="spin" aria-label="분석 중"/>
      <ChevronDown v-else :size="15" class="arrow" aria-hidden="true"/>
    </button>
    <div :id="panelId">
      <template v-if="open && available">
        <p v-if="eventsOnly">{{year}}년에 접수된 투자·계약·자산양도 등 주요 공시 최대 3건을 살펴봐요. 원문에서 확인한 내용만 정리해요.</p>
        <p v-else>{{year}}년 접수분 중 최신 정기보고서 1건과 투자·계약 등 주요 공시 최대 3건에서 확인한 원문을 검토해요.</p>
        <div class="controls">
          <div role="group" aria-label="공시 분석 주제" class="choices">
            <button v-for="item in briefTopics" type="button" :key="item.focus" :aria-pressed="focus===item.focus"
              :disabled="generating" @click="choose(item.focus)">{{item.label}}</button>
          </div>
          <button v-if="!result" type="button" class="btn primary" :disabled="!focus || reading || generating"
            :aria-haspopup="login?'dialog':undefined" @click="run">
            <LoaderCircle v-if="reading || generating" :size="15" class="spin" aria-hidden="true"/>{{label}}
          </button>
        </div>
        <div aria-live="polite" aria-atomic="true">
          <p v-if="error">{{error}}</p>
          <p v-else-if="generating">공시 원문을 읽고 근거를 확인하고 있어요.</p>
          <DisclosureBriefResult v-else-if="result" :result="result" :interview="focus==='INTERVIEW'"/>
          <p v-else-if="topic">{{topic.hint}}</p>
        </div>
      </template>
    </div>
  </section>
</template>

<style scoped>
.brief{border-top:1px solid var(--line);margin-top:12px;padding-top:6px;font-size:14px}
.toggle,.controls,.choices{display:flex;align-items:center;gap:8px}
.toggle{width:100%;min-height:38px;color:var(--accent);font-weight:650}
.toggle small,p{color:var(--muted);font-weight:400;font-size:13px}
.toggle:disabled{color:var(--muted);cursor:not-allowed}
.toggle svg:last-child{margin-left:auto}
.toggle[aria-expanded=true] .arrow{transform:rotate(180deg)}
.controls{flex-wrap:wrap;gap:10px}
.choices{gap:6px}
.choices button{font-size:14px;min-height:var(--control-height);border:1px solid var(--line);border-radius:var(--control-radius);padding:0 14px}
.choices button:is(:enabled:hover,[aria-pressed=true]){color:var(--accent);background:var(--tint)}
.choices button[aria-pressed=true]{border-color:var(--accent);font-weight:650}
p{line-height:1.6;margin:4px 0 10px;word-break:keep-all}
@media(prefers-reduced-motion:no-preference){.spin{animation:forest-spin 1s linear infinite}}
@media(max-width:520px){.choices,.controls>.btn{width:100%}.choices button{flex:1}.toggle:enabled small{display:none}}
</style>
