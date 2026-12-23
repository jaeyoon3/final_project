import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { AccountError } from '../api/account.js'

export function useAccountActions(account, form) {
  const { user, session, retryRestore, flash } = account
  const { dialog, error, notice } = form
  const busy = ref(false), restoring = ref(false)
  let controller

  // Account restoration, logout and renewal persist when the dialog is closed.
  function cancelDialogAction() {
    if (controller?.action === 'submit' || controller?.action === 'me') controller.abort()
  }

  function signedIn(profile) {
    user.value = profile
    flash(session.persisted ? '' : '브라우저에서 저장을 차단해 새로고침하면 다시 로그인해야 해요.')
    const resume = form.afterLogin
    cancelDialogAction()
    form.close()
    // Restore the member's own favorites before applying a queued action.
    if (resume) nextTick(() => {
      if (user.value?.userId === profile.userId) resume()
    })
  }

  async function perform(action, signal) {
    if (action === 'restore') {
      user.value = await session.restore(signal)
      if (form.afterLogin && user.value && dialog.value?.open) signedIn(user.value)
      retryRestore.value = false
    } else if (action === 'extend') {
      await account.extend(signal)
    } else if (action === 'logout') {
      form.clearIntent()
      user.value = null
      retryRestore.value = false
      await session.logout(signal)
      if (dialog.value?.open) notice.value = '로그아웃했습니다.'
      else flash('로그아웃했어요.')
    } else if (action === 'me') {
      user.value = await session.me(signal)
    } else if (action === 'submit') {
      const profile = await form.submit(session, signal)
      if (profile) signedIn(profile)
    }
  }

  function failed(action, err) {
    if (action === 'restore') {
      retryRestore.value = session.persisted
      if (retryRestore.value) return
    }
    if (!dialog.value?.open) {
      if (action === 'extend' && user.value) {
        flash('로그인을 연장하지 못했어요. 연결을 확인하고 다시 시도해 주세요.')
        // The server may already have revoked the token before a timeout.
        nextTick(() => { if (user.value) run('me') })
      }
      if (action === 'logout') flash('기기에서 로그아웃했어요. 서버 연결을 확인해 주세요.')
      return
    }
    error.value = action === 'logout'
      ? '이 탭에서는 로그아웃했지만 계정 연결 상태를 확인하지 못했습니다.'
      : err instanceof AccountError ? err.message : '계정 정보를 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.'
  }

  async function run(action) {
    if (!account.available || busy.value) return
    busy.value = true
    restoring.value = action === 'restore'
    error.value = notice.value = ''
    const request = new AbortController()
    controller = { action, abort: () => request.abort() }
    const timer = setTimeout(() => request.abort(), 12000)
    try {
      await perform(action, request.signal)
    } catch (err) {
      failed(action, err)
    } finally {
      clearTimeout(timer)
      controller = null
      busy.value = restoring.value = false
      await form.clearPassword()
    }
  }

  onMounted(() => run('restore'))
  onBeforeUnmount(() => controller?.abort())
  return { busy, restoring, run, cancelDialogAction, signedIn }
}
