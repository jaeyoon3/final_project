import { computed, ref } from 'vue'

// Preserve selection order when the list is filtered or refreshed.
export function useDocumentSelection(rows, initial) {
  const ids = ref(initial.map(doc => doc.documentId))
  const index = computed(() => new Map(rows.value?.map(doc => [doc.documentId, doc])))
  const draft = computed(() => ids.value.map(id =>
    index.value.get(id) ?? { documentId: id, fileName: '목록에 없는 문서' }
  ))
  const missing = computed(() => !!rows.value && ids.value.some(id => !index.value.has(id)))
  function remove(id) {
    ids.value = ids.value.filter(value => value !== id)
  }
  return { ids, index, draft, missing, remove }
}
