import test from 'node:test'
import assert from 'node:assert/strict'
import { refreshAuth } from '../auth.ts'
import { replaceSession, sessionState } from '../../utils/sessionRequest.ts'

const alice = { mode:'required', authenticated:true, csrfToken:'csrf-a',
  principal:{subjectId:'alice',tenantId:'tenant-a',loginName:'alice',role:'employee'} }

test('missing or unavailable identity endpoints fail closed and clear the previous actor', async () => {
  const original = globalThis.fetch
  try {
    for (const status of [401,403,404,500,503]) {
      replaceSession(alice)
      globalThis.fetch = async () => new Response('{}',{status,headers:{'Content-Type':'application/json'}})
      if (status === 404) await assert.rejects(refreshAuth(),{code:'AUTH_STATUS_UNAVAILABLE'})
      else await assert.rejects(refreshAuth(),`HTTP ${status} must not select demo mode`)
      assert.equal(sessionState().status,null,`HTTP ${status} must not preserve or downgrade the actor`)
    }
  } finally { globalThis.fetch=original;replaceSession(null) }
})

test('a real fetch connection failure does not infer legacy demo mode', async () => {
  const original = globalThis.fetch
  try {
    replaceSession(alice)
    globalThis.fetch = async () => { throw new TypeError('Failed to fetch') }
    await assert.rejects(refreshAuth())
    assert.equal(sessionState().status,null)
  } finally { globalThis.fetch=original;replaceSession(null) }
})

test('only a successful explicit backend status enables the legacy classroom', async () => {
  const original = globalThis.fetch
  try {
    replaceSession(null)
    globalThis.fetch = async () => new Response(JSON.stringify({mode:'legacy-demo',authenticated:false,principal:null,csrfToken:null}),
      {status:200,headers:{'Content-Type':'application/json'}})
    await refreshAuth()
    assert.deepEqual(sessionState().status,{mode:'legacy-demo',authenticated:false,csrfToken:null})
  } finally { globalThis.fetch=original;replaceSession(null) }
})
