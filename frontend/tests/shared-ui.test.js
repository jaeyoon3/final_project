import assert from 'node:assert/strict'
import test from 'node:test'
import { effectScope, nextTick, ref } from 'vue'
import { useDocumentSearch } from '../src/composables/useDocumentSearch.js'
import { useDocumentSelection } from '../src/composables/useDocumentSelection.js'
import { useFavorites } from '../src/composables/useFavorites.js'
import { useTheme } from '../src/composables/useTheme.js'

function preferences(t) {
  const saved = new Map()
  globalThis.localStorage = { getItem: k => saved.get(k), setItem: (k,v) => saved.set(k,v) }
  const scope = effectScope()
  t.after(() => {
    scope.stop()
    delete globalThis.localStorage
  })
  return scope
}

test('same-name favorites are isolated by legal ID and by signed-in member', async t => {
  const scope = preferences(t)
  const account = ref(1)
  const {setFavorite, favorites} = scope.run(() => useFavorites(account, [], 'api'))
  const a = {companyId: 1, name: '대원산업'}, b = {...a, companyId: 2}
  setFavorite(a, true)
  setFavorite(b, true)
  setFavorite(a, false)
  setFavorite(a, false)
  assert.deepEqual(favorites.value.map(c=>c.companyId), [2])
  account.value = 2
  await nextTick()
  assert.equal(favorites.value.length, 0)
  setFavorite(a, true)
  account.value = 1
  await nextTick()
  assert.deepEqual(favorites.value.map(c=>c.companyId), [2])
  account.value = null
  await nextTick()
  setFavorite(a, true)
  assert.equal(favorites.value.length, 0)
})

test('dark mode waits for the Vue update and removes transition styling on completion', async t => {
  const scope = preferences(t), classes = new Set()
  let completed
  globalThis.matchMedia = () => ({matches:false})
  globalThis.document = {
    documentElement: {classList:{
      toggle: (key, on) => on ? classes.add(key) : classes.delete(key),
      add: key => classes.add(key), remove: key => classes.delete(key),
    }},
    startViewTransition(update) {
      completed = update()
      return {ready: completed, finished: completed}
    },
  }
  t.after(() => { delete globalThis.document; delete globalThis.matchMedia })
  const theme = scope.run(useTheme)
  theme.toggleTheme()
  await completed
  await nextTick()
  assert.ok(classes.has('dark'))
  assert.ok(!classes.has('theme-snapshot'))
  globalThis.matchMedia = () => ({matches:true})
  theme.toggleTheme()
  await nextTick()
  assert.ok(!classes.has('dark'))
})

test('filtering documents preserves selection order and reports removed PDF references', () => {
  const docs = [{documentId:1,fileName:'경력.PDF'},{documentId:2,fileName:'Portfolio.pdf'}]
  const rows = ref(docs)
  const {search, filtered} = useDocumentSearch(rows)
  const {draft, missing, remove} = useDocumentSelection(rows, [docs[1], docs[0]])
  search.value = ' 경력.pdf '.normalize('NFD')
  assert.deepEqual(filtered.value.map(d=>d.documentId), [1])
  assert.deepEqual(draft.value.map(d=>d.documentId), [2,1])
  rows.value = [docs[0]]
  assert.equal(missing.value, true)
  remove(2)
  assert.equal(missing.value, false)
  assert.equal(draft.value[0].fileName, '경력.PDF')
})
