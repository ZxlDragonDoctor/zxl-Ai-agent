import test from 'node:test'
import assert from 'node:assert/strict'
import {assertRuntime} from './approval-negative.mjs'
test('fixed acceptance runtime requires all three correctly configured roles',()=>{
 const r={sourceCommit:'8fb95a779112f80a0bb0ea2174f9d47e5d98f5af',jarSha256:'d7cfcc0c29c6d387e47f3bfe00fb7e435c43ee34a003d810128ca5a78777a219',roles:{main:{pid:1,port:18561},worker:{pid:2,port:18562},mcp:{pid:3,port:18563}}}
 assert.doesNotThrow(()=>assertRuntime(r));assert.throws(()=>assertRuntime({...r,roles:{main:r.roles.main}}),/roles/)
 assert.throws(()=>assertRuntime({...r,roles:{...r.roles,worker:{pid:2,port:9999}}}),/port/)
 assert.throws(()=>assertRuntime({...r,jarSha256:'unverified'}),/artifact/)
})
