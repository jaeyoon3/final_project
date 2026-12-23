import { computed, ref, shallowRef, toRaw, watch } from 'vue'
import {
  emptyRemovals, filingOptions, filingPresets, markRemoved, refreshText, restoredRemovals, suggestedIds, suggestText,
} from '../domain/application/applicationEvidence.js'
import { useEvidenceEditor } from './useEvidenceEditor.js'

const emptySelection = () => ({ ids:[], keywords:[], recentIssues:[] })

export function useApplicationEvidence(props, emit) {
  const options = computed(() => filingOptions(props.rows))
  const available = computed(() => new Map(options.value.map(row => [row.id, row])))
  const selection = shallowRef(props.modelValue || emptySelection())
  const selectedSet = computed(() => new Set(selection.value.ids))
  const rowsFor = ids => ids.map(id => available.value.get(id)).filter(Boolean)
  const selected = computed(() => rowsFor(selection.value.ids))

  // A restored or hand-picked list must not be replaced by a late calendar response.
  const preset = ref(props.modelValue ? null : filingPresets[0])
  const ranked = count => suggestedIds(options.value, props.initial, props.comparison, count)
  const activePreset = computed(() => {
    if (preset.value !== null) return preset.value
    const count = selectedSet.value.size
    if (!filingPresets.includes(count)) return null
    const ids = ranked(count)
    return ids.length === count && ids.every(id => selectedSet.value.has(id)) ? count : null
  })

  const suggestions = ids => suggestText(rowsFor(ids), props.comparison, props.savedInterpretation)
  let restored = !!props.modelValue, frozen = false
  let previous = suggestions(selection.value.ids)
  let removed = restored ? restoredRemovals(selection.value, previous) : emptyRemovals()
  const editor = useEvidenceEditor(selection, (name, list, replaced) => {
    if (replaced && !list.includes(replaced)) markRemoved(removed, name, replaced)
    publish({ ...selection.value, [name]:list })
  })
  function publish(next) {
    // Parent renders may recreate the rows without changing the selection.
    if (props.modelValue && ['ids','keywords','recentIssues'].every(name =>
      next[name].length === selection.value[name].length && next[name].every((v,i) => v === selection.value[name][i]))) return
    selection.value = next
    emit('update:modelValue', next)
  }
  function update(ids) {
    const next = suggestions(ids)
    const text = refreshText(selection.value, previous, next, removed)
    previous = next
    publish({ ids, ...text })
  }
  function refreshSelection() {
    update(preset.value === null ? selection.value.ids : ranked(preset.value))
  }
  function applyPreset(count) {
    restored = frozen = false
    preset.value = count
    refreshSelection()
  }
  function select(ids) {
    if (!editor.commitDraft()) return
    preset.value = null
    restored = false
    update(ids)
  }
  function freeze() {
    frozen = true
  }

  const expanded = ref(false)
  watch(() => props.modelValue, next => {
    if (toRaw(next) === toRaw(selection.value)) return
    frozen = false
    editor.cancel()
    expanded.value = false
    preset.value = next ? null : filingPresets[0]
    restored = !!next
    selection.value = next || emptySelection()
    if (next) {
      previous = suggestions(next.ids)
      removed = restoredRemovals(next, previous)
    } else {
      removed = emptyRemovals()
      refreshSelection()
    }
  })
  watch([options, () => props.initial, () => props.savedInterpretation, () => props.comparison], () => {
    if (restored) {
      previous = suggestions(selection.value.ids)
      removed = restoredRemovals(selection.value, previous)
    } else if (!frozen) refreshSelection()
  }, { immediate:true })

  return { options, rowsFor, selection, selectedSet, selected, preset, activePreset, editor, expanded, applyPreset, select, freeze }
}
