import { computed, ref } from 'vue'

export function useDocumentSearch(rows) {
  const search = ref('')
  const filtered = computed(() => {
    const query = search.value.trim().normalize('NFC').toLowerCase()
    const documents = rows.value ?? []
    if (!query) return documents
    return documents.filter(doc => doc.fileName.normalize('NFC').toLowerCase().includes(query))
  })
  return { search, filtered }
}
