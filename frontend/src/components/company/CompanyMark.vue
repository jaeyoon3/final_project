<script setup>
import { computed } from 'vue'
import { Building2 } from 'lucide-vue-next'
import samsung from '../../assets/brands/samsung.svg'
import naver from '../../assets/brands/naver.svg'
import skhynix from '../../assets/brands/skhynix.svg'
const props = defineProps({ company: { type: Object, required: true }, small: Boolean })
const logo = computed(() => new Map([
  ['00126380', samsung], ['00164779', skhynix], ['00266961', naver],
]).get(props.company.corpCode))
</script>
<template>
  <span aria-hidden="true" class="company-mark" :class="{ small, wordmark: logo, sk: logo === skhynix }">
    <img v-if="logo" :src="logo" alt="" />
    <Building2 v-else :size="small ? 18 : 24"/>
  </span>
</template>
<style scoped>
.company-mark{display:grid;place-items:center;flex:none;width:62px;height:62px;border-radius:15px;color:var(--accent);background:var(--tint)}
.wordmark{width:105px;background:var(--panel);border:1px solid var(--line)}
img{width:78%;height:72%;object-fit:contain;filter:none}
.sk img{filter:brightness(0)}
.dark .company-mark img{filter:brightness(0) invert(1)}
@media(max-width:760px){.company-mark{width:48px;height:48px;border-radius:12px}.wordmark{width:74px}}
@media(max-width:440px){.wordmark{width:60px;height:40px;border-radius:9px}}
.company-mark.small{width:60px;height:38px;border-radius:9px;background:var(--page);border:1px solid var(--line)}
</style>
