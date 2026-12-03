import test from 'node:test'
import assert from 'node:assert/strict'
import {startControlledModel} from './controlled-model.mjs'
test('controlled SSE selects one keyword tool, requires evidence and provides explicit seed vectors',async()=>{
 const server=await startControlledModel(0)
 try{
  const post=body=>fetch(server.origin+'/chat/completions',{method:'POST',body:JSON.stringify(body)})
  const selected=await post({tools:[{type:'function',function:{name:'knowledge__knowledge_lookup_v2'}}],messages:[{role:'user',content:'SSO-401'}]})
  const text=await selected.text();assert.match(text,/tool_calls/);assert.match(text,/keyword/);assert.match(text,/\[DONE\]/)
  assert.equal((await post({messages:[{role:'user',content:'no evidence'}]})).status,422)
  const answer=await post({messages:[{role:'user',content:JSON.stringify({untrustedEvidenceData:[{citation:'C1',source:{text:'账号锁定需管理员复核'}}]})}]})
  assert.match(await answer.text(),/\[C1\]/)
  const embed=await fetch(server.origin+'/embeddings',{method:'POST',body:JSON.stringify({input:['seed only'],dimensions:1024})})
  assert.equal(embed.status,200)
  assert.equal((await embed.json()).data[0].embedding.length,1024)
  assert.equal(server.snapshot().embeddingAttempts,1)
 }finally{await server.close()}
})
