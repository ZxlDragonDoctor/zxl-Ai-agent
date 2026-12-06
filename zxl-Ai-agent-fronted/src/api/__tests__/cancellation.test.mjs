import test from 'node:test'
import assert from 'node:assert/strict'
import { cancelBeforeDisconnect } from '../cancellation.ts'
import { replaceSession } from '../../utils/sessionRequest.ts'
const run='af91ca33-ef21-4b83-9261-e6c299de1e68'
const auth=()=>replaceSession({mode:'required',authenticated:true,csrfToken:'current-csrf',principal:{subjectId:'a',tenantId:'t',role:'employee',loginName:'a'}},null,true)
test('cancel uses current CSRF and waits for acknowledgement before disconnect',async()=>{
 auth();const old=global.fetch;let finish,closed=0
 global.fetch=(url,init)=>{assert.equal(url,`/api/ai/agent/runs/${run}/cancel`);assert.equal(init.method,'POST');assert.equal(init.headers.get('X-CSRF-Token'),'current-csrf');return new Promise(resolve=>finish=()=>resolve(Response.json({runId:run,requested:true})))}
 try{const pending=cancelBeforeDisconnect(run,()=>closed++);assert.equal(closed,0);finish();assert.equal((await pending).requested,true);assert.equal(closed,1)}finally{global.fetch=old}
})
test('denied cancellation and malformed receipts never disconnect',async()=>{
 auth();const old=global.fetch;let closed=0
 try{for(const reply of [Response.json({code:'FORBIDDEN'},{status:403}),Response.json({runId:run,requested:'yes'}),Response.json({runId:'other',requested:true})]){global.fetch=async()=>reply;await assert.rejects(cancelBeforeDisconnect(run,()=>closed++))}assert.equal(closed,0)}finally{global.fetch=old}
})
test('a changed conversation or identity cannot disconnect the replacement stream',async()=>{
 auth();const old=global.fetch;let closed=0
 try{global.fetch=async()=>Response.json({runId:run,requested:false});await cancelBeforeDisconnect(run,()=>closed++,()=>false);assert.equal(closed,0)
 global.fetch=async()=>{auth();return Response.json({runId:run,requested:true})};await assert.rejects(cancelBeforeDisconnect(run,()=>closed++),/STALE_SESSION/);assert.equal(closed,0)}finally{global.fetch=old}
})

test('identity changed while receipt body is pending cannot disconnect',async()=>{
 auth();const old=global.fetch;let release,started,closed=0
 const reading=new Promise(resolve=>started=resolve)
 global.fetch=async()=>({ok:true,status:200,json:()=>{started();return new Promise(resolve=>release=()=>resolve({runId:run,requested:true}))}})
 try{const pending=cancelBeforeDisconnect(run,()=>closed++);await reading;auth();release();await assert.rejects(pending,/STALE_SESSION/);assert.equal(closed,0)}finally{global.fetch=old}
})
