import fs from 'node:fs'
export function record(file,row){
 const rows=fs.existsSync(file)?JSON.parse(fs.readFileSync(file)):[]
 rows.push(row)
 fs.writeFileSync(file,JSON.stringify(rows,null,2))
}
export async function recordedRequest(file,stage,request){
 record(file,{stage,event:'started'})
 try{
  const response=await request()
  record(file,{stage,event:'response',http:response.http,code:response.data?.code??null})
  return response
 }catch{
  record(file,{stage,event:'failed',code:'REQUEST_FAILED'})
  throw new Error('HTTP request failed at '+stage)
 }
}
export function createSession(origin){
 const base=new URL(origin)
 if(base.protocol!=='http:'||base.hostname!=='127.0.0.1'||!base.port||base.href!==base.origin+'/')throw new Error('Explicit loopback origin required')
 const cookies=new Map();let csrf
 const cookie=()=>[...cookies.values()].join('; ')
 return {
  cookie,
  preserve(file){fs.writeFileSync(file,JSON.stringify({cookie:cookie(),csrf}))},
  async request(route,body,freeze=false){
   if(!route.startsWith('/')||route.startsWith('//'))throw new Error('Relative route required')
   const response=await fetch(base.origin+route,{method:body===undefined?'GET':'POST',redirect:'error',signal:AbortSignal.timeout(95000),headers:{Origin:base.origin,Cookie:cookie(),...(body===undefined?{}:{'Content-Type':'application/json','X-CSRF-Token':csrf??''})},body:body===undefined?undefined:JSON.stringify(body)})
   const text=await response.text();let data=null
   try{data=JSON.parse(text)}catch{data=text||null}
   if(!freeze){
    for(const line of response.headers.getSetCookie()){const pair=line.split(';')[0];cookies.set(pair.split('=')[0],pair)}
    if(data?.csrfToken)csrf=data.csrfToken
   }
   return {http:response.status,data}
  }
 }
}
