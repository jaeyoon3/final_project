<script setup>
import { computed, ref } from 'vue'
import { Star, ChevronDown, BriefcaseBusiness } from 'lucide-vue-next'
import PageHeader from '../common/PageHeader.vue'
import BackButton from '../common/BackButton.vue'
import BaseButton from '../common/BaseButton.vue'
import CompanyMark from './CompanyMark.vue'

const props = defineProps({ company: Object, backLabel: String, sample: Boolean, starred: Boolean, busy: Boolean })
const emit = defineEmits(['back','search','favorite','prepare'])
const title = ref(null)
defineExpose({ focus: () => title.value?.focus({ preventScroll: true }) })
const metadata = computed(() => {
  const {code, corpCode, market, sector, address} = props.company
  return [code || corpCode, market, sector || address].filter(Boolean).join('   ·   ')
})
</script>

<template>
  <PageHeader ref="title" class="company">
    <template v-if="backLabel" #navigation>
      <BackButton @click="emit('back')">{{backLabel}}</BackButton>
    </template>
    <template #leading>
      <span v-if="sample" class="badge" :style="{background:company.brand}">{{company.short}}</span>
      <CompanyMark v-else :company="company"/>
    </template>
    <template #title>
      <button @click="emit('search')">{{company.name}}<ChevronDown :size="20"/></button>
    </template>
    <template #subtitle><p>{{metadata || '기업 공시'}}</p></template>
    <template #actions>
      <BaseButton class="star" :aria-pressed="starred" :aria-label="starred?'관심 기업 해제':'관심 기업 등록'" @click="emit('favorite',company)">
        <Star :size="17" :fill="starred?'#ffbe37':'none'" :color="starred?'#eb9f0d':'currentColor'"/>
        <span>{{starred?'관심 등록됨':'관심 등록'}}</span>
      </BaseButton>
      <BaseButton primary :disabled="busy" @click="emit('prepare')"><BriefcaseBusiness :size="17"/>지원 준비</BaseButton>
    </template>
  </PageHeader>
</template>
