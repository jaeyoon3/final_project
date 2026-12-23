<script setup>
import { computed, ref } from 'vue'
import { BookOpen, ChevronDown, ExternalLink, FileText, MessagesSquare, PencilLine } from 'lucide-vue-next'
import FocusPanel from './FocusPanel.vue'

const props = defineProps({ name:String, role:String, result:Object, evidence:Object, references:Array })
const source = ref(false)
const contextQuestion = computed(() => {
  const subject = props.evidence.keywords[0] || props.references[0]?.title
  return subject ? '「' + subject + '」에 주목한 이유와 ' + props.role + ' 직무에 연결할 경험을 설명해 주세요.'
    : props.name + '의 어떤 과제에 이 경험을 활용할 수 있나요?'
})
</script>

<template>
  <section v-if="result.focus">
    <FocusPanel :focus="result.focus"/>
    <small class="disclaimer">공시를 참고한 연습 제안입니다. 실제 채용 요건은 공고에서 확인하세요.</small>
  </section>
  <section class="basis" v-if="references.length || evidence.keywords.length || evidence.recentIssues.length">
    <h3>지원에 참고한 자료</h3>
    <p v-if="evidence.keywords.length" class="keywords">{{ evidence.keywords.join(' · ') }}</p>
    <ol v-if="evidence.recentIssues.length"><li v-for="line in evidence.recentIssues" :key="line">{{line}}</li></ol>
    <details v-if="references.length">
      <summary>공시 {{references.length}}건 · 원문 보기</summary>
      <div v-for="r in references" :key="r.id">
        <a v-if="r.link" :href="r.link" target="_blank" rel="noopener noreferrer">{{r.date}} · {{r.title}} <ExternalLink :size="13"/></a>
        <span v-else>{{r.date}} · {{r.title}}</span>
      </div>
    </details>
  </section>
  <section>
    <h3><BookOpen :size="18" />추천 경험</h3>
    <blockquote>{{ result.quote }}</blockquote>
    <p>{{ result.reason }}</p>
    <button class="show-source" :aria-expanded="source" aria-controls="guide-source" @click="source = !source">
      <FileText :size="15" /><span>{{ result.fileName }} · {{ result.page }}쪽</span>
      {{ source ? '접기' : '근거 열기' }}<ChevronDown :size="15" :class="{ up: source }" />
    </button>
    <pre v-show="source" id="guide-source" tabindex="0">{{ result.original }}</pre>
  </section>
  <section>
    <h3><PencilLine :size="18" />자기소개서 작성 포인트</h3>
    <p v-if="result.focus && !result.point" class="disclaimer">이 공시와 직접 연결할 근거가 부족해요. PDF에 적은 경험을 중심으로 작성해 보세요.</p>
    <p>{{ result.point || result.essay }}</p>
  </section>
  <section>
    <h3><MessagesSquare :size="18" />면접 연습 질문</h3>
    <ol>
      <li>{{ result.questions[0] }}</li>
      <li>{{ result.questions[1] }}</li>
      <li>{{ result.focus?.question || contextQuestion }}</li>
    </ol>
  </section>
</template>

<style scoped>
h3, .show-source, a { display: flex; align-items: center; gap: 8px; }
.show-source, a { color: var(--accent); font-size: 13px; font-weight: 630; }
svg { flex: none; }
h3 { font-size: 16px; margin-bottom: 7px; }
h3 svg, li::marker { color: var(--accent); }
small { color: var(--muted); font-size: 13px; font-weight: 420; }
.basis summary{cursor:pointer;margin-top:10px;color:var(--accent)}
.keywords{color:var(--accent);font-weight:600}
pre{padding:12px 14px;background:var(--page);border-radius:9px;overflow:auto;margin-top:8px}
section + section { margin-top: 22px; }
a { width: fit-content; margin-top: 6px; text-decoration: none; }
blockquote {
  margin: 9px 0; padding: 13px 15px; white-space: pre-line; font-size: 15px;
  border-left: 3px solid var(--accent); background: var(--tint); border-radius: 0 9px 9px 0;
}
.show-source { margin-top: 10px; max-width: 100%; white-space: nowrap; }
.show-source span { text-overflow: ellipsis; overflow: hidden; }
.up { transform: rotate(180deg); }
pre { font: inherit; white-space: pre-wrap; max-height: 230px; }
ol { padding: 0 0 0 20px; margin: 0; }
li { margin-top: 7px; padding-left: 3px; }
li::marker { font-weight: 700; }
</style>
