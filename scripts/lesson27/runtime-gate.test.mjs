import test from 'node:test'
import assert from 'node:assert/strict'
import {assertLive} from './runtime-gate.mjs'
test('live identity rejects stale PID, artifact and unproven proxy',()=>{
 const runtime={roles:{main:{pid:12}},jarSha256:'fixed'}
 const live={roles:{main:{pid:12,sha256:'fixed',classMatched:true,connected:true,artifactPredatesProcess:true}},proxy:{loopback:true,configMatched:true,connected:true}}
 assert.doesNotThrow(()=>assertLive(runtime,live))
 assert.throws(()=>assertLive(runtime,{...live,roles:{main:{pid:13,sha256:'fixed',classMatched:true,connected:true,artifactPredatesProcess:true}}}),/PID/)
 assert.throws(()=>assertLive(runtime,{...live,roles:{main:{pid:12,sha256:'other'}}}),/artifact/)
 assert.throws(()=>assertLive(runtime,{...live,proxy:{loopback:false,configMatched:true}}),/loopback/)
 assert.throws(()=>assertLive(runtime,{...live,proxy:{loopback:true,configMatched:false}}),/config/)
})
