import test from 'node:test'
import assert from 'node:assert/strict'
import { artifactResults, readArtifact, deleteArtifact } from '../artifacts.ts'
import { replaceSession } from '../../utils/sessionRequest.ts'
const id='af91ca33-ef21-4b83-9261-e6c299de1e68', run='bf91ca33-ef21-4b83-9261-e6c299de1e68'
const text='摘录', bytes=new TextEncoder().encode(text)
const hash=Buffer.from(await crypto.subtle.digest('SHA-256',bytes)).toString('hex')
const metadata={schemaVersion:'artifact-excerpt-v1',artifactId:id,runId:run,sha256:hash,sizeBytes:bytes.length,expiresAt:'2099-01-01T00:00:00Z',purpose:'OUTPUT'}
const tools=[{name:'artifact__excerpt_v1',status:'completed',result:JSON.stringify({success:true,data:metadata})}]
function auth(subject='a'){replaceSession({mode:'required',authenticated:true,csrfToken:'csrf',principal:{subjectId:subject,tenantId:'t',loginName:subject,role:'employee'}},null,true)}
test('only complete metadata from completed tools matching this run produces controls',()=>{
 assert.equal(artifactResults(tools,run).length,1)
 assert.equal(artifactResults(tools,id).length,0)
 assert.equal(artifactResults([{...tools[0],status:'running'}],run).length,0)
 for(const data of [{...metadata,excerpt:'body must not be in history'},{...metadata,sizeBytes:8193},{...metadata,artifactId:'../secret'},{...metadata,purpose:'INPUT'}])
  assert.equal(artifactResults([{...tools[0],result:JSON.stringify({success:true,data})}],run).length,0)
})
test('reads text with current credentials and DELETE adds current CSRF; never caches reads',async()=>{
 auth(); const calls=[];const original=global.fetch
 global.fetch=async(url,options)=>{calls.push([url,options]);return options.method==='DELETE'?new Response(null,{status:204}):new Response(bytes,{headers:{'Content-Type':'text/plain;charset=UTF-8'}})}
 try {assert.equal(await readArtifact(metadata),text);assert.equal(await readArtifact(metadata),text);await deleteArtifact(metadata)
 assert.equal(calls.length,3);assert.equal(calls[0][0],`/api/ai/learning/artifacts/${id}?runId=${run}`)
 assert.equal(calls[0][1].cache,'no-store');assert.equal(calls[0][1].credentials,'same-origin');assert.equal(calls[2][1].headers.get('X-CSRF-Token'),'csrf')
 }finally{global.fetch=original}
})
test('oversized streams, wrong hash, invalid UTF8 and wrong media type are rejected',async()=>{
 auth();const original=global.fetch
 try {for(const response of [new Response(new Uint8Array(8193),{headers:{'Content-Type':'text/plain'}}),new Response('wrong',{headers:{'Content-Type':'text/plain'}}),new Response(new Uint8Array([255]),{headers:{'Content-Type':'text/plain'}}),new Response(text,{headers:{'Content-Type':'text/html'}})]){
 global.fetch=async()=>response;await assert.rejects(readArtifact(metadata))
 }}finally{global.fetch=original}
})
test('identity change during streamed body prevents applying bytes from former actor',async()=>{
 auth();const original=global.fetch;let finish
 const body=new ReadableStream({start(controller){finish=()=>{controller.enqueue(bytes);controller.close()}}})
 global.fetch=async()=>new Response(body,{headers:{'Content-Type':'text/plain'}})
 try {const pending=readArtifact(metadata);await new Promise(resolve=>setTimeout(resolve,0));auth('b');finish();await assert.rejects(pending,/STALE_SESSION/)}finally{global.fetch=original}
})
