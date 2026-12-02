import assert from 'node:assert/strict'
import {execFileSync} from 'node:child_process'
export function assertLive(runtime,live){
 for(const [role,expected] of Object.entries(runtime.roles)){
  const actual=live.roles[role]
  assert.equal(actual?.pid,expected.pid,role+' listener PID mismatch')
  assert.equal(actual?.sha256,runtime.jarSha256,role+' artifact mismatch')
  assert.equal(actual?.classMatched,true,role+' startup class mismatch')
  assert.equal(actual?.connected,true,role+' endpoint unavailable')
  assert.equal(actual?.artifactPredatesProcess,true,role+' artifact changed after startup')
 }
 assert.equal(live.proxy?.loopback,true,'proxy must listen on loopback')
 assert.equal(live.proxy?.configMatched,true,'proxy config must match running process and dedicated backend')
 assert.equal(live.proxy?.connected,true,'proxy endpoint unavailable')
}
export function inspectLive(runtime){
 const script=String.raw`$ErrorActionPreference='Stop'
 $r=Get-Content -LiteralPath 'target/lesson27-private/runtime.json' -Raw|ConvertFrom-Json
 $classes=@{main='com.zxl.enterprise.EnterpriseAgentApplication';worker='com.zxl.zxlaiagent.knowledge.scoped.FormalKnowledgeWorker';mcp='com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpWorker'}
 function Assert-Connected($port){$socket=[Net.Sockets.TcpClient]::new();try{if(-not $socket.ConnectAsync('127.0.0.1',$port).Wait(3000) -or -not $socket.Connected){throw 'Endpoint unavailable'}}finally{$socket.Dispose()}}
 $roles=@{}
 foreach($entry in $r.roles.PSObject.Properties){
  $listener=@(Get-NetTCPConnection -State Listen -LocalPort $entry.Value.port -ErrorAction SilentlyContinue)
  if(@($listener|Where-Object OwningProcess -ne $entry.Value.pid).Count -gt 0){throw 'Owned role listener mismatch'}
  $proc=Get-CimInstance Win32_Process -Filter ('ProcessId='+$entry.Value.pid)
  if(-not $proc -or $proc.Name -ne 'java.exe' -or -not $proc.CommandLine.Contains('-Dloader.main='+$classes[$entry.Name])){throw 'Owned role class mismatch'}
  $match=[regex]::Match($proc.CommandLine,'-cp\s+(?:"([^"]+)"|([^\s]+))')
  if(-not $match.Success){throw 'Actual PropertiesLauncher classpath missing'}
  $jar=if($match.Groups[1].Success){$match.Groups[1].Value}else{$match.Groups[2].Value}
  $hash=(Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLower()
  if($hash -ne $r.jarSha256){throw 'Running artifact hash mismatch'}
  $predates=(Get-Item -LiteralPath $jar).LastWriteTimeUtc -le $proc.CreationDate.ToUniversalTime()
  if(-not $predates){throw 'Artifact changed after process startup'}
  Assert-Connected $entry.Value.port
  $roles[$entry.Name]=@{pid=$entry.Value.pid;sha256=$hash;classMatched=$true;connected=$true;artifactPredatesProcess=$predates;listenerOwnershipVerified=($listener.Count -gt 0)}
 }
 $configName=if($env:LESSON27_PROXY_CONFIG){$env:LESSON27_PROXY_CONFIG}else{'target/mcp-fix-preview.mjs'}
 $config=(Resolve-Path -LiteralPath $configName).Path
 $relative=(Resolve-Path -LiteralPath $configName -Relative).Replace('\','/').TrimStart('.','/')
 $processes=@(Get-CimInstance Win32_Process -Filter "Name='node.exe'"|Where-Object {$_.CommandLine -and ($_.CommandLine.Replace('\','/').Contains($config.Replace('\','/')) -or $_.CommandLine.Replace('\','/').Contains($relative))})
 if($processes.Count -ne 1){throw 'Dedicated proxy process identity missing'}
 $text=Get-Content -LiteralPath $config -Raw
 if(-not $text.Contains('http://127.0.0.1:18561') -or $text -notmatch 'host\s*:\s*[''"]127\.0\.0\.1[''"]' -or $text -notmatch 'port\s*:\s*5232'){throw 'Dedicated loopback proxy config mismatch'}
 $proxy=@(Get-NetTCPConnection -State Listen -LocalPort 5232 -ErrorAction SilentlyContinue)
 if(@($proxy|Where-Object {$_.OwningProcess -ne $processes[0].ProcessId -or $_.LocalAddress -ne '127.0.0.1'}).Count -gt 0){throw 'Proxy listener mismatch'}
 Assert-Connected 5232
 $health=Invoke-RestMethod -Uri 'http://127.0.0.1:18561/api/health/live' -TimeoutSec 5
 if($health.status -ne 'alive'){throw 'Main health failed'}
 @{roles=$roles;proxy=@{pid=$processes[0].ProcessId;loopback=$true;configMatched=$true;connected=$true;listenerOwnershipVerified=($proxy.Count -gt 0)};evidenceBoundary='PID, startup class, classpath artifact/hash/time, trusted proxy config and TCP/HTTP are checked. Listener ownership is separately reported; missing OS enumeration is not proof of a stopped service.'}|ConvertTo-Json -Depth 5`
 let live
 try{live=JSON.parse(execFileSync('pwsh',['-NoProfile','-NonInteractive','-Command',script],{encoding:'utf8',windowsHide:true,timeout:45000,stdio:['ignore','pipe','pipe']}))}
 catch{throw new Error('Local runtime identity gate failed; verify roles, artifact and LESSON27_PROXY_CONFIG')}
 assertLive(runtime,live);return live
}
