import test from 'node:test'
import assert from 'node:assert/strict'
import { createReaderScrollSync, shouldPersistReaderScroll } from '../readerScrollSync.ts'

function clock() {
  const pending = []
  return {
    frame: () => new Promise(resolve => pending.push(resolve)),
    async tick() { assert.ok(pending.length); pending.shift()(); await Promise.resolve() },
  }
}

test('restore holds programmatic events until the target reader has settled, then permits new scrolling', async () => {
  const time = clock(), sync = createReaderScrollSync(time.frame), reader = { scrollTop: 800 }
  const restoring = sync.synchronize('lesson-17', reader, 240)
  assert.equal(reader.scrollTop, 240)
  assert.equal(sync.accepts('lesson-17', reader), false)
  for (let i = 0; i < 3; i++) await time.tick()
  assert.equal(await restoring, true)
  assert.equal(sync.accepts('lesson-17', reader), true)
  reader.scrollTop = 280
  assert.equal(shouldPersistReaderScroll(240, reader.scrollTop), true)
})

test('superseded frames cannot write the next reader or claim its node', async () => {
  const time = clock(), sync = createReaderScrollSync(time.frame)
  const first = { scrollTop: 0 }, next = { scrollTop: 0 }
  const old = sync.synchronize('old', first, 300)
  const latest = sync.synchronize('next', next, 90)
  await time.tick()
  assert.equal(await old, false)
  assert.equal(first.scrollTop, 300)
  assert.equal(next.scrollTop, 90)
  for (let i = 0; i < 3; i++) await time.tick()
  assert.equal(await latest, true)
  assert.equal(sync.accepts('old', next), false)
  assert.equal(sync.accepts('next', first), false)
  assert.equal(sync.accepts('next', next), true)
})

test('unmount invalidates queued frames and does not block a later reader', async () => {
  const time = clock(), sync = createReaderScrollSync(time.frame), first = { scrollTop: 50 }
  const obsolete = sync.synchronize('lesson-17', first, 0)
  sync.invalidate()
  first.scrollTop = 400
  await time.tick()
  assert.equal(await obsolete, false)
  assert.equal(first.scrollTop, 400, 'obsolete callback must not reposition detached reader')
  assert.equal(sync.accepts('lesson-17', first), false)
  const next = { scrollTop: 0 }, resumed = sync.synchronize('lesson-18', next, 25)
  for (let i = 0; i < 3; i++) await time.tick()
  assert.equal(await resumed, true)
  assert.equal(sync.accepts('lesson-18', next), true)
})

test('live source predicate rejects a reader replaced before its next frame', async () => {
  const time = clock(), sync = createReaderScrollSync(time.frame), reader = { scrollTop: 0 }
  let current = true
  const obsolete = sync.synchronize('lesson-17', reader, 180, () => current)
  current = false
  reader.scrollTop = 70
  await time.tick()
  assert.equal(await obsolete, false)
  assert.equal(reader.scrollTop, 70)
  assert.equal(sync.accepts('lesson-17', reader), false)
})

test('initial zero and unchanged positions preserve empty records, notes and timestamps', () => {
  assert.equal(shouldPersistReaderScroll(undefined, 0), false)
  assert.equal(shouldPersistReaderScroll(240, 240), false)
  assert.equal(shouldPersistReaderScroll(undefined, 20), true)
  assert.equal(shouldPersistReaderScroll(240, 0), true)
  for (const invalid of [-1, NaN, Infinity]) assert.equal(shouldPersistReaderScroll(0, invalid), false)
})
