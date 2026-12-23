import { nextTick, ref } from 'vue'
import { editEntry } from '../domain/application/applicationEvidence.js'

// Keywords and recent issues share a single draft. Never replace an invalid draft on a selection change.
export function useEvidenceEditor(value, change) {
  const editor = ref(null), draft = ref(''), editing = ref(null), field = ref(''), error = ref('')

  function start(name, item = null) {
    if (field.value && !commitDraft()) return
    field.value = name
    editing.value = item
    draft.value = item || ''
    nextTick(() => editor.value?.focus())
  }
  function cancel() {
    draft.value = error.value = field.value = ''
    editing.value = null
  }
  function remove(name, item) {
    if (editing.value === item && field.value === name) cancel()
    change(name, value.value[name].filter(s => s !== item), item)
  }
  function commitDraft() {
    const name = field.value
    if (!name || (!draft.value.trim() && !editing.value)) {
      cancel()
      return true
    }
    try {
      const list = editEntry(value.value[name], name, draft.value, editing.value)
      change(name, list, editing.value)
      cancel()
      return true
    } catch (err) {
      error.value = err.message
      nextTick(() => editor.value?.focus())
      return false
    }
  }
  function editorKey(event) {
    if (event.isComposing || event.keyCode === 229) return
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault()
      commitDraft()
    }
    if (event.key === 'Escape') {
      event.preventDefault()
      cancel()
    }
  }

  return { editor, draft, editing, field, error, start, cancel, remove, commitDraft, editorKey }
}
