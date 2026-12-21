import { applicationLibrary } from './applicationLibrary.js'
import { demo, onPages } from './deployment.js'
import { interpretationPath } from './interpretation.js'

export function canAuthenticate() {
  return !demo && !onPages() && ['http:', 'https:'].includes(globalThis.location?.protocol)
}

export class AccountError extends Error {}
class SessionExpired extends AccountError {}

const scope = import.meta.env?.VITE_STORAGE_SCOPE || (import.meta.env?.DEV ? 'dev' : 'service')
const sessionKey = 'forest-session-v1-' + scope
const maxLifetime = 30 * 60 * 1000

function removeSaved() {
  if (!canAuthenticate()) return
  try { globalThis.sessionStorage?.removeItem(sessionKey) } catch { /* Storage may be blocked. */ }
}

function save(session) {
  try {
    const storage = globalThis.sessionStorage
    if (!storage) return false
    storage.setItem(sessionKey, JSON.stringify(session))
    return true
  } catch {
    return false
  }
}

function validSession(accessToken, expiresAt) {
  const now = Date.now()
  if (typeof accessToken !== 'string' || !/^[A-Za-z0-9._~+/-]{1,8192}={0,2}$/.test(accessToken) ||
      !Number.isSafeInteger(expiresAt) || expiresAt > now + maxLifetime) return null
  // The JWT deadline can only shorten the local timer. The server authenticates the token.
  const parts = accessToken.split('.')
  if (parts.length === 3) {
    try {
      const { exp } = JSON.parse(atob(parts[1].replaceAll('-', '+').replaceAll('_', '/')))
      if (!Number.isSafeInteger(exp)) return null
      expiresAt = Math.min(expiresAt, exp * 1000)
    } catch { return null }
  }
  return expiresAt > now ? { accessToken, expiresAt } : null
}

function readSaved() {
  if (!canAuthenticate()) return null
  try {
    const raw = globalThis.sessionStorage?.getItem(sessionKey)
    if (raw == null) return null
    const value = JSON.parse(raw)
    const session = validSession(value?.accessToken, value?.expiresAt)
    if (session) return session
  } catch { /* Corrupt or inaccessible storage cannot authenticate a user. */ }
  removeSaved()
  return null
}

async function request(path, status, { body, token, signal, onError } = {}) {
  if (!canAuthenticate()) throw new AccountError('웹 서버에서 접속한 뒤 이용해 주세요.')
  const headers = { Accept: 'application/json' }
  const googleLink = path === 'auth/google/link'
  if (googleLink) headers['X-Career-Google'] = '1'
  if (body) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = 'Bearer ' + token
  const response = await fetch('/api/' + path, {
    method: path === 'users/me' ? 'GET' : 'POST',
    mode: 'same-origin', redirect: 'error', cache: 'no-store', credentials: googleLink ? 'same-origin' : 'omit',
    headers, signal, body: body && JSON.stringify(body),
  })
  if (response.status !== status) {
    if (response.status !== 401 && onError) throw onError(response.status)
    if (googleLink && response.status === 409) throw new AccountError('이미 연결된 계정입니다.')
    if (googleLink && response.status === 400) throw new AccountError('Google 계정과 비밀번호를 확인해 주세요.')
    if (response.status === 409) throw new AccountError('이미 가입한 이메일입니다. 로그인해 주세요.')
    if (response.status === 400) throw new AccountError('입력한 회원 정보를 확인해 주세요.')
    if (response.status === 401) {
      if (path === 'auth/logout') return
      if (token) throw new SessionExpired('로그인이 만료됐습니다. 다시 로그인해 주세요.')
      throw new AccountError('이메일 또는 비밀번호를 확인해 주세요.')
    }
    throw new AccountError('계정 서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.')
  }
  if (status === 200) return response.json()
}

function credentials(email, password, signup = false) {
  if (!email.trim() || !password.trim()) throw new AccountError('이메일과 비밀번호를 입력해 주세요.')
  if (signup && password.length < 8) throw new AccountError('비밀번호는 8자 이상 입력해 주세요.')
  if (new TextEncoder().encode(password).length > 72) {
    throw new AccountError('비밀번호가 너무 깁니다. 72바이트 이내로 줄여 주세요.')
  }
  return { email: email.trim(), password }
}

export function createAccountSession(onExpire = () => {}) {
  let current = null
  let verified = false
  let persisted = false
  let generation = 0
  let expiry

  // Unmounting the UI cancels outstanding work without logging out on reload.
  function dispose() {
    generation++
    clearTimeout(expiry)
    current = null
    verified = persisted = false
  }

  function clear() {
    dispose()
    removeSaved()
  }

  function expire(session) {
    if (session !== current) return
    clear()
    onExpire()
  }

  function begin(session, restored) {
    dispose()
    current = session
    persisted = restored
    expiry = setTimeout(() => expire(session), session.expiresAt - Date.now())
  }

  async function signup(email, password, name, signal) {
    if (!name.trim()) throw new AccountError('이름을 입력해 주세요.')
    const body = { ...credentials(email, password, true), name: name.trim() }
    await request('auth/signup', 201, { body, signal })
  }

  async function verify(session, signal) {
    try {
      const profile = await request('users/me', 200, { token: session.accessToken, signal })
      signal?.throwIfAborted()
      if (current !== session || session.expiresAt <= Date.now()) throw new SessionExpired('다시 로그인해 주세요.')
      if (!Number.isSafeInteger(profile?.userId) || profile.userId <= 0 ||
          typeof profile.email !== 'string' || !profile.email.trim() ||
          typeof profile.name !== 'string' || !profile.name.trim()) {
        throw new AccountError('회원 정보를 확인할 수 없습니다.')
      }
      verified = true
      return { userId: profile.userId, email: profile.email, name: profile.name }
    } catch (error) {
      if (error instanceof SessionExpired || session.expiresAt <= Date.now()) expire(session)
      throw error
    }
  }

  function activeSession() {
    if (!verified || !current) throw new AccountError('다시 로그인해 주세요.')
    if (current.expiresAt <= Date.now()) {
      expire(current)
      throw new SessionExpired('로그인이 만료됐습니다. 다시 로그인해 주세요.')
    }
    return current
  }

  async function me(signal) {
    return verify(activeSession(), signal)
  }

  // Keep the verified bearer inside this session. Only filing IDs go over the wire.
  async function interpretChanges(selection, signal) {
    const session = activeSession()
    signal?.throwIfAborted()
    try {
      const result = await request(interpretationPath(selection), 200, {
        token: session.accessToken, signal,
        onError: status => Object.assign(new Error('공시 해석 요청에 실패했습니다.'), {status}),
      })
      signal?.throwIfAborted()
      if (session !== current || session.expiresAt <= Date.now()) throw new SessionExpired('다시 로그인해 주세요.')
      return result
    } catch (error) {
      if (error instanceof SessionExpired || session.expiresAt <= Date.now()) expire(session)
      throw error
    }
  }

  async function restore(signal) {
    if (verified) return me(signal)
    const session = readSaved()
    if (!session) return null
    begin(session, true)
    // On a transient failure retain only the unverified token for a manual retry.
    return verify(session, signal)
  }

  async function authenticate(getToken, signal) {
    if (!canAuthenticate()) throw new AccountError('웹 서버에서 접속한 뒤 이용해 주세요.')
    signal?.throwIfAborted()
    clear()
    const attempt = generation
    const response = await getToken()
    signal?.throwIfAborted()
    if (generation !== attempt) throw new AccountError('로그인 요청이 취소됐습니다.')
    const session = response?.tokenType === 'Bearer' && Number.isInteger(response.expiresIn)
      && validSession(response.accessToken, Date.now() + response.expiresIn * 1000)
    if (!session) throw new AccountError('로그인 정보를 확인할 수 없습니다.')
    begin(session, false)
    try {
      const profile = await verify(session, signal)
      signal?.throwIfAborted()
      if (current !== session) throw new AccountError('로그인 요청이 취소됐습니다.')
      persisted = save(session)
      return profile
    } catch (error) {
      if (current === session) clear()
      throw error
    }
  }

  function login(email, password, signal) {
    return authenticate(() => request('auth/login', 200, { body: credentials(email, password), signal }), signal)
  }

  function acceptLogin(response, signal) {
    return authenticate(() => response, signal)
  }

  async function linkGoogle(credential, password, signal) {
    const session = activeSession()
    if (!credential?.trim() || !password?.trim()) throw new AccountError('Google 계정과 비밀번호를 확인해 주세요.')
    try {
      await request('auth/google/link', 204, {
        body: { credential, password }, token: session.accessToken, signal,
      })
      signal?.throwIfAborted()
      if (current !== session || session.expiresAt <= Date.now()) throw new SessionExpired('다시 로그인해 주세요.')
    } catch (error) {
      // A failed Google proof or password check can also return 401. Only the
      // profile endpoint can distinguish that from a revoked local session.
      if (error instanceof SessionExpired && session === current) {
        await me(signal)
        throw new AccountError('현재 비밀번호를 확인하고 Google 인증을 다시 진행해 주세요.')
      }
      if (session.expiresAt <= Date.now()) expire(session)
      throw error
    }
  }

  async function logout(signal) {
    const token = current?.accessToken
    clear()
    if (token) await request('auth/logout', 204, { token, signal })
  }

  const library=applicationLibrary(async (operation,signal)=>{
    const session=activeSession()
    signal?.throwIfAborted()
    try {
      const result=await operation(session.accessToken)
      signal?.throwIfAborted()
      if(session!==current || session.expiresAt<=Date.now())throw new SessionExpired('다시 로그인해 주세요.')
      return result
    }catch(error){
      if(error.status===401 || session.expiresAt<=Date.now())expire(session)
      throw error
    }
  })

  return { library, signup, login, acceptLogin, linkGoogle, restore, me, interpretChanges, logout, clear, dispose,
    get persisted() { return persisted } }
}
