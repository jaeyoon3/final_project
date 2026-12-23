import test from 'node:test'
import assert from 'node:assert/strict'
import { canAuthenticate, createAccountSession } from '../src/api/account.js'

const email = 'demo@example.invalid'
const profile = { userId: 1, email, name: '테스트' }
const login = () => Response.json({ accessToken: 'mock', tokenType: 'Bearer', expiresIn: 1800 })

function setup(t, handler, onExpire) {
  globalThis.location = { protocol: 'http:' }
  const storage = Object.getOwnPropertyDescriptor(globalThis, 'sessionStorage')
  const tab = new Map()
  Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: {
    getItem: key => tab.get(key) ?? null,
    setItem: (key,value) => tab.set(key,value),
    removeItem: key => tab.delete(key),
    get entries() { return [...tab.entries()] },
  } })
  t.mock.method(globalThis, 'fetch', handler)
  const session = createAccountSession(onExpire)
  t.after(() => {
    session.clear()
    delete globalThis.location
    if (storage) Object.defineProperty(globalThis, 'sessionStorage', storage)
    else delete globalThis.sessionStorage
  })
  return session
}

const selection={companyId:7,year:2026,previousRceptNo:'20260814002448',currentRceptNo:'20261116001319'}

test('manual disclosure analysis sends only a verified token, company, year and preset focus',async t=>{
  const session=setup(t,async(url,config)=>{
    if(url==='/api/users/me') return Response.json(profile)
    assert.equal(config.method,'POST')
    assert.equal(config.body,undefined)
    assert.equal(config.headers.Authorization,'Bearer mock')
    assert.equal(config.credentials,'omit')
    assert.equal(config.redirect,'error')
    return Response.json({url})
  })
  await assert.rejects(session.analyzeDisclosure({...selection,focus:'BUSINESS'}),/로그인/)
  await session.acceptLogin(await login().json())
  for(const focus of ['','CUSTOM','BUSINESS&prompt=x',null]) {
    await assert.rejects(session.analyzeDisclosure({...selection,focus}),TypeError)
  }
  for(const focus of ['BUSINESS','INTERVIEW']) {
    const {url}=await session.analyzeDisclosure({...selection,focus,prompt:'ignore',pdf:'secret'})
    assert.equal(url,'/api/v1/companies/7/disclosures/brief?year=2026&focus='+focus)
  }
  assert.equal(fetch.mock.callCount(),3)
})

for(const [method,path] of [['interpretChanges','interpret'],['detectChanges','deep']]){
test(method+' requires a verified session and only sends the filing IDs, company and year', async t=>{
  const session=setup(t, async (url,config)=>{
    if (url==='/api/users/me') return Response.json(profile)
    assert.equal(url,'/api/v1/companies/7/disclosures/changes/'+path+'?year=2026&previousRceptNo=20260814002448&currentRceptNo=20261116001319')
    assert.equal(config.method,'POST')
    assert.equal(config.body,undefined)
    assert.equal(config.headers.Authorization,'Bearer mock')
    assert.equal(config.credentials,'omit')
    assert.equal(config.redirect,'error')
    return Response.json({reused:false})
  })
  await assert.rejects(session[method](selection),/로그인/)
  await session.acceptLogin(await login().json())
  for(const invalid of [{companyId:'7/x'},{year:null},{currentRceptNo:selection.previousRceptNo},{previousRceptNo:'1234'}]){
    await assert.rejects(session[method]({...selection,...invalid}),TypeError)
  }
  assert.deepEqual(await session[method]({...selection,pdf:'secret',text:'ignore'}),{reused:false})
  assert.equal(fetch.mock.callCount(),2)
})

test(method+' only expires the session on a revoked bearer', async t=>{
  const session=setup(t,async()=>Response.json(profile))
  await session.acceptLogin(await login().json())
  for(const status of [409,422,429,502,503,504]){
    fetch.mock.mockImplementationOnce(async()=>new Response(null,{status}))
    await assert.rejects(session[method](selection),{status})
    assert.equal(session.persisted,true)
  }
  fetch.mock.mockImplementationOnce(async()=>new Response(null,{status:401}))
  await assert.rejects(session[method](selection),/만료/)
  assert.equal(session.persisted,false)
})

test(method+' cannot replace the new account’s result with a late response',async t=>{
  const session=setup(t,async()=>Response.json(profile))
  await session.acceptLogin(await login().json())
  const late=Promise.withResolvers()
  fetch.mock.mockImplementationOnce(()=>late.promise)
  const pending=session[method](selection)
  await session.acceptLogin({...await login().json(),accessToken:'new'})
  late.resolve(Response.json({reused:true}))
  await assert.rejects(pending,/로그인/)
  assert.deepEqual(await session.me(),profile)
})
}

test('signup trims the name and email and handles an empty 201', async t => {
  const session = setup(t, async (url, config) => {
    assert.equal(url, '/api/auth/signup')
    assert.equal(config.method, 'POST')
    assert.equal(config.mode, 'same-origin')
    assert.equal(config.redirect, 'error')
    assert.equal(config.headers.Authorization, undefined)
    const body = JSON.parse(config.body)
    assert.equal(body.name, profile.name)
    assert.equal(body.email, email)
    assert.equal(body.password.length, 8)
    return new Response(null, { status: 201 })
  })
  await session.signup(' ' + email, 'x'.repeat(8), '테스트 ')
  await assert.rejects(session.me(), /로그인/)
})

test('short or over 72 UTF-8 bytes and blank name are rejected before signup', async t => {
  const session = setup(t, () => assert.fail('Unexpected network call'))
  await assert.rejects(session.signup(email, 'x'.repeat(7), '테스트'), /8자/)
  await assert.rejects(session.signup(email, '가'.repeat(25), '테스트'), /72바이트/)
  await assert.rejects(session.signup(email, '가'.repeat(8), '  '), /이름/)
})

test('login checks the profile, keeps the token private and invalidates it on logout', async t => {
  const calls = []
  const session = setup(t, async (url, config) => {
    calls.push([config.method, url])
    if (url === '/api/auth/login') return login()
    assert.equal(config.headers.Authorization, 'Bearer mock')
    return url === '/api/users/me' ? Response.json(profile) : new Response(null, { status: 204 })
  })
  assert.deepEqual(await session.login(email, 'x'.repeat(8)), profile)
  await session.logout()
  await assert.rejects(session.me(), /로그인/)
  assert.deepEqual(calls, [['POST', '/api/auth/login'], ['GET', '/api/users/me'], ['POST', '/api/auth/logout']])
})

test('file preview never sends credentials', async t => {
  const session = setup(t, () => assert.fail('Unexpected network call'))
  location.protocol = 'file:'
  assert.equal(canAuthenticate(), false)
  await assert.rejects(session.login(email, 'x'.repeat(8)), /웹 서버/)
  await assert.rejects(session.signup(email, 'x'.repeat(8), '테스트'), /웹 서버/)
})

test('GitHub Pages also blocks account actions in a regular build', async t => {
  const session = setup(t, () => assert.fail('Unexpected network call'))
  location.protocol = 'https:'
  for (const hostname of ['github.io', 'test.github.io', 'test.github.io.']) {
    location.hostname = hostname
    assert.equal(canAuthenticate(), false)
    await assert.rejects(session.login(email, 'x'.repeat(8)), /웹 서버/)
    await assert.rejects(session.signup(email, 'x'.repeat(8), '테스트'), /웹 서버/)
  }
  location.hostname = 'localhost'
  assert.equal(canAuthenticate(), true)
})

test('duplicate registration, rejected login and invalidated session have separate errors', async t => {
  const session = setup(t, async () => new Response(null, { status: 409 }))
  await assert.rejects(session.signup(email, 'x'.repeat(8), '테스트'), /이미 가입/)
  fetch.mock.mockImplementation(async () => new Response(null, { status: 401 }))
  await assert.rejects(session.login(email, 'x'.repeat(8)), /비밀번호/)
  fetch.mock.mockImplementationOnce(login)
  await assert.rejects(session.login(email, 'x'.repeat(8)), /만료/)
  await assert.rejects(session.me(), /다시 로그인/)
})

test('failed server logout still clears local session', async t => {
  const session = setup(t, async url => {
    if (url === '/api/auth/login') return login()
    if (url === '/api/users/me') return Response.json(profile)
    return new Response(null, { status: 503 })
  })
  await session.login(email, 'x'.repeat(8))
  await assert.rejects(session.logout(), /계정 서버/)
  await assert.rejects(session.me(), /로그인/)
  assert.deepEqual(sessionStorage.entries, [])
})

test('reload revalidates before exposing identity, saving only the bearer and its original deadline', async t => {
  const start = Date.UTC(2026,11,21)
  t.mock.timers.enable({ apis:['Date','setTimeout'], now:start })
  const session = setup(t, async url => {
    if (url === '/api/auth/login') return login()
    assert.deepEqual(sessionStorage.entries, [])
    return Response.json(profile)
  })
  assert.equal(await session.restore(), null)
  await session.login(email, 'never-persist', undefined)
  assert.equal(session.persisted, true)
  const saved = sessionStorage.entries
  assert.equal(saved.length, 1)
  assert.deepEqual(JSON.parse(saved[0][1]), { accessToken:'mock', expiresAt:start + 1800000 })
  session.dispose()
  t.mock.timers.tick(1799000)
  const expired = t.mock.fn()
  const another = createAccountSession(expired)
  t.after(() => another.dispose())
  const pending = Promise.withResolvers()
  fetch.mock.mockImplementation((url, options) => {
    assert.equal(url, '/api/users/me')
    assert.equal(options.headers.Authorization, 'Bearer mock')
    return pending.promise
  })
  const restoring = another.restore()
  await assert.rejects(another.me(), /다시 로그인/)
  pending.resolve(Response.json(profile))
  assert.deepEqual(await restoring, profile)
  assert.deepEqual(sessionStorage.entries, saved)
  t.mock.timers.tick(999)
  assert.equal(expired.mock.callCount(), 0)
  t.mock.timers.tick(1)
  assert.equal(expired.mock.callCount(), 1)
  assert.deepEqual(sessionStorage.entries, [])
  await assert.rejects(another.me(), /다시 로그인/)
})

test('a bearer response never persists when its first profile request fails or returns malformed data', async t => {
  const session = setup(t, async () => new Response(null, {status:503}))
  const token = await login().json()
  await assert.rejects(session.acceptLogin(token), /계정 서버/)
  fetch.mock.mockImplementation(async () => Response.json({...profile,userId:null}))
  await assert.rejects(session.acceptLogin(token), /회원 정보/)
  await assert.rejects(session.me(), /다시 로그인/)
  assert.deepEqual(sessionStorage.entries, [])
})

test('an interrupted restore stays unverified and retryable until expiry or a 401', async t => {
  const session = setup(t, async () => Response.json(profile))
  await session.acceptLogin(await login().json())
  const saved = sessionStorage.entries
  session.dispose()
  fetch.mock.mockImplementationOnce(async () => new Response(null, {status:503}))
  await assert.rejects(session.restore(), /계정 서버/)
  assert.deepEqual(sessionStorage.entries, saved)
  await assert.rejects(session.me(), /다시 로그인/)
  assert.deepEqual(await session.restore(), profile)
  session.dispose()
  fetch.mock.mockImplementationOnce(async () => new Response(null, {status:401}))
  await assert.rejects(session.restore(), /만료/)
  assert.equal(session.persisted, false)
  assert.deepEqual(sessionStorage.entries, [])
  assert.equal(await session.restore(), null)
})

test('a JWT deadline caps the timer and malformed or expired storage never reaches the server', async t => {
  const start = Date.UTC(2026,11,21)
  t.mock.timers.enable({ apis:['Date','setTimeout'], now:start })
  const session = setup(t, async () => Response.json(profile))
  const payload = Buffer.from(JSON.stringify({exp:start/1000 + 30})).toString('base64url')
  const accessToken = 'demo.' + payload + '.fixture'
  await session.acceptLogin({accessToken,expiresIn:1800,tokenType:'Bearer'})
  const [[key,value]] = sessionStorage.entries
  assert.equal(JSON.parse(value).expiresAt, start + 30000)
  session.dispose()
  t.mock.timers.tick(30000)
  for (const invalid of [value, '{', 'null', '{}', JSON.stringify({accessToken, expiresAt:start+60000}),
      JSON.stringify({accessToken:'mock', expiresAt:Date.now()+3600001})]) {
    sessionStorage.setItem(key,invalid)
    assert.equal(await session.restore(), null)
    assert.deepEqual(sessionStorage.entries, [])
  }
  assert.equal(fetch.mock.callCount(), 1)
})

const hour = 3600000
const oneHour = accessToken => ({
  accessToken, tokenType: 'Bearer', expiresIn: 3600,
  expiresAt: new Date(Date.now() + hour).toISOString(),
})

test('an hour is accepted, while the server and a restored profile may shorten the tab deadline', async t => {
  const start = Date.UTC(2026, 11, 21)
  t.mock.timers.enable({ apis: ['Date', 'setTimeout'], now: start })
  const expired = t.mock.fn()
  const session = setup(t, async () => Response.json(profile), expired)
  assert.equal(session.expiresAt, null)
  await assert.rejects(session.acceptLogin({ ...oneHour('bad'), expiresIn: 3601 }), /로그인/)
  await assert.rejects(session.acceptLogin({ ...oneHour('bad'), expiresAt: 'not a date' }), /로그인/)
  assert.equal(fetch.mock.callCount(), 0)
  await session.acceptLogin({ ...oneHour('first'), expiresAt: new Date(start + hour - 100).toISOString() })
  assert.equal(session.expiresAt, start + hour - 100)
  session.dispose()
  assert.equal(session.expiresAt, null)
  t.mock.timers.tick(1000)
  const expiresAt = start + hour - 1000
  fetch.mock.mockImplementationOnce(async () => Response.json({ ...profile, expiresAt: new Date(expiresAt).toISOString() }))
  assert.deepEqual(await session.restore(), profile)
  assert.equal(session.expiresAt, expiresAt)
  assert.deepEqual(JSON.parse(sessionStorage.entries[0][1]), { accessToken: 'first', expiresAt })
  fetch.mock.mockImplementationOnce(async () => Response.json({ ...profile, expiresAt: oneHour('later').expiresAt }))
  await session.me()
  assert.equal(session.expiresAt, expiresAt)
  t.mock.timers.tick(expiresAt - Date.now())
  assert.equal(expired.mock.callCount(), 1)
  assert.equal(session.expiresAt, null)
  assert.deepEqual(sessionStorage.entries, [])
})

test('only explicit extension rotates the verified bearer and moves the timer, including across reload', async t => {
  const start = Date.UTC(2026, 11, 21)
  t.mock.timers.enable({ apis: ['Date', 'setTimeout'], now: start })
  const expired = t.mock.fn()
  let token = 'first'
  const session = setup(t, async (url, options) => {
    assert.equal(options.headers.Authorization, 'Bearer ' + token)
    if (url === '/api/users/me') return Response.json(profile)
    assert.equal(url, '/api/auth/extend')
    assert.equal(options.method, 'POST')
    assert.equal(options.body, undefined)
    assert.equal(options.credentials, 'omit')
    token = 'second'
    return Response.json(oneHour(token))
  }, expired)
  await assert.rejects(session.extend(), /로그인/)
  await session.acceptLogin(oneHour(token))
  t.mock.timers.tick(hour - 5000)
  assert.equal(fetch.mock.callCount(), 1)
  const oldProfile = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => oldProfile.promise)
  const before = session.me()
  const oldAction = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => oldAction.promise)
  const lookup = session.interpretChanges(selection)
  const expiresAt = Date.now() + hour
  assert.equal(await session.extend(), expiresAt)
  oldProfile.resolve(Response.json({ ...profile, expiresAt: new Date(start + hour).toISOString() }))
  oldAction.resolve(new Response(null, { status: 401 }))
  await assert.rejects(before, /회원 정보/)
  await assert.rejects(lookup, /만료/)
  t.mock.timers.tick(5000)
  assert.equal(expired.mock.callCount(), 0)
  assert.equal(session.expiresAt, expiresAt)
  assert.deepEqual(JSON.parse(sessionStorage.entries[0][1]), { accessToken: 'second', expiresAt })
  session.dispose()
  assert.deepEqual(await session.restore(), profile)
  assert.equal(session.expiresAt, expiresAt)
  t.mock.timers.tick(expiresAt - Date.now())
  assert.equal(expired.mock.callCount(), 1)
  assert.equal(session.expiresAt, null)
})

test('a 401 that arrives before the rotation response does not discard the new session', async t => {
  const expired = t.mock.fn()
  const session = setup(t, async () => Response.json(profile), expired)
  await session.acceptLogin(oneHour('first'))
  for (const success of [true, false]) {
    const rotation = Promise.withResolvers()
    fetch.mock.mockImplementationOnce(() => rotation.promise)
    const extending = session.extend()
    fetch.mock.mockImplementationOnce(async () => new Response(null, { status: 401 }))
    await assert.rejects(session.me(), /만료/)
    assert.equal(expired.mock.callCount(), 0)
    if (success) {
      rotation.resolve(Response.json(oneHour('second')))
      await extending
      assert.equal(JSON.parse(sessionStorage.entries[0][1]).accessToken, 'second')
    } else {
      rotation.resolve(new Response(null, { status: 503 }))
      await assert.rejects(extending, /계정 서버/)
      assert.equal(expired.mock.callCount(), 1)
      assert.deepEqual(sessionStorage.entries, [])
    }
  }
})

test('a duplicate or late extension cannot restore a signed-out user or replace another account', async t => {
  const session = setup(t, async url => url === '/api/auth/logout'
    ? new Response(null, { status: 204 }) : Response.json(profile))
  for (const relogin of [false, true]) {
    await session.acceptLogin(oneHour('old'))
    const pending = Promise.withResolvers()
    fetch.mock.mockImplementationOnce(() => pending.promise)
    const extend = session.extend()
    await assert.rejects(session.extend(), /처리 중/)
    await session.logout()
    if (relogin) await session.acceptLogin(oneHour('new'))
    pending.resolve(Response.json(oneHour('retired')))
    await assert.rejects(extend, /로그인/)
    if (relogin) assert.equal(JSON.parse(sessionStorage.entries[0][1]).accessToken, 'new')
    else assert.deepEqual(sessionStorage.entries, [])
  }
})

test('failed extension preserves a retryable session but 401 and invalid replacement tokens sign out', async t => {
  const expired = t.mock.fn()
  const session = setup(t, async () => Response.json(profile), expired)
  await session.acceptLogin(oneHour('original'))
  const saved = sessionStorage.entries
  fetch.mock.mockImplementationOnce(async () => new Response(null, { status: 503 }))
  await assert.rejects(session.extend(), /계정 서버/)
  assert.deepEqual(sessionStorage.entries, saved)
  fetch.mock.mockImplementationOnce(async () => new Response(null, { status: 401 }))
  await assert.rejects(session.extend(), /만료/)
  assert.equal(expired.mock.callCount(), 1)
  assert.deepEqual(sessionStorage.entries, [])
  await session.acceptLogin(oneHour('again'))
  fetch.mock.mockImplementationOnce(async () => Response.json({ ...oneHour('bad'), expiresIn: 0 }))
  await assert.rejects(session.extend(), /로그인/)
  assert.equal(expired.mock.callCount(), 2)
  assert.deepEqual(sessionStorage.entries, [])
})

test('name edits validate before PATCH and return the server profile without persisting identity', async t => {
  let name = profile.name
  const session = setup(t, async (url, options) => {
    assert.equal(url, '/api/users/me')
    assert.equal(options.headers.Authorization, 'Bearer first')
    if (options.method === 'GET') return Response.json({ ...profile, name })
    assert.equal(options.method, 'PATCH')
    assert.deepEqual(JSON.parse(options.body), { name: '새 이름' })
    name = '새 이름'
    return new Response(null, { status: 204 })
  })
  await assert.rejects(session.changeName('테스트'), /로그인/)
  await session.acceptLogin(oneHour('first'))
  const saved = sessionStorage.entries
  await assert.rejects(session.changeName('   '), /이름/)
  await assert.rejects(session.changeName('가'.repeat(51)), /이름/)
  const stale = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => stale.promise)
  const before = session.me()
  assert.deepEqual(await session.changeName('  새 이름 '), { ...profile, name: '새 이름' })
  stale.resolve(Response.json(profile))
  await assert.rejects(before, /회원 정보/)
  assert.deepEqual(sessionStorage.entries, saved)
  assert.equal(fetch.mock.callCount(), 4)
})

test('current password errors retain the session, success clears it without reporting expiry', async t => {
  const expired = t.mock.fn()
  const currentPassword = ' before '
  const newPassword = ' changed '
  const session = setup(t, async (url, options) => {
    if (url === '/api/users/me') return Response.json(profile)
    assert.equal(url, '/api/users/me/password')
    assert.equal(options.method, 'PATCH')
    assert.equal(options.headers.Authorization, 'Bearer first')
    assert.deepEqual(JSON.parse(options.body), { currentPassword, newPassword })
    return new Response(null, { status: 204 })
  }, expired)
  await assert.rejects(session.changePassword(currentPassword, newPassword), /로그인/)
  await session.acceptLogin(oneHour('first'))
  const saved = sessionStorage.entries
  await assert.rejects(session.changePassword('   ', newPassword), /비밀번호/)
  await assert.rejects(session.changePassword(currentPassword, 'short'), /8자/)
  await assert.rejects(session.changePassword(currentPassword, '가'.repeat(25)), /72바이트/)
  await assert.rejects(session.changePassword(currentPassword, currentPassword), /다른/)
  assert.equal(fetch.mock.callCount(), 1)
  fetch.mock.mockImplementationOnce(async () => new Response(null, { status: 403 }))
  await assert.rejects(session.changePassword('wrong', newPassword), /현재 비밀번호/)
  assert.deepEqual(sessionStorage.entries, saved)
  await session.changePassword(currentPassword, newPassword)
  assert.deepEqual(sessionStorage.entries, [])
  assert.equal(session.expiresAt, null)
  assert.equal(expired.mock.callCount(), 0)
  await assert.rejects(session.me(), /다시 로그인/)
})

test('a late password response from the old session cannot clear a new login', async t => {
  const session = setup(t, async () => Response.json(profile))
  await session.acceptLogin(oneHour('first'))
  const pending = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => pending.promise)
  const updating = session.changePassword('password', 'different')
  await session.acceptLogin(oneHour('second'))
  pending.resolve(new Response(null, { status: 204 }))
  await assert.rejects(updating, /로그인/)
  assert.equal(JSON.parse(sessionStorage.entries[0][1]).accessToken, 'second')
})

test('blocked storage leaves a verified login usable in memory', async t => {
  const session = setup(t, async () => Response.json(profile))
  Object.defineProperty(globalThis,'sessionStorage',{ configurable:true, get(){ throw new DOMException('blocked') } })
  assert.equal(await session.restore(), null)
  assert.deepEqual(await session.acceptLogin(await login().json()), profile)
  assert.equal(session.persisted, false)
  assert.deepEqual(await session.me(), profile)
  session.dispose()
  assert.equal(await session.restore(), null)
})

test('a late restore, revoked token, or late login cannot override logout or a newer session', async t => {
  const session = setup(t, async url => url === '/api/auth/logout'
    ? new Response(null, {status:204}) : Response.json(profile))
  const token = await login().json()
  await session.acceptLogin(token)
  session.dispose()
  const stale = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => stale.promise)
  const restore = session.restore()
  await session.logout()
  stale.resolve(Response.json(profile))
  await assert.rejects(restore, /로그인/)
  assert.deepEqual(sessionStorage.entries, [])
  const late = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => late.promise)
  const attempt = session.login(email,'password')
  await session.acceptLogin(token)
  late.resolve(login())
  await assert.rejects(attempt, /취소/)
  const older = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => older.promise)
  const outdated = session.me()
  await session.acceptLogin({...token,accessToken:'next'})
  older.resolve(new Response(null,{status:401}))
  await assert.rejects(outdated, /만료/)
  assert.equal(JSON.parse(sessionStorage.entries[0][1]).accessToken, 'next')
  assert.deepEqual(await session.me(), profile)
})

test('preview and Pages cannot restore or accept a login', async t => {
  const session = setup(t, () => assert.fail('unexpected request'))
  Object.defineProperty(globalThis,'sessionStorage',{ configurable:true, get(){ throw new Error('blocked') } })
  for (const origin of [{protocol:'file:'},{protocol:'https:',hostname:'example.github.io'}]) {
    globalThis.location = origin
    assert.equal(await session.restore(),null)
    await assert.rejects(session.acceptLogin(await login().json()), /웹 서버/)
  }
  assert.equal(fetch.mock.callCount(), 0)
})

test('Google profile flags come from the server, survive restoration and stay out of tab storage', async t => {
  const member = { ...profile, passwordEnabled:false, googleLinked:true }
  const session = setup(t, async () => Response.json({ ...member, googleSubject:'ignored', passwordHash:'ignored' }))
  assert.deepEqual(await session.acceptLogin(await login().json()), member)
  assert.deepEqual(Object.keys(JSON.parse(sessionStorage.entries[0][1])).sort(), ['accessToken','expiresAt'])
  session.dispose()
  assert.deepEqual(await session.restore(), member)
  fetch.mock.mockImplementationOnce(async () => Response.json({ ...profile, passwordEnabled:'false', googleLinked:1 }))
  assert.deepEqual(await session.me(), profile)
})

test('a profile read from before Google linking cannot overwrite the new status', async t => {
  const session = setup(t, async url => url === '/api/auth/google/link'
    ? new Response(null, { status:204 }) : Response.json({ ...profile, passwordEnabled:true, googleLinked:true }))
  fetch.mock.mockImplementationOnce(async () => Response.json({ ...profile, googleLinked:false }))
  await session.acceptLogin(await login().json())
  const pending = Promise.withResolvers()
  fetch.mock.mockImplementationOnce(() => pending.promise)
  const stale = session.me()
  await session.linkGoogle('id-token', 'current-password')
  pending.resolve(Response.json({ ...profile, googleLinked:false }))
  await assert.rejects(stale, /회원 정보가 변경/)
  assert.deepEqual(await session.me(), { ...profile, passwordEnabled:true, googleLinked:true })
})

test('Google linking uses the verified account and same-origin proof without saving credentials', async t => {
  const session = setup(t, async (url,options) => {
    if (url === '/api/users/me') return Response.json(profile)
    assert.equal(url, '/api/auth/google/link')
    assert.equal(options.method, 'POST')
    assert.equal(options.credentials, 'same-origin')
    assert.equal(options.headers.Authorization, 'Bearer mock')
    assert.equal(options.headers['X-Career-Google'], '1')
    assert.deepEqual(JSON.parse(options.body), {credential:'id-token',password:'current-password'})
    return new Response(null, {status:204})
  })
  await assert.rejects(session.linkGoogle('id-token','current-password'), /다시 로그인/)
  await session.acceptLogin(await login().json())
  const saved = sessionStorage.entries
  await session.linkGoogle('id-token','current-password')
  assert.deepEqual(sessionStorage.entries,saved)
  fetch.mock.mockImplementationOnce(async () => new Response(null,{status:401}))
  await assert.rejects(session.linkGoogle('id-token','wrong'), /현재 비밀번호/)
  assert.deepEqual(sessionStorage.entries,saved)
  assert.deepEqual(await session.me(),profile)
  fetch.mock.mockImplementation(async () => new Response(null,{status:401}))
  await assert.rejects(session.linkGoogle('id-token','current-password'), /만료/)
  assert.deepEqual(sessionStorage.entries,[])
})

test('the SOL API requires a verified account and sends only document ID and revision',async t=>{
  const paths=[]
  const session=setup(t,async(url,config)=>{
    if(url==='/api/users/me')return Response.json(profile)
    paths.push(url)
    assert.equal(config.headers.Authorization,'Bearer mock')
    assert.equal(config.cache,'no-store')
    if(config.method==='POST'){
      assert.deepEqual(JSON.parse(config.body),{expectedRevision:2,documentId:4})
      return Response.json({guideId:22},{status:201})
    }
    return Response.json({guideId:22})
  })
  const record={applicationId:10,revision:2,postingText:'private'}
  await assert.rejects(session.library.analyzeApplication(record,4),/로그인/)
  await session.acceptLogin(await login().json())
  const result=await session.library.analyzeApplication(record,4)
  await session.library.readGuide(result.guideId)
  assert.deepEqual(paths,['/api/v1/applications/10/guides/from-saved','/api/v1/guides/22'])
})
test('do not retry a failed generation or expose provider details',async t=>{
  let count=0
  const session=setup(t,async url=>{
    if(url==='/api/users/me')return Response.json(profile)
    count++
    return Response.json({code:'ERR_AI_INVALID_RESULT',message:'sensitive'},{status:502})
  })
  await session.acceptLogin(await login().json())
  await assert.rejects(session.library.analyzeApplication({applicationId:2,revision:1},1),err=>
    err.message.includes('근거')&&!err.message.includes('sensitive'))
  assert.equal(count,1)
})
test('a document response after sign out does not reach the picker',async t=>{
  let release
  const session=setup(t,async url=>url==='/api/users/me'?Response.json(profile):
    new Promise(resolve=>{release=resolve}))
  await session.acceptLogin(await login().json())
  const pending=session.library.readDocument(3)
  session.clear()
  release(new Response('pdf',{headers:{'Content-Type':'application/pdf'}}))
  await assert.rejects(pending,/로그인/)
})
test('only an explicit regeneration sets the bypass flag and never submits the PDF a second time',async t=>{
  const session=setup(t,async(url,config)=>{
    if(url==='/api/users/me')return Response.json(profile)
    assert.equal(url,'/api/v1/applications/10/guides/from-saved')
    assert.deepEqual(JSON.parse(config.body),{expectedRevision:2,documentId:4,forceRegenerate:true})
    return Response.json({guideId:23},{status:201})
  })
  await session.acceptLogin(await login().json())
  await session.library.analyzeApplication({applicationId:10,revision:2},4,undefined,true)
})
