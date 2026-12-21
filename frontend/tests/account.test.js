import test from 'node:test'
import assert from 'node:assert/strict'
import { canAuthenticate, createAccountSession } from '../src/account.js'

const email = 'demo@example.invalid'
const profile = { userId: 1, email, name: '테스트' }
const login = () => Response.json({ accessToken: 'mock', tokenType: 'Bearer', expiresIn: 1800 })

function setup(t, handler) {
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
  const session = createAccountSession()
  t.after(() => {
    session.clear()
    delete globalThis.location
    if (storage) Object.defineProperty(globalThis, 'sessionStorage', storage)
    else delete globalThis.sessionStorage
  })
  return session
}

const selection={companyId:7,year:2026,previousRceptNo:'20260814002448',currentRceptNo:'20261116001319'}

test('only verified sessions can request an interpretation, with two filing IDs and no document or free text', async t=>{
  const session=setup(t, async (url,config)=>{
    if (url==='/api/users/me') return Response.json(profile)
    assert.equal(url,'/api/v1/companies/7/disclosures/changes/interpret?year=2026&previousRceptNo=20260814002448&currentRceptNo=20261116001319')
    assert.equal(config.method,'POST')
    assert.equal(config.body,undefined)
    assert.equal(config.headers.Authorization,'Bearer mock')
    assert.equal(config.credentials,'omit')
    assert.equal(config.redirect,'error')
    return Response.json({reused:false})
  })
  await assert.rejects(session.interpretChanges(selection),/로그인/)
  await session.acceptLogin(await login().json())
  for(const invalid of [{companyId:'7/x'},{year:null},{currentRceptNo:selection.previousRceptNo},{previousRceptNo:'1234'}]){
    await assert.rejects(session.interpretChanges({...selection,...invalid}),TypeError)
  }
  assert.deepEqual(await session.interpretChanges({...selection,pdf:'secret',text:'ignore'}),{reused:false})
  assert.equal(fetch.mock.callCount(),2)
})

test('interpretation HTTP failures are not account conflicts and only a revoked bearer expires the session', async t=>{
  const session=setup(t,async()=>Response.json(profile))
  await session.acceptLogin(await login().json())
  for(const status of [409,422,429,502,503]){
    fetch.mock.mockImplementationOnce(async()=>new Response(null,{status}))
    await assert.rejects(session.interpretChanges(selection),{status})
    assert.equal(session.persisted,true)
  }
  fetch.mock.mockImplementationOnce(async()=>new Response(null,{status:401}))
  await assert.rejects(session.interpretChanges(selection),/만료/)
  assert.equal(session.persisted,false)
})

test('a late interpretation from the previous session cannot replace the new account’s result',async t=>{
  const session=setup(t,async()=>Response.json(profile))
  await session.acceptLogin(await login().json())
  const late=Promise.withResolvers()
  fetch.mock.mockImplementationOnce(()=>late.promise)
  const pending=session.interpretChanges(selection)
  await session.acceptLogin({...await login().json(),accessToken:'new'})
  late.resolve(Response.json({reused:true}))
  await assert.rejects(pending,/로그인/)
  assert.deepEqual(await session.me(),profile)
})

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
      JSON.stringify({accessToken:'mock', expiresAt:start+3600000})]) {
    sessionStorage.setItem(key,invalid)
    assert.equal(await session.restore(), null)
    assert.deepEqual(sessionStorage.entries, [])
  }
  assert.equal(fetch.mock.callCount(), 1)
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
