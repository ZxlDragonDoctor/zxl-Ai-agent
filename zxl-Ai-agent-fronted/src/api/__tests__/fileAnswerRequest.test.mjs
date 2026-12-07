import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { replaceSession } from '../../utils/sessionRequest.ts'
const source=(await readFile(new URL('../chat.js',import.meta.url),'utf8')).replace("import { sessionFetch, sessionGeneration } from '../utils/sessionRequest.ts'",`import { sessionFetch, sessionGeneration } from '${new URL('../../utils/sessionRequest.ts',import.meta.url).href}'`).replace("import { API_BASE as BASE_URL } from './base'","const BASE_URL='/api'")
const api=await import(`data:text/javascript;base64,${Buffer.from(source).toString('base64')}`)
test('separate document/question uses dedicated endpoint and exactly three fields',async()=>{
 const old=global.fetch,calls=[];global.fetch=async(url,options)=>{calls.push([url,JSON.parse(options.body)]);return Response.json({code:'EXPECTED'},{status:400})}
 try{api.chatWithFileAnswerSse('what?','source document',()=>{},()=>{},undefined,'af91ca33-ef21-4b83-9261-e6c299de1e68');await new Promise(r=>setImmediate(r));assert.deepEqual(calls,[['/api/ai/agent/file-answer',{conversationId:'af91ca33-ef21-4b83-9261-e6c299de1e68',question:'what?',document:'source document'}]])}finally{global.fetch=old}
})
test('UTF8 limits, NUL and unpaired surrogates fail before any request',()=>{
 const old=global.fetch;let calls=0;global.fetch=()=>{calls++}
 try{for(const document of ['', ' ', '\0','\ud800','x'.repeat(8193),'汉'.repeat(2731)])assert.throws(()=>api.chatWithFileAnswerSse('q',document,()=>{},()=>{},undefined,'id'))
 for(const question of ['', '\0','\udc00','x'.repeat(2001)])assert.throws(()=>api.chatWithFileAnswerSse(question,'doc',()=>{},()=>{},undefined,'id'));assert.equal(calls,0)
 assert.equal(api.validateFileDocument('汉'.repeat(2730)).length,2730)
 }finally{global.fetch=old}
})
test('file bytes are decoded strictly without trusting extension or sending a filename',()=>{
 assert.equal(api.decodeFileDocument(new TextEncoder().encode('source').buffer),'source')
 assert.throws(()=>api.decodeFileDocument(new Uint8Array([255]).buffer))
 assert.throws(()=>api.decodeFileDocument(new Uint8Array(8193).buffer))
})
test('late SSE from a previous identity cannot apply file answers',async()=>{
 const old=global.fetch;let deliver,events=0
 global.fetch=()=>new Promise(resolve=>{deliver=()=>resolve(new Response('event: agent\ndata: {"type":"RUN_COMPLETED"}\n\n',{headers:{'Content-Type':'text/event-stream'}}))})
 try{api.chatWithFileAnswerSse('q','doc',()=>{},()=>{},()=>events++,'af91ca33-ef21-4b83-9261-e6c299de1e68');replaceSession(null,null,true);deliver();await new Promise(r=>setImmediate(r));assert.equal(events,0)}finally{global.fetch=old}
})

