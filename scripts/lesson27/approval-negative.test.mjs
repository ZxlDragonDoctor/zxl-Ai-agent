import test from 'node:test'
import assert from 'node:assert/strict'
import { binding, assertRuntime } from './approval-negative.mjs'
test('fixed local artifact and parameter mutation guards',()=>{
 assert.throws(()=>assertRuntime({sourceCommit:'other'}),/artifact/)
 assert.deepEqual(binding({version:1,operationId:'run',fingerprint:'a'.repeat(64)}),{version:1,operationId:'run',fingerprint:'a'.repeat(64)})
})
