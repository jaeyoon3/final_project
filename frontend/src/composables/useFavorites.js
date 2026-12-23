import { computed, ref, watch } from 'vue'
import { readStored, saveStored } from '../domain/storage.js'

const scope = import.meta.env?.VITE_STORAGE_SCOPE || (import.meta.env?.DEV ? 'dev' : 'service')

export function useFavorites(account, samples, mode) {
  const favorites = ref([])
  const practice = []
  const warning = ref('')
  const key = computed(() => account.value ? `forest-stars-${scope}-${mode}-${account.value}` : null)
  watch(key, current => {
    warning.value = ''
    if (!current) {
      favorites.value = samples.length ? practice : []
      return
    }
    const list = readStored(current, [])
    const valid = Array.isArray(list) ? list.filter(item => item?.mode === mode) : []
    favorites.value = samples.length
      ? samples.filter(s => valid.some(row => row.companyId === s.companyId)).map(s => ({ ...s, mode }))
      : valid.filter(row => Number.isSafeInteger(row.companyId) && row.name)
  }, { immediate: true })

  const position = id => favorites.value.findIndex(item => item.companyId === id)
  const isFavorite = id => position(id) >= 0
  function setFavorite(company, enabled) {
    if (!key.value && !samples.length) return
    const index = position(company.companyId)
    if (enabled === (index >= 0)) return
    if (enabled) favorites.value.push({ ...company, mode })
    else favorites.value.splice(index, 1)
    warning.value = key.value && !saveStored(key.value, favorites.value)
      ? '관심 기업 변경이 이 탭에서만 유지됩니다.' : ''
  }

  return { favorites, warning, isFavorite, setFavorite }
}
