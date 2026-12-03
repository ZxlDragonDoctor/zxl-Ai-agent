import test from 'node:test'
import assert from 'node:assert/strict'
import {assertControlledArtifact} from './controlled-artifact.mjs'
test('a fresh clean rebuild has its own reviewed hash and cannot silently claim another source',()=>{
 const source='a0a97d754d3f90d9f0029c8d78a98c3c7d7c2e07'
 assert.equal(assertControlledArtifact({sourceCommit:source,jarSha256:'a'.repeat(64)}),source)
 assert.throws(()=>assertControlledArtifact({jarSha256:'a'.repeat(64)}),/source/)
 assert.throws(()=>assertControlledArtifact({sourceCommit:'b'.repeat(40),jarSha256:'a'.repeat(64)}),/source/)
 assert.throws(()=>assertControlledArtifact({sourceCommit:source,jarSha256:'bad'}),/SHA256/)
})
