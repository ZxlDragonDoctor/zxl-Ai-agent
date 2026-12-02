import test from 'node:test'
import assert from 'node:assert/strict'
import {createServer} from 'node:http'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {createSession,recordedRequest} from './negative-session.mjs'
test('logout 204 preserves original cookie and CSRF; failure record survives',async()=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'lesson27-session-'))
 const server=createServer((req,res)=>{
  if(req.url==='/login'){res.setHeader('Set-Cookie','ZXL_SESSION=original; Path=/');res.end(JSON.stringify({csrfToken:'csrf'}));return}
  assert.equal(req.headers.cookie,'ZXL_SESSION=original')
  assert.equal(req.headers['x-csrf-token'],'csrf')
  if(req.url==='/logout'){res.setHeader('Set-Cookie','ZXL_SESSION=; Max-Age=0');res.writeHead(204);res.end();return}
  res.writeHead(401);res.end('{"code":"UNAUTHENTICATED"}')
 })
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve))
 try{
  const session=createSession('http://127.0.0.1:'+server.address().port)
  await session.request('/login',{})
  session.preserve(path.join(dir,'cookie.json'))
  assert.equal((await session.request('/logout',{},true)).http,204)
  const response=await recordedRequest(path.join(dir,'result.json'),'execute',()=>session.request('/execute',{},true))
  assert.equal(response.http,401);assert.equal(response.data.code,'UNAUTHENTICATED')
  assert.throws(()=>assert.equal(response.http,200))
  assert.equal(JSON.parse(fs.readFileSync(path.join(dir,'result.json')))[1].http,401)
  await assert.rejects(recordedRequest(path.join(dir,'result.json'),'network',async()=>{throw new Error('private value')}),/network/)
  assert.deepEqual(JSON.parse(fs.readFileSync(path.join(dir,'result.json'))).at(-1),{stage:'network',event:'failed',code:'REQUEST_FAILED'})
  assert.equal(JSON.parse(fs.readFileSync(path.join(dir,'cookie.json'))).cookie,'ZXL_SESSION=original')
  assert.throws(()=>createSession('https://example.com'),/loopback/)
  assert.throws(()=>createSession('http://localhost:5232'),/loopback/)
  await assert.rejects(session.request('//example.com'),/Relative/)
 }finally{server.close();fs.rmSync(dir,{recursive:true})}
})
