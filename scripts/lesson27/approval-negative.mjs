import fs from 'node:fs'
import {createSession,record,recordedRequest} from './negative-session.mjs'
import {inspectLive} from './runtime-gate.mjs'
import path from 'node:path'
import {createHash} from 'node:crypto'
import assert from 'node:assert/strict'
import {execFileSync} from 'node:child_process'
import {pathToFileURL} from 'node:url'
const BASELINE={sourceCommit:'8fb95a779112f80a0bb0ea2174f9d47e5d98f5af',jarSha256:'d7cfcc0c29c6d387e47f3bfe00fb7e435c43ee34a003d810128ca5a78777a219'}
export function assertRuntime(runtime,expected=BASELINE){
 assert.match(expected.sourceCommit,/^[a-f0-9]{40}$/,'reviewed source commit required')
 assert.match(expected.jarSha256,/^[a-f0-9]{64}$/,'reviewed artifact hash required')
 assert.equal(runtime.sourceCommit,expected.sourceCommit,'fixed artifact required')
 assert.equal(runtime.jarSha256,expected.jarSha256,'fixed artifact hash required')
 assert.deepEqual(Object.keys(runtime.roles??{}).sort(),['main','mcp','worker'],'all three runtime roles required')
 for(const [role,port] of Object.entries({main:18561,worker:18562,mcp:18563})){
  assert.equal(runtime.roles[role].port,port,'dedicated role port required')
  assert.ok(Number.isInteger(runtime.roles[role].pid)&&runtime.roles[role].pid>0,'live PID required')
 }
 assert.equal(new Set(Object.values(runtime.roles).map(r=>r.pid)).size,3,'distinct runtime roles required')
}
export function binding(d){return {version:d.version,operationId:d.operationId,fingerprint:d.fingerprint}}
export function coverage(rows){
 const expected=[]
 for(const label of ['a','b'])for(const [stage,code] of [['unapproved execute','APPROVAL_NOT_GRANTED'],['wrong fingerprint','APPROVAL_BINDING_MISMATCH'],['wrong version','APPROVAL_BINDING_MISMATCH']])expected.push({label,stage,http:409,code})
 expected.push({label:'a',stage:'rejected execute',http:409,code:'APPROVAL_NOT_GRANTED'},{label:'b',stage:'revoked original session execute',http:401,code:'UNAUTHENTICATED'},{label:'b',stage:'original session confirmed revoked',sameCookie:true,revoked:true})
 const missing=expected.filter(wanted=>!rows.some(row=>Object.entries(wanted).every(([key,value])=>row[key]===value)))
 return {complete:missing.length===0,missing}
}
async function main(){
 const root='target/lesson27-private',runtime=JSON.parse(fs.readFileSync(root+'/runtime.json'))
 let expected=BASELINE
 if(process.env.LESSON27_EXPECTED_MANIFEST){
  const manifest=path.resolve(process.env.LESSON27_EXPECTED_MANIFEST),relative=path.relative(path.resolve(root),manifest)
  assert.ok(relative&&!relative.startsWith('..'+path.sep)&&relative!=='..'&&!path.isAbsolute(relative),'reviewed manifest must be private and local')
  expected=JSON.parse(fs.readFileSync(manifest))
 }
 assertRuntime(runtime,expected)
 const live=inspectLive(runtime)
 const dir=(process.env.LESSON27_NEGATIVE_OUTPUT ?? path.join(root,'negative-'+new Date().toISOString().replaceAll(/[:.]/g,'-')))
 assert.ok(path.resolve(dir).startsWith(path.resolve(root)+path.sep));
 fs.mkdirSync(dir,{recursive:true})
 fs.writeFileSync(dir+'/runtime-verified.json',JSON.stringify(live,null,2))
 const observations=fs.existsSync(dir+'/observations.json')?JSON.parse(fs.readFileSync(dir+'/observations.json')).checks:[];
 const save=()=>fs.writeFileSync(dir+'/observations.json',JSON.stringify({sourceCommit:runtime.sourceCommit,checks:observations,...coverage(observations)},null,2));
 const base='http://127.0.0.1:5232', pg=sql=>JSON.parse(execFileSync('docker',['exec','lesson24-ci-pg','psql','-U','postgres','-d','lesson27_acceptance','-Atqc',sql],{encoding:'utf8',windowsHide:true}))
 function snapshot(){return pg("SELECT json_build_object('tickets',(SELECT json_agg(x ORDER BY tenant_id,operation_id) FROM (SELECT tenant_id,operation_id,ticket_id FROM lesson17.approved_ticket WHERE tenant_id IN ('lesson27-a','lesson27-b'))x),'unknown',(SELECT json_agg(x ORDER BY tenant_id,account_id,call_id) FROM (SELECT tenant_id,account_id,call_id,state FROM lesson17.token_budget_call WHERE tenant_id IN ('lesson27-a','lesson27-b') AND state='UNKNOWN')x))")}
 const original=fs.existsSync(dir+'/before.json')?JSON.parse(fs.readFileSync(dir+'/before.json')):snapshot();fs.writeFileSync(dir+'/before.json',JSON.stringify(original))
 function unchanged(stage){const now=snapshot();assert.deepEqual(now.tickets,original.tickets,'existing tickets changed at '+stage);for(const old of original.unknown??[])assert.ok((now.unknown??[]).some(row=>JSON.stringify(row)===JSON.stringify(old)),'old UNKNOWN changed at '+stage)}
 async function login(label,role){
  const c=JSON.parse(fs.readFileSync(root+'/credentials-'+label+'-'+role+'.json'));assert.equal(c.tenantId,'lesson27-'+label)
  const client=createSession(base)
  const req=(route,body,freeze=false)=>recordedRequest(dir+'/http-steps.json',label+' '+role+' '+route,()=>client.request('/api'+route,body,freeze))
  await req('/auth/status')
  const result=await req('/auth/login',{tenantId:c.tenantId,loginName:c.loginName,password:c.password})
  assert.equal(result.http,200)
  return {req,preserve:file=>client.preserve(file),session:()=>client.cookie().split('; ').find(s=>s.startsWith('ZXL_SESSION='))?.slice('ZXL_SESSION='.length)}
 }
 for(const label of ['a','b']){
  if(fs.existsSync(dir+'/draft-'+label+'.json')){observations.push({label,stage:'existing attempt retained; no retry'});continue}
  const employee=await login(label,'employee'),reviewer=await login(label,'ticket-approver')
  const conversation=await employee.req('/conversations',{title:'Approval negative acceptance',agentType:'it-ticket-skill'});assert.equal(conversation.http,201)
  const streamed=await employee.req('/ai/agent/chat',{message:'SSO登录报错SSO-401，账号锁定，重登仍无法进入。请按知识库给出简短处理建议和待审批工单草稿。',conversationId:conversation.data.id,skillId:'it-ticket-analysis',skillVersion:'v5'});assert.equal(streamed.http,200)
  const events=streamed.data.split(/\r?\n/).filter(l=>l.startsWith('data:')).flatMap(l=>{try{return [JSON.parse(l.slice(5))]}catch{return []}})
  const terminal=events.find(e=>e.type==='SKILL_TERMINAL'),end=terminal&&JSON.parse(terminal.content)
  fs.writeFileSync(dir+'/draft-'+label+'.json',JSON.stringify({conversationId:conversation.data.id,terminal:end}))
  if(end?.status!=='SUCCEEDED'){observations.push({label,stage:'draft',status:end?.status??'missing',code:end?.code??null});save();unchanged('draft failed');continue}
  assert.equal(end.snapshot.definition.version,'v5');assert.equal(end.snapshot.definition.budgetMs,30000)
  const proposal=await employee.req('/ai/learning/ticket-proposals',{conversationId:conversation.data.id,runId:end.snapshot.runId});assert.equal(proposal.http,200);assert.equal(proposal.data.outcome,'PENDING')
  const id=proposal.data.proposalId;assert.match(id,/^[a-f0-9-]{36}$/)
  const details=await reviewer.req('/ai/learning/ticket-approvals/'+id);assert.equal(details.http,200)
  const prefix='/ai/learning/ticket-approvals/'+id
  async function expect(stage,route,body,http,code,freeze=false){const result=await reviewer.req(route,body,freeze);record(dir+'/http-steps.json',{label,proposalId:id,stage,http:result.http,code:result.data?.code??null});assert.equal(result.http,http,stage);assert.equal(result.data.code,code,stage);unchanged(stage);observations.push({label,proposalId:id,stage,http,code});save()}
  await expect('unapproved execute',prefix+'/execute',binding(details.data),409,'APPROVAL_NOT_GRANTED')
  await expect('wrong fingerprint',prefix+'/review',{...binding(details.data),fingerprint:'0'.repeat(64),decision:'APPROVED'},409,'APPROVAL_BINDING_MISMATCH')
  await expect('wrong version',prefix+'/review',{...binding(details.data),version:2,decision:'APPROVED'},409,'APPROVAL_BINDING_MISMATCH')
  if(label==='a'){
   const rejected=await reviewer.req(prefix+'/review',{...binding(details.data),decision:'REJECTED'});assert.equal(rejected.data.outcome,'REJECTED')
   await expect('rejected execute',prefix+'/execute',{...binding(details.data),version:2},409,'APPROVAL_NOT_GRANTED')
  }else{
   const approved=await reviewer.req(prefix+'/review',{...binding(details.data),decision:'APPROVED'});assert.equal(approved.data.outcome,'APPROVED')
   const rawSession=reviewer.session();assert.ok(rawSession);fs.writeFileSync(dir+'/reviewer-original-cookie-'+label+'.json',JSON.stringify({credential:rawSession}))
   reviewer.preserve(dir+'/reviewer-original-context-'+label+'.json');const logout=await reviewer.req('/auth/logout',{},true);record(dir+'/http-steps.json',{label,stage:'logout',http:logout.http});assert.equal(logout.http,204)
   await expect('revoked original session execute',prefix+'/execute',{...binding(details.data),version:2},401,'UNAUTHENTICATED',true)
   const check=pg("SELECT json_build_object('revoked',revoked_at IS NOT NULL) FROM lesson17.auth_session WHERE credential_hash='"+createHash("sha256").update(rawSession).digest("hex")+"'")
   assert.equal(check.revoked,true);observations.push({label,stage:'original session confirmed revoked',sameCookie:true,revoked:true})
  }
  unchanged('end '+label)
  save()
 }
 unchanged('final');save();console.log('Private acceptance output '+dir)
 if(!coverage(observations).complete)throw new Error('Approval negative gate incomplete; retained partial observations and model failures')
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href)main().catch(e=>{console.error(e.message);process.exitCode=1})
