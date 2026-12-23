import test from 'node:test'
import assert from 'node:assert/strict'
import { vCompanyScroll } from '../src/directives/companyScroll.js'

function mount(t, width, textWidth) {
  const text = { offsetWidth: textWidth }
  const props = new Map()
  const el = {
    clientWidth: width,
    firstElementChild: text,
    style: {
      setProperty: (key, value) => props.set(key, value),
      removeProperty: key => props.delete(key),
    },
  }
  const observed = new Set()
  let resize
  const original = globalThis.ResizeObserver
  globalThis.ResizeObserver = class {
    constructor(callback) { resize = callback }
    observe(target) { observed.add(target) }
    disconnect() { observed.clear() }
  }
  t.after(() => {
    if (original === undefined) delete globalThis.ResizeObserver
    else globalThis.ResizeObserver = original
  })
  vCompanyScroll.mounted(el)
  assert.ok(observed.has(el) && observed.has(text))
  return { el, text, props, observed, resize }
}

test('short and exact-fit names stay still, narrowing and widening the column updates the scroll', t => {
  const { el, props, resize } = mount(t, 180, 150)
  assert.equal(props.has('--name-shift'), false)
  assert.equal(props.has('--name-duration'), false)
  el.clientWidth = 110
  resize([{ target: el }])
  assert.equal(props.get('--name-shift'), '-40px')
  assert.match(props.get('--name-duration'), /^\d+(\.\d+)?s$/)
  assert.ok(parseFloat(props.get('--name-duration')) > 0)
  el.clientWidth = 0
  resize([{ target: el }])
  assert.equal(props.has('--name-shift'), false)
  el.clientWidth = 130
  resize([{ target: el }])
  assert.equal(props.get('--name-shift'), '-20px')
  el.clientWidth = 150
  resize([{ target: el }])
  assert.equal(props.has('--name-shift'), false)
  assert.equal(props.has('--name-duration'), false)
  vCompanyScroll.unmounted(el)
})

test('text width changes adjust the overflow and unmount disconnects both observations', t => {
  const { el, text, props, observed, resize } = mount(t, 160, 270)
  assert.equal(props.get('--name-shift'), '-110px')
  text.offsetWidth = 215
  resize([{ target: text }])
  assert.equal(props.get('--name-shift'), '-55px')
  text.offsetWidth = 90
  resize([{ target: text }])
  assert.equal(props.has('--name-shift'), false)
  assert.equal(props.has('--name-duration'), false)
  vCompanyScroll.unmounted(el)
  assert.equal(observed.size, 0)
})
