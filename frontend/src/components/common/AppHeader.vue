<script setup>
import { Search, Moon, Sun, Star, BriefcaseBusiness } from 'lucide-vue-next'
import { explorePath, favoritesPath, guidePath } from '../../router/companyNavigation.js'
import { useTheme } from '../../composables/useTheme.js'

defineProps({ activeTab: String, favoriteCount: Number, showGuides: Boolean })
const emit = defineEmits(['home','explore','favorites','guides','search'])
const { dark, toggleTheme } = useTheme()
</script>

<template>
  <header><div class="shell top">
    <button class="brand" @click="emit('home')" aria-label="JOB초투성이 홈">
      <span class="logo" aria-hidden="true"><i v-for="i in 9" :key="i"></i></span>
      <span class="wordmark"><span class="jobcho-accent">JOB초</span>투성이</span>
    </button>
    <button :class="activeTab===explorePath?'navon':'explore-link'" :aria-current="activeTab===explorePath?'page':null" @click="emit('explore')">기업 탐색</button>
    <button class="navfav" @click="emit('favorites')" aria-label="관심 기업" :aria-current="activeTab===favoritesPath?'page':null"><Star :size="19"/><span>관심 기업</span><b v-if="favoriteCount">{{favoriteCount}}</b></button>
    <button v-if="showGuides" class="my-guides navfav" :aria-current="activeTab===guidePath?'page':null" aria-label="내 지원 가이드" @click="emit('guides')"><BriefcaseBusiness :size="18"/><span>내 지원 가이드</span></button>
    <button class="searchbox" @click="emit('search')" aria-label="기업 검색"><Search :size="18"/><span>기업명 검색</span><kbd>/</kbd></button>
    <button class="icon" @click="toggleTheme" :aria-label="dark?'밝은 화면':'어두운 화면'"><Sun v-if="dark" :size="19"/><Moon v-else :size="19"/></button>
    <slot/>
  </div></header>
</template>

<style scoped>
.wordmark{white-space:nowrap;color:var(--ink)}
.jobcho-accent{color:var(--accent)}
.my-guides svg{display:none}
.navfav[aria-current=page]{height:100%;color:var(--accent);border-bottom:3px solid}
.explore-link{color:var(--muted);font-weight:630}
@media(max-width:760px){.shell .explore-link{display:none}}
@media(max-width:960px){.my-guides svg{display:block}.my-guides span{display:none}.top .my-guides{display:flex}}
@media(max-width:400px){.shell.top:has(.my-guides){gap:8px}}
</style>
