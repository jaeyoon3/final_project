<script setup>
import { ref, watch, onMounted, onUnmounted } from 'vue'
import { samples } from '@catalog'
import { demo as sampleOnly } from './config/deployment.js'
import { explorePath, favoritesPath, profilePath } from './router/companyNavigation.js'
import { useAppNavigation } from './composables/useAppNavigation.js'
import { useFavorites } from './composables/useFavorites.js'
import AppHeader from './components/common/AppHeader.vue'
import Account from './components/account/Account.vue'
import MyApplications from './components/application/MyApplications.vue'
import CompanySearch from './components/company/CompanySearch.vue'
import MyPage from './pages/MyPage.vue'
import Landing from './pages/Landing.vue'
import FavoritesPage from './pages/FavoritesPage.vue'
import ExplorePage from './pages/ExplorePage.vue'
import CompanyPage from './pages/CompanyPage.vue'
import GuideLoading from './components/guide/GuideLoading.vue'

// The primitive binding lets Vue and Rollup remove account UI from the offline Pages build.
const demo = sampleOnly === true
const sample = samples.length > 0
const account = ref(null), accountMenu = ref(null)
const { mode, page, company, modal, guidePage, opening, activeTab, backLabel, showMarket, isDetail,
  libraryPage, library, go, selectCompany, showLibrary, openApplication, leaveGuide, back,
} = useAppNavigation(account, accountMenu, samples)
const { libraryList, libraryBusy, libraryState, libraryNotice, guideAddress } = library
const { favorites, warning, isFavorite, setFavorite } = useFavorites(account, samples, mode)
const onlyStars = ref(false), marketSummary = ref({total:null, loading:true})
watch(account, () => { onlyStars.value = false })
watch(showMarket, visible => { if (!visible) onlyStars.value = false })

function withLogin(message, action) {
  if (demo || sample || account.value) return action()
  modal.value = ''
  accountMenu.value.requestLogin(message, action)
}
function openFavorites() {
  withLogin('로그인하면 저장한 관심 기업을 볼 수 있어요.', () => go(favoritesPath))
}
function explore(filtered = false) {
  go(explorePath)
  onlyStars.value = filtered
}
function filterFavorites() {
  withLogin('로그인하면 관심 기업의 공시만 모아 볼 수 있어요.', () => {
    if (page.value === explorePath) onlyStars.value = true
  })
}
function toggleFavorite(row) {
  const add = !isFavorite(row.companyId)
  withLogin(`로그인하면 ${row.name} 관심 등록을 완료해요.`, () => {
    if (company.value?.companyId === row.companyId) setFavorite(row, add)
  })
}
function prepare(row) {
  withLogin(`로그인하면 ${row.name} 지원 준비를 이어서 할 수 있어요. 내 PDF를 저장하고 다음 지원에도 사용할 수 있습니다.`, () => {
    if (company.value?.companyId === row.companyId) modal.value = 'guide'
  })
}
function shortcut(event) {
  if (!modal.value && event.key === '/' && !event.ctrlKey && !event.metaKey && !event.target.matches('input,textarea,select')) {
    event.preventDefault()
    modal.value = 'search'
  }
}
onMounted(() => window.addEventListener('keydown', shortcut))
onUnmounted(() => window.removeEventListener('keydown', shortcut))
</script>

<template>
  <AppHeader :active-tab="activeTab" :favorite-count="favorites.length" :show-guides="!!account && !demo && !sample"
    @home="go()" @explore="explore()" @favorites="openFavorites" @guides="showLibrary()" @search="modal='search'">
    <Account v-if="!demo" ref="accountMenu" @identity="account=$event" @profile="go(profilePath)" />
  </AppHeader>

  <p v-if="warning" class="shell notice" role="status">{{ warning }}</p>
  <MyPage v-if="!demo && page===profilePath && account && accountMenu?.user" :user="accountMenu.user" :library="accountMenu.library"
    :account-menu="accountMenu" :expires-at="accountMenu.expiresAt" :busy="accountMenu.busy" @open="openApplication"
    @extend="accountMenu.extend()" @logout="accountMenu.logout()" @google="accountMenu.open()"/>

  <FavoritesPage v-if="activeTab===favoritesPath" v-show="page===favoritesPath" :key="account"
    :favorites="favorites" :mode="mode" :allow-market="!demo && !sample"
    @select="selectCompany" @remove="setFavorite($event,false)" @search="modal='search'" @market="explore(true)"/>

  <template v-if="libraryPage && account && !demo && !sample">
    <GuideLoading v-if="libraryBusy"/>
    <MyApplications v-else-if="!guidePage" ref="libraryList" :key="account" :library="accountMenu.library"
      :disabled="modal==='guide'" :state="libraryState" :message="libraryNotice" @state="libraryState=$event"
      @open="openApplication" @new="modal='search'"/>
  </template>

  <Landing v-if="!page && !company" v-bind="marketSummary" @explore="explore()"/>

  <ExplorePage v-if="!demo && showMarket" :active="page===explorePath" :home="!page && !company" :favorites="favorites"
    :signed-in="!!account" :only-stars="onlyStars" @filter="filterFavorites" @all="onlyStars=false"
    @select="selectCompany" @summary="marketSummary=$event" @search="modal='search'" @favorites="openFavorites"/>

  <CompanyPage v-if="company" :key="company.companyId" :selection="company" :sample="sample" :visible="isDetail"
    :account="account" :account-menu="accountMenu" :back-label="backLabel" :starred="isFavorite(company.companyId)"
    v-model:modal="modal" :opening="opening" @back="back" @favorite="toggleFavorite" @prepare="prepare"
    @list="showLibrary" @leave="leaveGuide" @view="guideAddress" @page="guidePage=$event"/>

  <CompanySearch v-if="modal==='search'" :samples="samples" :initial-mode="mode" :favorites="favorites"
    @select="selectCompany" @close="modal=''"/>
</template>
