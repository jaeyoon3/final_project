import { applicationLibrary } from './applicationLibrary.js'
import { demo, onPages } from '../config/deployment.js'
import { interpretationPath } from '../domain/company/interpretation.js'
import { briefPath } from '../domain/company/disclosureBrief.js'

export function canAuthenticate() {
  return !demo && !onPages() && ['http:', 'https:'].includes(globalThis.location?.protocol)
}

export class AccountError extends Error {}
class SessionExpired extends AccountError {}

const scope = import.meta.env?.VITE_STORAGE_SCOPE || (import.meta.env?.DEV ? 'dev' : 'service')
const sessionKey = 'forest-session-v1-' + scope
const maxLifetime = 60 * 60 * 1000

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

// Older servers only provide expiresIn. An absolute server deadline, when
// present, can only shorten the local timer, including on tab restoration.
function deadline(limit, expiresAt) {
  if (expiresAt === undefined) return limit
  return typeof expiresAt === 'string' ? Math.min(limit, Date.parse(expiresAt)) : NaN
}

function issuedSession(response) {
  if (response?.tokenType !== 'Bearer' || !Number.isInteger(response.expiresIn) ||
      response.expiresIn <= 0 || response.expiresIn * 1000 > maxLifetime) return null
  const limit = Date.now() + response.expiresIn * 1000
  return validSession(response.accessToken, deadline(limit, response.expiresAt))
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

async function request(path, status, { method = 'POST', body, token, signal, onError } = {}) {
  if (!canAuthenticate()) throw new AccountError('웹 서버에서 접속한 뒤 이용해 주세요.')
  const headers = { Accept: 'application/json' }
  const googleLink = path === 'auth/google/link'
  if (googleLink) headers['X-Career-Google'] = '1'
  if (body) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = 'Bearer ' + token
  const response = await fetch('/api/' + path, {
    method,
    mode: 'same-origin', redirect: 'error', cache: 'no-store', credentials: googleLink ? 'same-origin' : 'omit',
    headers, signal, body: body && JSON.stringify(body),
  })
  if (response.status !== status) {
    if (response.status !== 401 && onError) throw onError(response.status)
    if (googleLink && response.status === 409) throw new AccountError('이미 연결된 계정입니다.')
    if (googleLink && response.status === 400) throw new AccountError('Google 계정과 비밀번호를 확인해 주세요.')
    if (path === 'users/me/password' && response.status === 403) throw new AccountError('현재 비밀번호를 확인해 주세요.')
    if (path === 'users/me/password' && response.status === 400) throw new AccountError('새 비밀번호를 확인해 주세요.')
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
  validatePassword(password, signup)
  return { email: email.trim(), password }
}

function validatePassword(password, creating) {
  if (creating && password.length < 8) throw new AccountError('비밀번호는 8자 이상 입력해 주세요.')
  if (new TextEncoder().encode(password).length > 72) {
    throw new AccountError('비밀번호가 너무 깁니다. 72바이트 이내로 줄여 주세요.')
  }
}

export function createAccountSession(onExpire = () => {}) {
  let current = null
  let verified = false
  let persisted = false
  let generation = 0
  let expiry
  let editing = null
  let profileVersion = 0

  // Unmounting the UI cancels outstanding work without logging out on reload.
  function dispose() {
    generation++
    clearTimeout(expiry)
    editing = null
    current = null
    verified = persisted = false
  }

  function clear() {
    dispose()
    removeSaved()
  }

  function expire(session, token = session.accessToken) {
    if (session !== current || token !== session.accessToken) return
    clear()
    onExpire()
  }

  function rejectedToken(session, token) {
    // A parallel request may observe server-side revocation just before the
    // extension response arrives. Never postpone the actual expiry timer.
    if (token !== session.accessToken) return
    if (editing?.session === session && editing.renewing && session.expiresAt > Date.now()) {
      editing.rejected = token
    } else {
      expire(session, token)
    }
  }

  function scheduleExpiry(session) {
    clearTimeout(expiry)
    const token = session.accessToken
    expiry = setTimeout(() => expire(session, token), session.expiresAt - Date.now())
  }

  function persist(session) {
    persisted = save(session)
    if (!persisted) removeSaved()
  }

  function begin(session, restored) {
    dispose()
    current = session
    persisted = restored
    scheduleExpiry(session)
  }

  async function signup(email, password, name, signal) {
    if (!name.trim()) throw new AccountError('이름을 입력해 주세요.')
    const body = { ...credentials(email, password, true), name: name.trim() }
    await request('auth/signup', 201, { body, signal })
  }

  async function verify(session, signal) {
    const token = session.accessToken
    const version = profileVersion
    try {
      const profile = await request('users/me', 200, { method: 'GET', token, signal })
      signal?.throwIfAborted()
      if (current !== session || session.expiresAt <= Date.now()) throw new SessionExpired('다시 로그인해 주세요.')
      if (version !== profileVersion || token !== session.accessToken) throw new AccountError('회원 정보가 변경됐습니다. 다시 확인해 주세요.')
      if (!Number.isSafeInteger(profile?.userId) || profile.userId <= 0 ||
          typeof profile.email !== 'string' || !profile.email.trim() ||
          typeof profile.name !== 'string' || !profile.name.trim()) {
        throw new AccountError('회원 정보를 확인할 수 없습니다.')
      }
      const expiresAt = deadline(session.expiresAt, profile.expiresAt)
      if (!Number.isSafeInteger(expiresAt) || expiresAt <= Date.now()) throw new SessionExpired('다시 로그인해 주세요.')
      if (expiresAt < session.expiresAt) {
        session.expiresAt = expiresAt
        scheduleExpiry(session)
        if (persisted) persist(session)
      }
      verified = true
      const member = { userId: profile.userId, email: profile.email, name: profile.name }
      if (typeof profile.passwordEnabled === 'boolean') member.passwordEnabled = profile.passwordEnabled
      if (typeof profile.googleLinked === 'boolean') member.googleLinked = profile.googleLinked
      return member
    } catch (error) {
      if (error instanceof SessionExpired || session.expiresAt <= Date.now()) rejectedToken(session, token)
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

  // An extension rotates the bearer within the same verified account. A late
  // 401 for the retired token must not sign out the newly extended session.
  async function authorized(operation, signal) {
    const session = activeSession()
    const token = session.accessToken
    signal?.throwIfAborted()
    try {
      const result = await operation(token)
      signal?.throwIfAborted()
      if (session !== current || session.expiresAt <= Date.now()) throw new SessionExpired('다시 로그인해 주세요.')
      return result
    } catch (error) {
      if (error instanceof SessionExpired || error?.status === 401 || session.expiresAt <= Date.now()) rejectedToken(session, token)
      throw error
    }
  }

  function analyzeReports(operation, selection, signal) {
    const path = () => operation === 'brief' ? briefPath(selection) : interpretationPath(selection, operation)
    return authorized(token => request(path(), 200, {
      token, signal,
      onError: status => Object.assign(new Error('공시 분석 요청에 실패했습니다.'), {status}),
    }), signal)
  }

  const interpretChanges = (selection, signal) => analyzeReports('interpret', selection, signal)
  const detectChanges = (selection, signal) => analyzeReports('deep', selection, signal)
  const analyzeDisclosure = (selection, signal) => analyzeReports('brief', selection, signal)

  async function edit(path, body, signal, apply) {
    const session = activeSession()
    if (editing?.session === session) throw new AccountError('계정 변경을 처리 중입니다. 잠시 후 다시 시도해 주세요.')
    const renewing = path === 'auth/extend'
    const change = { session, renewing }
    editing = change
    try {
      const result = await authorized(token => request(path, renewing ? 200 : 204, {
        method: renewing ? 'POST' : 'PATCH', body, token, signal,
      }), signal)
      signal?.throwIfAborted()
      if (session !== current) throw new AccountError('계정 변경 요청이 취소됐습니다.')
      return await apply(session, result)
    } finally {
      if (editing === change) editing = null
      if (change.rejected) expire(session, change.rejected)
    }
  }

  function extend(signal) {
    return edit('auth/extend', undefined, signal, (session, response) => {
      const renewed = issuedSession(response)
      if (!renewed) {
        expire(session)
        throw new AccountError('로그인 연장 정보를 확인할 수 없습니다. 다시 로그인해 주세요.')
      }
      Object.assign(session, renewed)
      scheduleExpiry(session)
      persist(session)
      return session.expiresAt
    })
  }

  async function changeName(name, signal) {
    const trimmed = name.trim()
    if (!trimmed || trimmed.length > 50) throw new AccountError('이름은 1~50자로 입력해 주세요.')
    return edit('users/me', { name: trimmed }, signal, session => {
      profileVersion++
      return verify(session, signal)
    })
  }

  async function changePassword(currentPassword, newPassword, signal) {
    if (!currentPassword.trim() || !newPassword.trim()) throw new AccountError('현재 비밀번호와 새 비밀번호를 입력해 주세요.')
    validatePassword(currentPassword, false)
    validatePassword(newPassword, true)
    if (currentPassword === newPassword) throw new AccountError('현재 비밀번호와 다른 새 비밀번호를 입력해 주세요.')
    return edit('users/me/password', { currentPassword, newPassword }, signal, clear)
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
    const session = issuedSession(response)
    if (!session) throw new AccountError('로그인 정보를 확인할 수 없습니다.')
    begin(session, false)
    try {
      const profile = await verify(session, signal)
      signal?.throwIfAborted()
      if (current !== session) throw new AccountError('로그인 요청이 취소됐습니다.')
      persist(session)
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
      // A profile read started before linking must not reset the linked indicator.
      profileVersion++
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

  const library = applicationLibrary(authorized)

  return { library, signup, login, acceptLogin, linkGoogle, restore, me, interpretChanges, detectChanges, analyzeDisclosure, logout, clear, dispose,
    extend, changeName, changePassword,
    get expiresAt() { return verified && current?.expiresAt > Date.now() ? current.expiresAt : null },
    get persisted() { return persisted } }
}
