import test from 'node:test'
import assert from 'node:assert/strict'
import { runProbe, validateProbe } from './http-connection-probe.mjs'

test('loopback experiment records received POST separately from successful response', {timeout:50000}, () => {
  const report=runProbe()
  assert.equal(report.scope,'LOOPBACK_SYNTHETIC_ONLY')
  assert.equal(report.scenarios.length,4)
  assert.ok(report.scenarios.every(row=>row.first.success && row.postsObserved>=2))
  assert.ok(report.scenarios.some(row=>row.mode==='FORCED_RESET_AFTER_REUSED_POST' && row.client==='SHARED_DEFAULT'))
  assert.equal(report.supplierRootCause,'UNKNOWN')
})
function fixture(){return {scope:'LOOPBACK_SYNTHETIC_ONLY',supplierRootCause:'UNKNOWN',responseLossObserved:false,scenarios:
  ['SERVER_CLOSES_IDLE_SOCKET','FORCED_RESET_AFTER_REUSED_POST'].flatMap(mode=>['SHARED_DEFAULT','FRESH'].map(client=>
    ({mode,client,first:{success:true},second:{success:true},postsObserved:2,connections:2,forcedResets:0,responseLossObserved:false})))}}
test('validator rejects a claimed response-loss observation with no server receipt', () => {
  const report=fixture();report.responseLossObserved=true
  Object.assign(report.scenarios[2],{second:{success:false},postsObserved:1,forcedResets:1,responseLossObserved:true})
  assert.throws(()=>validateProbe(report),/observe both full POSTs/)
})
test('a JDK retry may recover the forced reset without an observed response failure',()=>{
  const report=fixture();Object.assign(report.scenarios[2],{postsObserved:3,forcedResets:1})
  assert.doesNotThrow(()=>validateProbe(report));assert.equal(report.responseLossObserved,false)
})
test('claiming response loss when a response succeeded is rejected',()=>{
  const report=fixture();report.responseLossObserved=true
  Object.assign(report.scenarios[2],{forcedResets:1,responseLossObserved:true})
  assert.throws(()=>validateProbe(report))
})
