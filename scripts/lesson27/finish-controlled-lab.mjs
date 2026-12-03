import fs from 'node:fs'
import path from 'node:path'
import assert from 'node:assert/strict'
import {createHash} from 'node:crypto'
import {execFileSync} from 'node:child_process'
import {createSession,recordedRequest} from './negative-session.mjs'
import {binding} from './approval-negative.mjs'
const file=path.resolve(process.argv[2]),dir=path.dirname(file),m=JSON.parse(fs.readFileSync(file))
execFileSync('powershell',['-NoProfile','-File','scripts/lesson27/verify-controlled-lab.ps1','-Manifest',file],{stdio:['ignore','pipe','pipe'],timeout:30000})
assert.match(m.database,/^lesson27_negative_fixture_\d{8}_\d{6}$/)
const sql=q=>JSON.parse(execFileSync('docker',['exec','lesson24-ci-pg','psql','-U','postgres','-d',m.database,'-Atqc',q],{encoding:'utf8'}))
const tickets=()=>sql("SELECT COALESCE(json_agg(t ORDER BY operation_id),'[]'::json) FROM (SELECT tenant_id,operation_id,ticket_id FROM lesson17.approved_ticket)t")
const before=JSON.parse(fs.readFileSync(dir+'/tickets-before.json'))
const unchanged=()=>assert.deepEqual(tickets(),before)
for(const label of ['a','b']){
 const id=JSON.parse(fs.readFileSync(dir+'/proposal-'+label+'.json')).proposalId;assert.match(id,/^[a-f0-9-]{36}$/)
 const c=JSON.parse(fs.readFileSync('target/lesson27-private/credentials-'+label+'-ticket-approver.json')),s=createSession('http://127.0.0.1:5362')
 const req=(route,body,freeze=false)=>recordedRequest(dir+'/finish-journal.json',label+' '+route,()=>s.request('/api'+route,body,freeze))
 await req('/auth/status');assert.equal((await req('/auth/login',{tenantId:c.tenantId,loginName:c.loginName,password:c.password})).http,200)
 const prefix='/ai/learning/ticket-approvals/'+id,detail=await req(prefix);assert.equal(detail.http,200)
 if(label==='a'){
  assert.equal(detail.data.outcome,'REJECTED','UI rejection must happen first')
  const response=await req(prefix+'/execute',binding(detail.data));assert.equal(response.http,409);assert.equal(response.data.code,'APPROVAL_NOT_GRANTED')
 }else{
  assert.equal(detail.data.outcome,'PENDING','Do not replace existing approved reviewer')
  const approved=await req(prefix+'/review',{...binding(detail.data),decision:'APPROVED'});assert.equal(approved.http,200);assert.equal(approved.data.outcome,'APPROVED')
  const original=dir+'/reviewer-original-b.json';s.preserve(original)
  const raw=JSON.parse(fs.readFileSync(original)).cookie.split('; ').find(x=>x.startsWith('ZXL_SESSION=')).slice(12)
  assert.equal((await req('/auth/logout',{},true)).http,204)
  const response=await req(prefix+'/execute',binding(approved.data),true);assert.equal(response.http,401);assert.equal(response.data.code,'UNAUTHENTICATED')
  const row=sql("SELECT json_build_object('revoked',revoked_at IS NOT NULL) FROM lesson17.auth_session WHERE credential_hash='"+createHash('sha256').update(raw).digest('hex')+"'");assert.equal(row.revoked,true)
  fs.writeFileSync(dir+'/revoked-proof.json',JSON.stringify({originalSessionRevoked:true,sameCookieReplay:true,http:401}))
 }
 unchanged()
}
fs.writeFileSync(dir+'/approval-control-result.json',JSON.stringify({kind:'controlled-model-not-provider',rejectedExecute:409,revokedSameCookieExecute:401,noAdditionalTickets:true}))
console.log('Controlled approval HTTP controls verified; no additional tickets')
