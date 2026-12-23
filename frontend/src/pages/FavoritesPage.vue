<script setup>
import PageHeader from '../components/common/PageHeader.vue'
import SearchField from '../components/common/SearchField.vue'
import BaseCard from '../components/common/BaseCard.vue'
import BaseButton from '../components/common/BaseButton.vue'
import { computed, nextTick, onMounted, ref } from 'vue'
import { CalendarDays, Search, Star, StarOff } from 'lucide-vue-next'
import CompanyMark from '../components/company/CompanyMark.vue'
import { maySelect } from '../domain/company/companyLookup.js'

const props = defineProps({
  favorites: { type:Array, required:true },
  mode: String,
  allowMarket: Boolean,
})
const emit = defineEmits(['select', 'search', 'market', 'remove'])
const heading = ref(null), search = ref(null), query = ref('')
const entries = new Map()
const canViewMarket = computed(() => props.allowMarket && props.favorites.some(c => /^\d{8}$/.test(c.corpCode)))
const normalize = text => String(text ?? '').normalize('NFKC').toLowerCase().replace(/\s+/g, '')
const keyword = computed(() => normalize(query.value))
const matches = computed(() => keyword.value
  ? props.favorites.filter(c => [c.name, c.code, c.corpCode].some(value => normalize(value).includes(keyword.value)))
  : props.favorites)

function clearSearch() {
  query.value = ''
  search.value?.focus()
}
function openFirst(event) {
  if (matches.value.length && maySelect(event)) emit('select',matches.value[0],props.mode)
}
function bindEntry(id, element) {
  if (element) entries.set(id, element)
  else entries.delete(id)
}
async function remove(company, index) {
  emit('remove', company)
  await nextTick()
  const neighbor = matches.value[index] ?? matches.value[index - 1]
  const target = entries.get(neighbor?.companyId) ?? search.value ?? heading.value
  target?.focus()
}
onMounted(() => heading.value.focus({ preventScroll:true }))
</script>

<template>
  <main class="shell favorites-page">
    <PageHeader ref="heading" title="관심 기업" :count="favorites.length+'곳'">
      <template #actions>
        <BaseButton primary @click="emit('search')"><Search :size="17" aria-hidden="true"/>기업 검색</BaseButton>
      </template>
    </PageHeader>
    <BaseCard as="div">
      <div v-if="!favorites.length" class="empty">
        <Star :size="30" aria-hidden="true"/>
        <strong>아직 관심 기업이 없어요.</strong>
        <p>기업 화면에서 별을 눌러 관심 기업을 등록해 보세요.</p>
      </div>
      <template v-else>
        <div class="tools">
          <SearchField ref="search" v-model="query" label="관심 기업 검색" placeholder="기업명, 종목코드, 고유번호로 검색" @enter="openFirst"/>
          <BaseButton v-if="canViewMarket" class="market" @click="emit('market')">
            <CalendarDays :size="17" aria-hidden="true"/>관심 공시 모아보기
          </BaseButton>
        </div>
        <div v-if="!matches.length" class="empty" role="status">
          <strong>검색한 관심 기업이 없어요.</strong>
          <button type="button" class="btn" @click="clearSearch">전체 보기</button>
        </div>
        <ul v-else>
          <li v-for="(company, index) in matches" :key="company.companyId">
            <button type="button" class="entry" :ref="el => bindEntry(company.companyId, el)"
              @click="emit('select', company, mode)">
              <CompanyMark :company="company" small/>
              <span class="identity">
                <strong>{{ company.name }}</strong>
                <span v-if="company.code || company.corpCode" class="codes">
                  <span v-if="company.code">종목코드 {{ company.code }}</span>
                  <span v-if="company.corpCode">고유번호 {{ company.corpCode }}</span>
                </span>
              </span>
              <span v-if="company.sector || company.address" class="info">{{ company.sector || company.address }}</span>
            </button>
            <button type="button" class="remove" @click="remove(company, index)"
              :aria-label="[company.name, company.corpCode || company.code, '관심 해제'].filter(Boolean).join(' ')">
              <StarOff :size="15" aria-hidden="true"/>관심 해제
            </button>
          </li>
        </ul>
      </template>
    </BaseCard>
  </main>
</template>

<style scoped>
.favorites-page{--pad:var(--card-pad);overflow-wrap:anywhere}
.tools,.codes{display:flex;align-items:center;gap:10px}
.tools{padding:20px var(--pad);border-bottom:1px solid var(--line)}
.market{color:var(--accent);font-weight:650}
ul{margin:0;padding:0;list-style:none}
li{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:center;padding-right:var(--pad)}
li+li{border-top:1px solid var(--line)}
.entry{width:100%;display:grid;align-items:center;grid-template-columns:auto minmax(0,1fr) minmax(0,38%);
  gap:16px;padding:18px var(--pad);text-align:left}
.entry:is(:hover,:focus-visible){background:var(--page)}
.entry:is(:hover,:focus-visible) strong{color:var(--accent)}
li:last-child .entry{border-bottom-left-radius:15px}
.identity strong{font-size:17px}
.codes,.info,.remove{font-size:13px;color:var(--muted)}
.codes{margin-top:3px;flex-wrap:wrap;gap:2px 12px;font-variant-numeric:tabular-nums}
.info{text-align:right}
.remove{display:flex;align-items:center;justify-content:center;gap:6px;min-height:36px;padding:0 10px;
  border:1px solid var(--line);border-radius:9px;white-space:nowrap;font-weight:600}
.remove:is(:hover,:focus-visible){background:var(--page);color:light-dark(#ad303a,#ff98a0);border-color:currentColor}
.empty{display:grid;justify-items:center;gap:10px;padding:64px 18px;text-align:center;color:var(--muted);font-size:14px;text-wrap:balance}
.empty strong{color:var(--ink);font-size:17px}
.empty svg{color:var(--accent)}
@media(max-width:700px){
  .tools{display:grid;grid-template-columns:minmax(0,1fr);padding-block:16px}
  .search-field{flex-basis:100%}
  .market{width:100%}
  .entry{grid-template-columns:auto minmax(0,1fr);gap:4px 12px;padding-block:16px}
  .info{grid-column:2;text-align:left}
  .remove{min-height:40px}
}
@media(max-width:540px){
  .identity strong{font-size:16px}
}
@media(max-width:420px){
  .entry{column-gap:8px;padding-right:8px}
  .codes{font-size:12px}
  .remove{padding-inline:8px}
  .remove svg{display:none}
}
</style>
