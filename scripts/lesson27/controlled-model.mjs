import {createServer} from 'node:http'
import {randomUUID} from 'node:crypto'
import fs from 'node:fs'
import {pathToFileURL} from 'node:url'
export async function startControlledModel(port){
 const counts={selection:0,answer:0,judge:0,embeddingAttempts:0,rejected:0}
 const server=createServer(async(req,res)=>{
  if(req.url==='/embeddings'){
   counts.embeddingAttempts++
   let raw='';for await(const part of req)raw+=part
   try{const body=JSON.parse(raw);if(body.dimensions!==1024||!Array.isArray(body.input))throw Error('shape')
    res.writeHead(200,{'Content-Type':'application/json'});res.end(JSON.stringify({model:'controlled-fixture',data:body.input.map((_,index)=>({index,embedding:[1,...Array(1023).fill(0)]})),usage:{prompt_tokens:10,total_tokens:10}}))
   }catch{res.writeHead(422);res.end()}return
  }
  if(req.method!=='POST'||!['/chat/completions','/v1/chat/completions'].includes(req.url)){res.writeHead(404);res.end();return}
  try{
   let raw='';for await(const part of req){raw+=part;if(raw.length>262144)throw Error('size')}
   const input=JSON.parse(raw),messages=input.messages??[],user=messages.findLast(m=>m.role==='user')?.content
   let delta,finish='stop'
   if(input.tools?.length===1){
    const name=input.tools[0].function?.name;if(!/^knowledge__knowledge_lookup_v[12]$/.test(name))throw Error('tool')
    counts.selection++;delta={tool_calls:[{index:0,id:'controlled-'+randomUUID(),type:'function',function:{name,arguments:JSON.stringify({query:'SSO-401',topK:1,mode:'keyword'})}}]};finish='tool_calls'
   }else{
    const data=JSON.parse(user)
    if(Array.isArray(data.evidence)&&data.evidence.length&&data.claim){counts.judge++;delta={content:JSON.stringify({support:'SUPPORTED',reason:'受控实验固定引用契约；不代表真实模型评估'})}}
    else{
     const sources=data.untrustedEvidenceData
     if(!Array.isArray(sources)||!sources.some(s=>s.citation==='C1'&&s.source?.text))throw Error('evidence')
     counts.answer++;delta={content:'根据知识库，建议先人工核验员工身份，再提交二线支持工单；不得收集密码或自动解锁账号。[C1]'}
    }
   }
   res.writeHead(200,{'Content-Type':'text/event-stream','Cache-Control':'no-store'})
   const chunk=(choices,usage)=>'data: '+JSON.stringify({id:'controlled',object:'chat.completion.chunk',model:'controlled-fixture',choices,...(usage?{usage}:{})})+'\n\n'
   res.write(chunk([{index:0,delta:{role:'assistant',...delta},finish_reason:null}]))
   res.write(chunk([{index:0,delta:{},finish_reason:finish}]))
   res.end(chunk([],{prompt_tokens:100,completion_tokens:40,total_tokens:140})+'data: [DONE]\n\n')
  }catch{counts.rejected++;res.writeHead(422);res.end('{"code":"CONTROLLED_FIXTURE_CONTRACT"}')}
 })
 await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(port,'127.0.0.1',resolve)})
 return {origin:'http://127.0.0.1:'+server.address().port,snapshot:()=>({...counts}),close:()=>new Promise(resolve=>server.close(resolve))}
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
 const server=await startControlledModel(Number(process.argv[2]));
 setInterval(()=>fs.writeFileSync(process.argv[3],JSON.stringify(server.snapshot())),500).unref()
 console.log('Controlled model listening on loopback')
}
