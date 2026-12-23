import assert from 'node:assert/strict'
import test from 'node:test'
import { createSSRApp, effectScope, ref } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { useDisclosureFeedback } from '../src/composables/useDisclosureFeedback.js'
import { vueModule } from './vue-module.js'

const { default:DisclosureStatus } = await import(vueModule(new URL('../src/components/company/DisclosureStatus.vue',import.meta.url)))
const render = disclosures => renderToString(createSSRApp(DisclosureStatus,{disclosures}))

function fixture(t) {
  t.mock.timers.enable({ apis:['setTimeout'] })
  const state = {
    busy:ref(false), calendarBusy:ref(false), year:ref(2025), notice:ref(''), noticeError:ref(false),
    checked:ref(false), recent:ref(null), calendar:ref({year:2025}), hasCode:ref(true),
    detail:ref({}), calendarError:ref(''), calendarNotice:ref('목록을 확인하지 못했어요.'),
  }
  const scope = effectScope()
  t.after(() => scope.stop())
  const message = scope.run(() => useDisclosureFeedback(state))
  function check(rows) {
    state.calendarBusy.value = true
    state.checked.value = false
    state.recent.value = rows
    state.checked.value = true
    state.calendarBusy.value = false
  }
  return { state, message, check, scope }
}

test('a repeated report confirmation restarts its full timeout even as the calendar reloads', t => {
  const { state, message } = fixture(t)
  function refresh() {
    state.busy.value = true
    state.notice.value = ''
    state.calendarBusy.value = true
    state.notice.value = '최근 24시간 안에 확인한 정기보고서입니다.'
    state.busy.value = false
    state.calendarBusy.value = false
  }
  refresh()
  t.mock.timers.tick(3000)
  refresh()
  t.mock.timers.tick(3999)
  assert.equal(message.value, state.notice.value)
  t.mock.timers.tick(1)
  assert.equal(message.value, '')
  refresh()
  assert.equal(message.value, state.notice.value)
})

test('the latest message replaces the previous one, resets on identical checks and clears with the view', t => {
  const { state, message, check, scope } = fixture(t)
  state.notice.value = '정기보고서 확인을 마쳤습니다.'
  t.mock.timers.tick(3000)
  check([])
  t.mock.timers.tick(3000)
  assert.match(message.value, /새로 접수된 공시가 없습니다/)
  check([])
  t.mock.timers.tick(3999)
  assert.match(message.value, /새로 접수된 공시가 없습니다/)
  t.mock.timers.tick(1)
  assert.equal(message.value, '')
  check(null)
  assert.match(message.value, /목록을 불러왔습니다/)
  state.year.value++
  assert.equal(message.value, '')
  check([])
  scope.stop()
  assert.equal(message.value, '')
  state.notice.value = '늦은 응답'
  assert.equal(message.value, '')
})

test('failures, retry actions and clickable new filings do not expire with a confirmation', async t => {
  const { state, message, check } = fixture(t)
  check([])
  state.noticeError.value = true
  state.notice.value = '정기보고서 갱신에 실패했습니다.'
  state.calendarError.value = 503
  t.mock.timers.tick(5000)
  assert.equal(message.value, '')
  const failed = await render(state)
  assert.match(failed, /정기보고서 갱신에 실패했습니다/)
  assert.match(failed, /목록을 확인하지 못했어요/)
  assert.match(failed, /다시 확인/)

  state.calendarError.value = ''
  check([{id:'20251114000321', date:'2025-11-14', title:'분기보고서 (2025.09)'}])
  t.mock.timers.tick(5000)
  assert.equal(message.value, '')
  const updated = await render(state)
  assert.match(updated, /공시 1건이 추가됐습니다/)
  assert.match(updated, /<button[^>]*>2025-11-14 · 분기보고서/)
  assert.match(updated, /정기보고서 갱신에 실패했습니다/)
})
