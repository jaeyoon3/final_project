<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ArrowLeft, ArrowRight, Building2, ChevronDown, Columns2, ExternalLink, X } from 'lucide-vue-next'

const props = defineProps({
  rows: { type: Array, required: true },
  initial: { type: Object, default: null },
  sample: Boolean,
  name: { type: String, required: true },
})
const emit = defineEmits(['close', 'prepare'])
const dialog = ref(null)
const comparing = ref(!props.initial)
const filings = [...props.rows].sort((a, b) => b.date.localeCompare(a.date))
const periodic = filings.filter(row => row.type === '정기보고서')
const recent = periodic.length >= 2 ? periodic : filings

// Direct comparison starts chronologically. From detail, retain the opened filing.
function initialPair() {
  const current = props.initial
  if (!current) return [recent[1], recent[0]]
  const others = filings.filter(row => row.id !== current.id)
  const sameType = others.filter(row => row.type === current.type)
  return [current, sameType.find(row => row.date < current.date) ?? sameType[0] ?? others[0]]
}

const pair = ref(initialPair())
const visible = computed(() => comparing.value ? pair.value : [props.initial])

function filingDate(date) {
  return date ? date.replaceAll('-', '.') : '날짜 미제공'
}

async function changeView(compare) {
  comparing.value = compare
  if (compare) pair.value = initialPair()
  await nextTick()
  dialog.value.querySelector('select, .compare-action')?.focus()
}

onMounted(() => dialog.value.showModal())
onBeforeUnmount(() => dialog.value.close())
</script>

<template>
  <dialog ref="dialog" :class="{ wide: comparing }" aria-labelledby="filing-title"
    @click.self="emit('close')" @cancel.prevent="emit('close')">
    <div class="sheet">
      <div class="heading">
        <button v-if="comparing && initial" aria-label="공시 상세로 돌아가기" @click="changeView(false)">
          <ArrowLeft :size="19" />
        </button>
        <h2 id="filing-title">{{ comparing ? '공시 비교' : '공시 상세' }}</h2>
        <button aria-label="닫기" @click="emit('close')"><X :size="20" /></button>
      </div>
      <div class="content">
        <div class="context">
          <Building2 :size="17" aria-hidden="true" />
          <strong>{{ name }}</strong>
        </div>
        <p v-if="comparing && filings.length < 2" class="empty">같은 연도에 공시가 두 건 이상 있어야 비교할 수 있습니다.</p>
        <div v-else class="articles">
          <article v-for="(row, index) in visible" :key="index">
            <label v-if="comparing">
              {{ index === 0 ? '기준 공시' : '비교할 공시' }}
              <span class="picker">
                <select v-model="pair[index]">
                  <option v-for="item in filings" :key="item.id" :value="item" :disabled="item.id === pair[1-index].id">
                    {{ filingDate(item.date) }} · {{ item.title || '제목 없는 공시' }}
                  </option>
                </select>
                <ChevronDown :size="16" aria-hidden="true" />
              </span>
            </label>
            <div class="metadata">
              <span>{{ row.type }}</span>
              <time :datetime="row.date || undefined">접수일 {{ filingDate(row.date) }}</time>
            </div>
            <h3>{{ row.title || '제목 없는 공시' }}</h3>
            <h4>{{ sample ? '공시 내용' : '본문 발췌' }}</h4>
            <p class="excerpt">{{ row.body?.trim() || (row.link ? '자세한 내용은 공시 원문에서 확인해 주세요.' : '공시 본문을 제공하지 않습니다.') }}</p>
            <a v-if="!sample && row.link" :href="row.link" target="_blank" rel="noopener noreferrer">
              공시 원문 열기 <ExternalLink :size="15" aria-hidden="true" />
            </a>
          </article>
        </div>
        <div v-if="!comparing" class="filing-actions">
          <button v-if="filings.length > 1" class="compare-action" @click="changeView(true)">
            <Columns2 :size="17" aria-hidden="true" /> 다른 공시와 비교
          </button>
          <button class="prepare-action" @click="emit('prepare', initial)">
            이 공시로 지원 준비 <ArrowRight :size="17" aria-hidden="true" />
          </button>
        </div>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog {
  width: min(540px, calc(100% - 32px));
  max-width: none;
  max-height: none;
  margin: auto;
  padding: 0;
  color: var(--ink);
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 18px;
  box-shadow: 0 24px 72px rgb(0 0 0 / 20%);
}
dialog.wide { width: min(900px, calc(100% - 32px)); }
dialog::backdrop { background: rgb(15 30 24 / 38%); backdrop-filter: blur(3px); }
.sheet { display: flex; flex-direction: column; max-height: calc(100dvh - 48px); }
.heading, .metadata, .context, .filing-actions, .filing-actions button, a { display: flex; align-items: center; gap: 10px; }
.heading { padding: 14px 20px; border-bottom: 1px solid var(--line); }
h2 { flex: 1; margin: 0; font-size: 19px; letter-spacing: -.035em; }
.heading button { display: grid; place-items: center; border-radius: 8px; width: 34px; height: 34px; color: var(--muted); }
.heading button:hover { background: var(--page); }
.content { padding: 22px 24px 24px; overflow-y: auto; overscroll-behavior: contain; overflow-wrap: anywhere; }
.context { margin-bottom: 18px; gap: 7px; }
.context svg { color: var(--accent); flex: none; }
.empty, time, label, h4 { color: var(--muted); font-size: 13px; }
.wide .articles { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; }
.wide article { border: 1px solid var(--line); padding: 18px; border-radius: 13px; }
label { display: block; font-weight: 600; margin-bottom: 20px; }
.picker { display: block; position: relative; margin-top: 7px; }
.picker svg { position: absolute; top: 50%; right: 10px; transform: translateY(-50%); pointer-events: none; }
select {
  width: 100%;
  appearance: none;
  padding: 10px 32px 10px 10px;
  border-radius: 8px;
  border: 1px solid var(--line);
  color: var(--ink);
  background: var(--page);
  text-overflow: ellipsis;
  font-weight: 500;
  cursor: pointer;
}
select:hover, .compare-action:hover { border-color: var(--accent); }
:is(a, button, select):focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
.metadata { flex-wrap: wrap; }
.metadata span { padding: 4px 9px; font-size: 12px; font-weight: 650; border-radius: 6px; color: var(--accent); background: var(--tint); }
time { font-variant-numeric: tabular-nums; }
h3 { margin: 10px 0 20px; font-size: 20px; line-height: 1.4; letter-spacing: -.035em; word-break: keep-all; }
.wide h3 { font-size: 18px; }
h4 { margin: 0 0 6px; font-weight: 600; border-top: 1px solid var(--line); padding-top: 15px; }
.excerpt { margin: 0; font-size: 15px; line-height: 1.8; white-space: pre-wrap; }
a, .filing-actions button { color: var(--accent); font-size: 14px; font-weight: 600; gap: 7px; }
a { width: fit-content; margin-top: 20px; text-decoration: none; }
a:hover { text-decoration: underline; }
.filing-actions { flex-wrap: wrap; justify-content: flex-end; margin-top: 24px; }
.filing-actions button { border-radius: 9px; padding: 10px 14px; border: 1px solid var(--line); justify-content: center; }
.filing-actions .prepare-action { color: #fff; background: #107a45; border-color: transparent; }
.prepare-action:hover { background: #096339; }
@media (max-width: 420px) {
  .filing-actions button { width: 100%; }
}
@media (max-width: 700px) {
  .heading { padding: 10px 14px; }
  .content { padding: 16px; }
  .wide .articles { grid-template-columns: minmax(0, 1fr); gap: 14px; }
  .wide article { padding: 14px; }
  select { font-size: 16px; }
}
</style>
