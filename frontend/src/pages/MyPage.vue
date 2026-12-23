<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { BriefcaseBusiness, Files } from 'lucide-vue-next'
import PageHeader from '../components/common/PageHeader.vue'
import BaseCard from '../components/common/BaseCard.vue'
import ProfileCard from '../components/account/ProfileCard.vue'
import MyApplications from '../components/application/MyApplications.vue'
import MyDocuments from '../components/documents/MyDocuments.vue'

const props = defineProps({
  user: { type: Object, required: true },
  library: { type: Object, required: true },
  accountMenu: { type: Object, required: true },
  expiresAt: Number,
  busy: Boolean,
})
const emit = defineEmits(['open', 'extend', 'logout', 'google'])
const title = ref(null), section = ref('history'), pending = ref(false)
const locked = computed(() => props.busy || pending.value)
watch(() => props.user.userId, () => {
  section.value = 'history'
  pending.value = false
}, { flush:'sync' })
onMounted(() => title.value.focus({ preventScroll:true }))
</script>

<template>
  <main class="shell my-page">
    <PageHeader ref="title" title="마이페이지"/>
    <div class="layout">
      <ProfileCard :key="user.userId" :user="user" :account-menu="accountMenu" :expires-at="expiresAt"
        :disabled="locked" @pending="pending = $event" @edit="section = 'history'"
        @extend="emit('extend')" @logout="emit('logout')" @google="emit('google')"/>
      <BaseCard as="div" class="workspace">
        <div class="sections" role="group" aria-label="마이페이지 메뉴">
          <button type="button" :aria-pressed="section === 'history'" @click="section = 'history'">
            <BriefcaseBusiness :size="18" aria-hidden="true"/>지원 이력
          </button>
          <button type="button" :aria-pressed="section === 'documents'" @click="section = 'documents'">
            <Files :size="18" aria-hidden="true"/>내 문서
          </button>
        </div>
        <MyApplications v-if="section === 'history'" :key="user.userId" embedded :library="library" :disabled="locked"
          @open="(row, guideId) => emit('open', row, guideId)"/>
        <MyDocuments v-else :key="user.userId" :library="library" :disabled="locked"/>
      </BaseCard>
    </div>
  </main>
</template>

<style scoped>
.my-page { overflow-wrap:anywhere; }
.layout { display:grid; align-items:start; grid-template-columns:minmax(320px, 31%) minmax(0, 1fr); gap:24px; }
.workspace { min-width:0; margin-bottom:40px; }
.sections { display:flex; gap:26px; border-bottom:1px solid var(--line); padding:0 24px; }
.sections button { display:flex; align-items:center; justify-content:center; gap:8px; min-height:60px;
  color:var(--muted); font-size:16px; font-weight:650; border-bottom:3px solid transparent; padding:3px 2px 0; }
.sections button:hover { color:var(--ink); }
.sections button[aria-pressed=true] { color:var(--accent); border-color:currentColor; }
.sections svg { flex:none; }
@media(max-width:900px) {
  .layout { grid-template-columns:minmax(0,1fr); gap:16px; }
}
@media(max-width:620px) {
  .sections { padding:0 16px; gap:18px; }
  .sections button { min-height:52px; font-size:15px; }
}
</style>
