import assert from 'node:assert/strict'
import {spawnSync} from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import {fileURLToPath,pathToFileURL} from 'node:url'
const source=fileURLToPath(new URL('./HttpConnectionProbe.java',import.meta.url))
const root=fileURLToPath(new URL('../../',import.meta.url))
export function validateProbe(report) {
  assert.equal(report.scope,'LOOPBACK_SYNTHETIC_ONLY')
  assert.equal(report.supplierRootCause,'UNKNOWN')
  assert.equal(report.scenarios.length,4)
  const pairs=new Set()
  for(const row of report.scenarios) {
    assert.ok(['SERVER_CLOSES_IDLE_SOCKET','FORCED_RESET_AFTER_REUSED_POST'].includes(row.mode))
    assert.ok(['SHARED_DEFAULT','FRESH'].includes(row.client))
    pairs.add(`${row.mode}:${row.client}`)
    assert.equal(row.first.success,true,'initial local POST must succeed')
    assert.equal(typeof row.second.success,'boolean')
    assert.ok(Number.isInteger(row.postsObserved)&&row.postsObserved>=2,'server must observe both full POSTs')
    assert.ok(Number.isInteger(row.connections)&&row.connections>=1&&row.connections<=16)
    assert.ok(Number.isInteger(row.forcedResets)&&row.forcedResets>=0)
    if(row.responseLossObserved) {
      assert.equal(row.second.success,false)
      assert.ok(row.forcedResets>0,'response loss requires server-side reset evidence')
      assert.equal(row.mode,'FORCED_RESET_AFTER_REUSED_POST')
    }
  }
  assert.equal(pairs.size,4)
  assert.equal(report.responseLossObserved,report.scenarios.some(row=>row.responseLossObserved))
  return report
}
export function runProbe() {
  const child=spawnSync('java',[source],{cwd:root,encoding:'utf8',timeout:45000,maxBuffer:1024*1024,windowsHide:true})
  if(child.error||child.status!==0)throw new Error('LOCAL_HTTP_PROBE_FAILED_OR_TIMED_OUT')
  let lines
  try { lines=child.stdout.trim().split(/\r?\n/).map(line=>JSON.parse(line)) }
  catch { throw new Error('INVALID_LOCAL_PROBE_OUTPUT') }
  const [version,...scenarios]=lines
  for(const row of scenarios)row.responseLossObserved=row.mode==='FORCED_RESET_AFTER_REUSED_POST'&&row.forcedResets>0&&row.postsObserved>=2&&!row.second.success
  return validateProbe({scope:'LOOPBACK_SYNTHETIC_ONLY',jdkVersion:version.jdkVersion,
    supplierRootCause:'UNKNOWN',responseLossObserved:scenarios.some(row=>row.responseLossObserved),scenarios})
}
if(process.argv[1]&&import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href) {
  try {
    if(process.argv.length!==2)throw new Error('NO_ENDPOINT_OR_OUTPUT_ARGUMENTS_ALLOWED')
    const report=runProbe(),directory=path.join(root,'target','lesson26-http-probe')
    fs.mkdirSync(directory,{recursive:true})
    const output=path.join(directory,`probe-${Date.now()}.json`)
    fs.writeFileSync(output,JSON.stringify(report,null,2),{flag:'wx'})
    console.log(JSON.stringify({output:path.relative(root,output),...report}))
  }catch(error){console.error(error.message);process.exitCode=1}
}
