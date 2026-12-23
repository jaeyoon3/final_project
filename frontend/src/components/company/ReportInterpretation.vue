<script setup>
import { computed, reactive, useId, watch } from 'vue'
import { useInterpretation } from '../../composables/useInterpretation.js'
import ReportAnalysisButton from './ReportAnalysisButton.vue'
import ReportAnalysisResult from './ReportAnalysisResult.vue'

const props = defineProps({
  companyId:Number, year:Number, accountId:Number, accountMenu:Object,
  pair:Object, primary:Object, previousOnly:Boolean,
})
const emit = defineEmits(['refresh', 'interpreted'])
const refresh = () => emit('refresh')
const interpretation = reactive(useInterpretation(props, refresh))
const detection = reactive(useInterpretation(props, refresh, 'deep'))
const explanationId = useId(), detectionId = useId()
const actions = computed(() => [
  { panelId:explanationId, state:interpretation, pair:props.pair, deep:false },
  { panelId:detectionId, state:detection, pair:props.primary, deep:true },
].filter(action => props.accountMenu && action.pair))

// Deep results are public reading material, not verified application references.
watch(() => interpretation.result, value => emit('interpreted',value?.items ?? []))
</script>

<template>
  <div class="change-head">
    <slot/>
    <div class="ai-actions" v-if="actions.length" role="group" aria-label="정기보고서 AI 분석">
      <ReportAnalysisButton v-for="action in actions" :key="action.panelId" v-bind="action"
        :previous-only="previousOnly" :guest="!accountId"/>
    </div>
  </div>
  <template v-if="!previousOnly">
    <template v-for="{state, panelId, pair, deep} in actions" :key="panelId">
      <p v-if="state.busy || state.error" class="status" role="status">
        <b v-if="state.error">{{deep?'변화 감지':'변화 해석'}} · </b>
        {{state.error || (deep?'직전 보고서와 현재 보고서의 같은 절을 대조하고 있어요.':'두 보고서의 핵심 문구를 해석하고 있어요.')}}
      </p>
      <ReportAnalysisResult v-if="state.result" :panel-id="panelId" :pair="pair" :deep="deep"
        :result="state.result" :expanded="state.expanded"/>
    </template>
  </template>
</template>

<style scoped>
.change-head,.ai-actions{display:flex;align-items:center}
.change-head{flex-wrap:wrap;gap:6px 12px;min-height:var(--control-height)}
.ai-actions{gap:8px;margin-inline-start:auto;max-width:100%}
.status{font-size:14px;color:var(--muted);margin-top:10px}
@media(max-width:640px){.ai-actions{order:2;flex-basis:100%;gap:6px}}
</style>
