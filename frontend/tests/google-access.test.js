import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRenderer } from 'vue'
import { compileScript, parse } from 'vue/compiler-sfc'

// Exercise the actual SFC setup and unmount hooks without a browser, Google or a server.
const filename = new URL('../src/GoogleAccess.vue', import.meta.url)
const { descriptor } = parse(readFileSync(filename, 'utf8'), { filename: filename.pathname })
const code = compileScript(descriptor, { id: 'google-test' }).content
  .replace(/from ['"](vue|\.\/account\.js)['"]/g, (_, dep) =>
    'from "' + (dep === 'vue' ? import.meta.resolve(dep) : new URL(dep, filename).href) + '"')
const { default: component } = await import('data:text/javascript;base64,' + Buffer.from(code).toString('base64'))
component.render = () => null
const renderer = createRenderer({
  insert() {}, remove() {}, createComment: () => ({}), parentNode() {}, nextSibling() {},
})
const tick = () => new Promise(resolve => setImmediate(resolve))
const fake = (body, status = 200) => ({ status, json: async () => body })
const local = { protocol: 'http:', hostname: 'localhost' }

async function mount(t, { session = {}, linking = false, enabled = true, location = local } = {}) {
  const calls = [], challenges = [], events = []
  globalThis.location = location
  globalThis.window = { google: { accounts: { id: {
    initialize: options => challenges.push(options), renderButton() {},
  } } } }
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    if (url.endsWith('/config')) return fake({ clientId: enabled ? 'local-client' : null })
    assert.equal(options.method, 'POST')
    assert.equal(options.headers['X-Career-Google'], '1')
    assert.equal(options.credentials, 'same-origin')
    if (url.endsWith('/challenge')) return fake({ nonce: 'n' + calls.length })
    assert.equal(url, '/api/auth/google')
    assert.deepEqual(JSON.parse(options.body), { credential: 'fixture' })
    return fake({ fromServer: true })
  }
  const app = renderer.createApp(component, {
    session, linking, onSignedIn: profile => events.push(profile), onLinked: () => events.push('linked'),
  })
  const vm = app.mount({}).$.setupState
  let closed = false
  function close() { if (!closed) app.unmount(); closed = true }
  t.after(() => { close(); delete globalThis.location; delete globalThis.window; delete globalThis.fetch })
  await tick()
  vm.button = { clientWidth: 300 }
  return { vm, calls, challenges, events, close }
}

test('Google stays hidden when disabled, and file and GitHub Pages make no requests', async t => {
  for (const location of [local, { protocol: 'file:' }, { protocol: 'https:', hostname: 'demo.github.io' }]) {
    const { vm, calls, close } = await mount(t, { enabled: false, location })
    assert.equal(vm.state, 'hidden')
    assert.equal(calls.length, location === local ? 1 : 0)
    close()
  }
})

test('retry requests a fresh nonce, ignores the earlier callback, and accepts only the server response', async t => {
  const session = { acceptLogin: async response => {
    assert.deepEqual(response, { fromServer: true })
    return { userId: 5 }
  } }
  const { vm, calls, challenges, events } = await mount(t, { session })
  assert.equal(challenges.length, 0)
  await vm.start()
  await vm.start()
  assert.notEqual(challenges[0].nonce, challenges[1].nonce)
  challenges[0].callback({ credential: 'old' })
  assert.equal(calls.length, 3)
  challenges[1].callback({ credential: 'fixture' })
  await tick()
  assert.deepEqual(events, [{ userId: 5 }])
})

test('link waits for the local password, clears it and calls the authenticated session', async t => {
  const session = { linkGoogle: async (proof, password, signal) => {
    assert.equal(proof, 'fixture')
    assert.equal(password, 'local-test')
    assert.equal(signal.aborted, false)
  } }
  const { vm, challenges, events } = await mount(t, { session, linking: true })
  await vm.start()
  challenges[0].callback({ credential: 'fixture' })
  await tick()
  assert.equal(vm.state, 'confirm')
  assert.deepEqual(events, [])
  vm.password = { value: 'local-test' }
  await vm.submit()
  assert.equal(vm.password.value, '')
  assert.deepEqual(events, ['linked'])
})

test('a late Google popup callback cannot sign in after the dialog closes', async t => {
  const { vm, calls, challenges, close } = await mount(t)
  await vm.start()
  close()
  challenges[0].callback({ credential: 'fixture' })
  assert.equal(calls.at(-1).options.signal.aborted, true)
  assert.equal(calls.length, 2)
})
