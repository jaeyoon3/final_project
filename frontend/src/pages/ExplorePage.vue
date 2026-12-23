<script setup>
import { ref, watch, nextTick } from 'vue'
import { Search, ChevronRight, Star } from 'lucide-vue-next'
import { demo } from '../config/deployment.js'
import PageHeader from '../components/common/PageHeader.vue'
import Market from '../components/market/Market.vue'

const props = defineProps({ active: Boolean, home: Boolean, favorites: Array, signedIn: Boolean, onlyStars: Boolean })
const emit = defineEmits(['summary','select','search','favorites','filter','all'])
const title = ref(null)
watch(() => props.active, active => {
  if (active) nextTick(() => title.value?.focus({ preventScroll: true }))
}, { immediate: true })
</script>

<template>
  <main v-show="active" class="shell">
    <PageHeader ref="title" class="welcome" title="어느 기업에 지원하시나요?" centered>
      <p>기업 공시와 내 포트폴리오를 연결해 자기소개서와 면접을 준비하세요.</p>
      <button class="start-search" @click="emit('search')"><Search :size="19"/>기업명으로 검색<ChevronRight :size="19"/></button>
      <button v-if="favorites.length" class="saved-link" @click="emit('favorites')"><Star :size="16"/>관심 기업에서 선택</button>
    </PageHeader>
    <Market v-if="!demo" :active="active" :home="home" :favorites="favorites" :signed-in="signedIn" :only-stars="onlyStars"
      @summary="emit('summary',$event)" @favorites="emit('filter')" @all="emit('all')"
      @select="(company,mode)=>emit('select',company,mode)" @search="emit('search')"/>
  </main>
</template>
