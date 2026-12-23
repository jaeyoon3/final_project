<script setup>
import { computed, shallowRef, watch } from 'vue'
import { ArrowRight } from 'lucide-vue-next'

const props = defineProps({
  total: { type: Number, default: null },
  partial: Boolean,
  unavailable: Boolean,
  loading: Boolean,
})
const emit = defineEmits(['explore'])
const format = new Intl.NumberFormat('ko-KR')
const count = shallowRef(null)
const failed = computed(() => !props.loading && (props.unavailable ||
  (props.total != null && (!Number.isSafeInteger(props.total) || props.total < 0))))
const waiting = computed(() => props.loading || props.total == null)
const qualifier = computed(() => {
  if (failed.value || !count.value) return ''
  if (waiting.value) return count.value.partial ? '이전 일부 집계' : '이전 집계'
  return count.value.partial ? '일부 집계' : ''
})
const message = computed(() => failed.value ? '집계를 확인할 수 없어요' : '집계 중…')

// Use right-aligned places so grouping separators never turn into moving digits.
function reels(total, previous) {
  const text = format.format(total)
  const before = previous == null ? '' : format.format(previous)
  const direction = previous != null && total < previous ? -1 : 1
  return Array.from(text, (digit, index) => {
    if (digit === ',') return { digit }
    const start = Number(before.at(index - text.length) || 0)
    const distance = ((Number(digit) - start) * direction + 10) % 10
    const steps = previous == null && total > 0 ? 10 + distance : distance
    if (!steps) return { digit }
    const strip = Array.from({ length: steps }, (_, i) => (start + direction * i + 10) % 10)
    if (direction < 0) strip.reverse()
    return {
      digit,
      strip: strip.join('\n'),
      down: direction < 0,
      style: {
        '--travel': direction * steps + 'em',
        '--duration': (previous == null ? 810 + 390 * index / text.length : 420 + 20 * steps) + 'ms',
      },
    }
  })
}

watch(() => [props.total, props.loading, props.partial, props.unavailable], ([total, loading, partial, unavailable]) => {
  // The market arrives in chunks. Only animate a completed total, including a confirmed zero.
  const old = count.value
  if (loading) return
  if (unavailable || !Number.isSafeInteger(total) || total < 0) {
    // Restoring the same count after an outage must not replay its first animation.
    if (old) count.value = { ...old, columns:reels(old.total, old.total) }
    return
  }
  if (old?.total !== total) count.value = { total, partial, columns: reels(total, old?.total) }
  else if (old.partial !== partial) count.value = { ...old, partial }
}, { immediate:true })

// Each column keeps its JOB초 colors from top to bottom as the wave travels.
const grass = ['0','1','02','123','23','134','2444','344','23','232','12','1','0']
</script>

<template>
  <main class="shell landing">
    <div class="hero">
      <div class="sprouts" aria-hidden="true">
        <span v-for="(column, i) in grass" :key="i" :style="{ '--column':i }">
          <i v-for="(tone, j) in column" :key="j" :class="'lv' + tone"></i>
        </span>
      </div>
      <h1>어느 기업에 지원하시나요?</h1>
      <div class="metric" role="status" aria-atomic="true">
        <p title="전체 기업 · 지분공시 제외">최근 365일 공시<span v-if="qualifier"> · {{ qualifier }}</span></p>
        <div class="value">
          <template v-if="count && !failed">
            <span class="sr-only">{{ format.format(count.total) }}건</span>
            <strong :key="count.total" class="digits" aria-hidden="true">
              <span v-for="(column, index) in count.columns" :key="index" class="slot">
                <span :class="{ down:column.down }" :data-strip="column.strip" :style="column.style">{{ column.digit }}</span>
              </span>
            </strong>
            <span class="unit" aria-hidden="true">건</span>
          </template>
          <span v-else class="message">{{ message }}</span>
        </div>
      </div>
      <button type="button" class="explore" @click="emit('explore')">
        기업 탐색하기 <ArrowRight :size="20" aria-hidden="true" />
      </button>
    </div>
  </main>
</template>

<style scoped>
.landing {
  display:grid; place-items:center; min-height:calc(100svh - 69px);
  text-align:center; padding-block:clamp(32px,6svh,76px) clamp(60px,14svh,160px);
}
.hero { display:grid; justify-items:center; min-width:0; }
.sprouts {
  display:grid; grid-template-columns:repeat(13, 1fr); align-items:end; gap:3px;
  width:clamp(116px, 17vw, 155px); margin-bottom:clamp(18px,3.5svh,32px);
}
.sprouts span { display:grid; gap:3px; }
.sprouts i { aspect-ratio:1; border-radius:25%; }
h1 { font-size:min(7.1vw, 52px); font-weight:770; letter-spacing:-.055em; line-height:1.25; white-space:nowrap; }
.metric { margin-block:clamp(32px,6svh,62px) clamp(28px,5svh,52px); }
.metric p { color:var(--muted); font-weight:550; font-size:clamp(15px,2vw,18px); }
.value {
  display:flex; justify-content:center; align-items:center; font-size:min(14vw, 76px);
  height:1.15em; margin-top:9px; color:var(--accent); font-variant-numeric:tabular-nums;
}
.digits { display:flex; line-height:1; font-weight:760; letter-spacing:-.035em; }
.slot { display:block; overflow:hidden; height:1em; }
.slot > span { display:block; position:relative; }
.unit { font-size:.42em; font-weight:670; margin:.72em 0 0 .2em; }
.message { align-self:center; color:var(--muted); font-size:clamp(17px,3vw,22px); font-weight:550; }
.sr-only { position:absolute; width:1px; height:1px; overflow:hidden; white-space:nowrap; clip-path:inset(50%); }
.explore {
  display:inline-flex; align-items:center; justify-content:center; gap:22px;
  min-height:54px; padding:0 28px; border-radius:13px; background:#097942; color:white;
  font-size:17px; font-weight:640; box-shadow:0 4px 12px #0a693419;
}
.explore:hover { background:#066939; }
.dark .explore { background:var(--accent); color:#102b20; box-shadow:none; }
.dark .explore:hover { background:#82e9ae; }
@media(prefers-reduced-motion:no-preference) {
  .sprouts span {
    animation:wave 3.2s ease-in-out infinite;
    animation-delay:calc(1.2s + var(--column) * 115ms);
  }
  @keyframes wave {
    0%, 42%, 100% { transform:translateY(0); }
    14% { transform:translateY(clamp(-10px, -1.1vw, -7px)); }
    30% { transform:translateY(2px); }
  }
  /* Only the final number is text. Extra frames are decorative and run once. */
  [data-strip] { animation:roll var(--duration) cubic-bezier(.18,.62,.22,1) both; }
  [data-strip]::before {
    position:absolute; bottom:100%; inset-inline:0; content:attr(data-strip); white-space:pre;
  }
  [data-strip].down::before { top:100%; bottom:auto; }
  @keyframes roll { from { transform:translateY(var(--travel)); } to { transform:translateY(0); } }
  .explore:hover svg { transform:translateX(3px); }
}
@media(max-width:760px) {
  .landing { min-height:calc(100svh - 59px); }
  .explore { font-size:16px; min-height:50px; }
}
</style>
