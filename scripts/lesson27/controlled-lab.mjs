import fs from 'node:fs'
import path from 'node:path'
import assert from 'node:assert/strict'
import {execFileSync} from 'node:child_process'
import {createSession,recordedRequest} from './negative-session.mjs'
import {assertControlledArtifact} from './controlled-artifact.mjs'
const file=path.resolve(process.argv[2]??'')
assert.ok(file.startsWith(path.resolve('target/lesson27_negative_fixture_') ))
const m=JSON.parse(fs.readFileSync(file)),dir=path.dirname(file)
assert.equal(m.kind,'controlled-model-not-provider');assert.match(m.database,/^lesson27_negative_fixture_\d{8}_\d{6}$/)
assertControlledArtifact(m)
execFileSync('powershell',['-NoProfile','-File','scripts/lesson27/verify-controlled-lab.ps1','-Manifest',file],{stdio:['ignore','pipe','pipe'],timeout:30000})
const sql=q=>JSON.parse(execFileSync('docker',['exec','lesson24-ci-pg','psql','-U','postgres','-d',m.database,'-Atqc',q],{encoding:'utf8'}))
function tickets(){return sql("SELECT COALESCE(json_agg(t ORDER BY operation_id),'[]'::json) FROM (SELECT tenant_id,operation_id,ticket_id FROM lesson17.approved_ticket)t")}
const before=dir+'/tickets-before.json'
if(!fs.existsSync(before))fs.writeFileSync(before,JSON.stringify(tickets()))
async function login(label,role){
 const c=JSON.parse(fs.readFileSync('target/lesson27-private/credentials-'+label+'-'+role+'.json'));assert.equal(c.tenantId,'lesson27-'+label)
 const s=createSession('http://127.0.0.1:5362')
 const req=(route,body,freeze=false)=>recordedRequest(dir+'/journal.json',label+' '+role+' '+route,()=>s.request('/api'+route,body,freeze))
 await req('/auth/status');assert.equal((await req('/auth/login',{tenantId:c.tenantId,loginName:c.loginName,password:c.password})).http,200)
 return {req,preserve:p=>s.preserve(p)}
}
if(!fs.existsSync(dir+'/seed-complete.json')){
 for(const label of ['a','b']){
  const maintainer=await login(label,'knowledge-maintainer')
  const response=await maintainer.req('/ai/learning/knowledge/documents',{documentId:'controlled-policy-'+label,sourceName:'controlled-policy.md',content:fs.readFileSync('target/lesson27-private/source-'+label+'.md','utf8')})
  fs.writeFileSync(dir+'/seed-'+label+'.json',JSON.stringify(response));assert.equal(response.http,200)
 }
 fs.writeFileSync(dir+'/seed-complete.json',JSON.stringify({kind:'formal-import-controlled-vector',semanticQualityValidated:false}))
}
for(const label of ['a','b']){
 const output=dir+'/proposal-'+label+'.json';if(fs.existsSync(output))continue
 const employee=await login(label,'employee')
 const conversation=await employee.req('/conversations',{title:'受控模型审批权限实验',agentType:'it-ticket-skill'});assert.equal(conversation.http,201)
 const response=await employee.req('/ai/agent/chat',{message:'SSO登录报错SSO-401，账号锁定，重登仍无法进入。请按知识库给出简短处理建议和待审批工单草稿。',conversationId:conversation.data.id,skillId:'it-ticket-analysis',skillVersion:'v5'})
 const attempt=Date.now();fs.writeFileSync(dir+'/events-'+label+'-'+attempt+'.txt',response.data)
 const events=response.data.split(/\r?\n/).filter(l=>l.startsWith('data:')).flatMap(l=>{try{return [JSON.parse(l.slice(5))]}catch{return []}})
 const end=JSON.parse(events.find(e=>e.type==='SKILL_TERMINAL').content)
 fs.writeFileSync(dir+'/terminal-'+label+'-'+attempt+'.json',JSON.stringify(end,null,2));assert.equal(end.status,'SUCCEEDED')
 const proposal=await employee.req('/ai/learning/ticket-proposals',{conversationId:conversation.data.id,runId:end.snapshot.runId});assert.equal(proposal.http,200);assert.equal(proposal.data.outcome,'PENDING')
 fs.writeFileSync(output,JSON.stringify(proposal.data,null,2))
}
assert.deepEqual(tickets(),JSON.parse(fs.readFileSync(before)))
console.log('Controlled proposals retained PENDING; private manifest '+file)
