<script setup>
import { nextTick, ref, watch } from 'vue'
import { sampleFilings } from '@catalog'
import { demo } from '../config/deployment.js'
import { useCompanyDisclosures } from '../composables/useCompanyDisclosures.js'
import { useFilingFilters } from '../composables/useFilingFilters.js'
import Activity from '../components/company/Activity.vue'
import CompanyHeader from '../components/company/CompanyHeader.vue'
import DisclosureStatus from '../components/company/DisclosureStatus.vue'
import Changes from '../components/company/Changes.vue'
import FilingList from '../components/company/FilingList.vue'
import FilingDialog from '../components/company/FilingDialog.vue'
import Guide from '../components/application/Guide.vue'
import BaseCard from '../components/common/BaseCard.vue'
import LoadingSkeleton from '../components/common/LoadingSkeleton.vue'
import ReportLoading from '../components/company/ReportLoading.vue'

const props = defineProps({
  selection: Object, sample: Boolean, starred: Boolean, backLabel: String, visible: Boolean,
  account: Number, accountMenu: Object, opening: Object,
})
const emit = defineEmits(['back','favorite','prepare','list','leave','view','page'])
const modal = defineModel('modal', {type:String})
const disclosures = useCompanyDisclosures(props.selection, props.sample ? sampleFilings : null)
const { company, year, years, busy, calendar, calendarBusy, loadingYear, rows, detail, unverified, loadYear, chooseYear } = disclosures
const filters = useFilingFilters(rows, year)
const { period, subset, selected, kind, filter } = filters
const comparison = ref(null), interpretation = ref([])
const header = ref(null), initial = ref(null)
watch(calendar,()=>{comparison.value=null},{flush:'sync'})
watch(comparison,()=>{interpretation.value=[]},{flush:'sync'})
watch(() => props.visible, visible => {
  if (visible) nextTick(() => {
    window.scrollTo({ top: 0, behavior: 'instant' })
    header.value?.focus()
  })
}, { immediate: true })

function openFiling(row) {
  initial.value = row
  modal.value = 'filing'
}
function prepare(row) {
  initial.value = row || selected.value.find(r => r.id === comparison.value?.current?.rceptNo)
    || selected.value.find(r => r.type === '정기보고서' && r.body)
    || selected.value[0] || rows.value[0] || null
  emit('prepare', company.value)
}
</script>

<template>
  <main v-show="visible" class="shell">
    <CompanyHeader ref="header" :company="company" :back-label="backLabel" :sample="sample" :starred="starred" :busy="busy"
      @back="emit('back')" @search="modal='search'" @favorite="emit('favorite',$event)" @prepare="prepare()"/>
    <DisclosureStatus v-if="!demo && !sample" :disclosures="disclosures" @search="modal='search'" @open="openFiling"/>
    <template v-if="sample || loadingYear || (detail && !unverified)">
      <Activity :company-name="company.name" :rows="subset" :year="year" :years="years" :kind="kind" :period="period"
        :loading="loadingYear" :year-disabled="!sample && !detail"
        @year="chooseYear" @pick="period=$event" @clear-kind="filter('')"/>
      <BaseCard v-if="loadingYear" class="pending" aria-hidden="true">
        <LoadingSkeleton class="pending-title" :rows="1"/>
        <ReportLoading/>
      </BaseCard>
      <Changes v-else-if="!demo && !sample && calendar && rows.length" :company-id="company.companyId" :year="year" :calendar="calendar" :rows="rows"
        :account-id="account" :account-menu="accountMenu" @comparison="comparison=$event" @interpreted="interpretation=$event" @prepare="prepare" @refresh="loadYear(true)"/>
      <BaseCard v-if="loadingYear" class="pending" aria-hidden="true">
        <LoadingSkeleton class="pending-title" :rows="1"/>
        <LoadingSkeleton kind="rows" :rows="7"/>
      </BaseCard>
      <FilingList v-else :filters="filters" :can-compare="rows.length>=2" @open="openFiling"/>
    </template>
    <footer v-if="!sample">출처 · 금융감독원 OpenDART　지분공시를 제외한 공시를 제목에 따라 분류합니다.</footer>
  </main>
  <FilingDialog v-if="modal==='filing'" :rows="rows" :initial="initial" :sample="sample" :name="company.name" @close="modal=''" @prepare="prepare"/>
  <Guide v-if="modal==='guide' && (demo || sample || account)" :key="company.companyId+'-'+account"
    @list="emit('list',$event)" @company="emit('leave',true)" @view="(app,id)=>emit('view',app,id)"
    :opening="opening" @page="emit('page',$event)" :company-id="company.companyId" :year="year" :library="demo||sample?null:accountMenu.library"
    :comparison="comparison" :interpretation="interpretation" :loading="calendarBusy" :rows="rows" :initial="opening ? null : initial" :name="company.name" @close="emit('leave')">
    <template v-if="!demo && account && accountMenu" #session>
      <div class="renew" role="status" v-if="accountMenu.feedback || (accountMenu.remaining>0 && accountMenu.remaining<=5)">
        <template v-if="accountMenu.feedback">{{accountMenu.feedback}}</template>
        <template v-else>로그인 만료까지 {{accountMenu.remaining}}분
          <button type="button" :disabled="accountMenu.busy" @click="accountMenu.extend()">시간 연장</button>
        </template>
      </div>
    </template>
  </Guide>
</template>

<style scoped>
.pending{margin-top:20px;padding:var(--card-pad)}
.pending-title{width:min(56%,350px);height:var(--control-height);align-content:center}
.renew{padding:8px var(--pad);border-bottom:1px solid var(--line);color:var(--ink)}
.renew button{color:var(--accent);font-weight:700;margin-inline-start:12px;min-height:32px}
</style>
