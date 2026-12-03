param([Parameter(Mandatory=$true)][string]$Manifest)
$ErrorActionPreference='Stop'
$file=(Resolve-Path -LiteralPath $Manifest).Path
$root=(Join-Path (Get-Location) 'target')+[IO.Path]::DirectorySeparatorChar
if(-not $file.StartsWith($root) -or $file -notmatch 'lesson27_negative_fixture_\d{8}_\d{6}'){throw 'Private lab manifest required'}
$m=Get-Content -LiteralPath $file -Raw|ConvertFrom-Json
if($m.kind -ne 'controlled-model-not-provider' -or $m.database -notmatch '^lesson27_negative_fixture_\d{8}_\d{6}$'){throw 'Lab ownership marker invalid'}
if($m.jarSha256 -notmatch '^[a-f0-9]{64}$'){throw 'Reviewed artifact hash required'}
if($m.sourceCommit){if($m.sourceCommit -ne 'a0a97d754d3f90d9f0029c8d78a98c3c7d7c2e07'){throw 'Fixed source required'}}
elseif($m.jarSha256 -ne 'd744a949cea781e88bacce1c935a83647e822d3a6016d9d27f513aa8d407a6e0'){throw 'Missing clean-build source provenance'}
if((Get-FileHash -LiteralPath $m.jarPath -Algorithm SHA256).Hash.ToLower() -ne $m.jarSha256){throw 'Artifact changed'}
$classes=@{main='com.zxl.enterprise.EnterpriseAgentApplication';worker='com.zxl.zxlaiagent.knowledge.scoped.FormalKnowledgeWorker';mcp='com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpWorker'}
if(@($m.roles.PSObject.Properties).Count -ne 3){throw 'All three roles required'}
foreach($role in $m.roles.PSObject.Properties){
 $p=Get-CimInstance Win32_Process -Filter ('ProcessId='+$role.Value.pid)
 if(-not $classes.ContainsKey($role.Name) -or -not $p -or $p.Name -ne 'java.exe' -or -not $p.CommandLine.Contains($m.jarPath) -or -not $p.CommandLine.Contains('-Dloader.main='+$classes[$role.Name])){throw 'Role process identity mismatch'}
 $actual=(Get-Process -Id $role.Value.pid).StartTime.ToUniversalTime()
 # PowerShell 7 may deserialize an ISO timestamp to DateTime; string coercion would lose its UTC kind.
 $expected=if($role.Value.createdAt -is [DateTime]){$role.Value.createdAt.ToUniversalTime()}else{[DateTimeOffset]::Parse([string]$role.Value.createdAt,[Globalization.CultureInfo]::InvariantCulture).UtcDateTime}
 if([Math]::Abs(($actual-$expected).TotalSeconds) -gt 1){throw 'PID creation time mismatch'}
 $tcp=New-Object Net.Sockets.TcpClient
 try{$tcp.Connect('127.0.0.1',$role.Value.port)}finally{$tcp.Dispose()}
}
foreach($entry in @(@{pid=$m.fixturePid;part='controlled-model.mjs'},@{pid=$m.proxy.pid;part=$m.proxy.script})){
 $p=Get-CimInstance Win32_Process -Filter ('ProcessId='+$entry.pid)
 if(-not $p -or -not $p.CommandLine.Contains($entry.part)){throw 'Fixture/proxy identity mismatch'}
}
if(-not (Get-Content -LiteralPath $m.proxy.script -Raw).Contains('http://127.0.0.1:19661')){throw 'Proxy target mismatch'}
$health=Invoke-WebRequest -UseBasicParsing 'http://127.0.0.1:19661/api/health/live'
if($health.StatusCode -ne 200){throw 'Health failed'}
@{verified=$true;ownershipEnumerationUnavailable=$true;database=$m.database}|ConvertTo-Json
