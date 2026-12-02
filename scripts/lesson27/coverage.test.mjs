import test from 'node:test'
import assert from 'node:assert/strict'
import {coverage} from './approval-negative.mjs'
test('partial model failure or rejected-session evidence gaps cannot become a passing gate',()=>{
 assert.equal(coverage([{label:'a',stage:'draft',status:'FAILED'}]).complete,false)
 const rows=[]
 for(const label of ['a','b']){
  for(const [stage,code] of [['unapproved execute','APPROVAL_NOT_GRANTED'],['wrong fingerprint','APPROVAL_BINDING_MISMATCH'],['wrong version','APPROVAL_BINDING_MISMATCH']])rows.push({label,stage,http:409,code})
 }
 rows.push({label:'a',stage:'rejected execute',http:409,code:'APPROVAL_NOT_GRANTED'},{label:'b',stage:'revoked original session execute',http:401,code:'UNAUTHENTICATED'})
 assert.equal(coverage(rows).complete,false,'401 alone does not prove the original session was revoked')
 rows.push({label:'b',stage:'original session confirmed revoked',sameCookie:true,revoked:true})
 assert.equal(coverage(rows).complete,true)
 assert.equal(coverage(rows.map(r=>r.stage==='wrong fingerprint'?{...r,http:200}:r)).complete,false)
})
