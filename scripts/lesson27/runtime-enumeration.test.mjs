import test from 'node:test'
import assert from 'node:assert/strict'
import {assertLive} from './runtime-gate.mjs'
test('missing listener enumeration is explicit while identity and connectivity remain required',()=>{
 const runtime={roles:{main:{pid:12}},jarSha256:'fixed'}
 const live={roles:{main:{pid:12,sha256:'fixed',classMatched:true,connected:true,artifactPredatesProcess:true,listenerOwnershipVerified:false}},proxy:{loopback:true,configMatched:true,connected:true,listenerOwnershipVerified:false}}
 assert.doesNotThrow(()=>assertLive(runtime,live))
 for(const field of ['connected','classMatched','artifactPredatesProcess'])assert.throws(()=>assertLive(runtime,{...live,roles:{main:{...live.roles.main,[field]:false}}}))
})
