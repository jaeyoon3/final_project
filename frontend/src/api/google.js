import { AccountError, canAuthenticate } from './account.js'

export async function googleRequest(path, signal, body) {
  if (!canAuthenticate()) throw new AccountError('웹 서버에서 이용해 주세요.')
  const headers = { Accept: 'application/json' }
  if (path !== '/config') headers['X-Career-Google'] = '1'
  if (body) headers['Content-Type'] = 'application/json'
  const response = await fetch('/api/auth/google' + path, {
    method: path === '/config' ? 'GET' : 'POST', headers, signal,
    credentials: 'same-origin', redirect: 'error', mode: 'same-origin', cache: 'no-store',
    body: body && JSON.stringify(body),
  })
  if (!path && response.status === 202) return { signup: await response.json() }
  if (response.status === 409) throw new AccountError('이미 가입한 계정이에요. 이메일로 로그인한 뒤 마이페이지에서 Google 계정을 연결해 주세요.')
  if (response.status !== 200) throw new AccountError('Google 인증을 다시 진행해 주세요.')
  return response.json()
}

// Only load Google Identity Services when a visitor explicitly chooses Google.
function loadGoogle(signal) {
  if (window.google?.accounts?.id) return Promise.resolve(window.google.accounts.id)
  return new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = 'https://accounts.google.com/gsi/client'
    script.async = true
    script.referrerPolicy = window.location?.protocol === 'http:' ? 'no-referrer-when-downgrade' : 'strict-origin-when-cross-origin'
    const abort = () => { script.remove(); reject(new Error()) }
    signal.addEventListener('abort', abort, { once: true })
    script.onload = () => {
      signal.removeEventListener('abort', abort)
      if (window.google?.accounts?.id) resolve(window.google.accounts.id)
      else abort()
    }
    script.onerror = abort
    document.head.appendChild(script)
  })
}

export async function prepareGoogleButton(clientId, signal) {
  const id = await loadGoogle(signal)
  signal.throwIfAborted()
  const { nonce } = await googleRequest('/challenge', signal)
  signal.throwIfAborted()
  if (typeof nonce !== 'string' || !nonce) throw new Error()
  return (element, linking, callback) => {
    id.initialize({ client_id: clientId, nonce, auto_select: false, ux_mode: 'popup', callback })
    id.renderButton(element, {
      theme: 'outline', type: 'standard', text: linking ? 'continue_with' : 'signin_with',
      size: 'large', locale: 'ko', width: Math.min(340, element.clientWidth),
    })
  }
}
