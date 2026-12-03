param([string]$ReviewedArtifact)
$ErrorActionPreference='Stop'
$repo=(Get-Location).Path
$stamp=Get-Date -Format 'yyyyMMdd_HHmmss'
$database='lesson27_negative_fixture_'+$stamp
$private=Join-Path $repo ('target/'+$database)
$jar=Join-Path $repo 'target/lesson27-quality-v2-source/target/zxl-Ai-agent-0.0.1-SNAPSHOT.jar'
$reviewedHash='d744a949cea781e88bacce1c935a83647e822d3a6016d9d27f513aa8d407a6e0'
$source='a0a97d754d3f90d9f0029c8d78a98c3c7d7c2e07'
if($ReviewedArtifact){
 $artifact=Get-Content -LiteralPath (Resolve-Path -LiteralPath $ReviewedArtifact).Path -Raw|ConvertFrom-Json
 if($artifact.sourceCommit -ne $source -or $artifact.jarSha256 -notmatch '^[a-f0-9]{64}$'){throw 'Reviewed clean a0a97d7 build manifest required'}
 $jar=(Resolve-Path -LiteralPath $artifact.jarPath).Path
 $reviewedHash=$artifact.jarSha256
}
if(-not(Test-Path -LiteralPath $jar)){throw 'Fixed lab artifact missing'}
if((Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLower() -ne $reviewedHash){throw 'Fixed a0a97 artifact hash mismatch'}
function Test-Port($port){$c=New-Object Net.Sockets.TcpClient;try{$c.Connect('127.0.0.1',$port);return $true}catch{return $false}finally{$c.Dispose()}}
foreach($port in @(19661,19662,19663,19664,5362)){if(Test-Port $port){throw ('Dedicated port already occupied: '+$port)}}
if(Test-Path -LiteralPath $private){throw 'Lab directory already exists; inspect ownership, do not reset'}
$existing=& docker exec lesson24-ci-pg psql -U postgres -Atqc "SELECT datname FROM pg_database WHERE datname='$database'"
if($LASTEXITCODE -ne 0 -or $existing){throw 'Cannot prove new database ownership'}
New-Item -ItemType Directory -Path $private|Out-Null
$dump='/tmp/'+$database+'.dump'
& docker exec lesson24-ci-pg pg_dump -U postgres -Fc -f $dump lesson27_acceptance
if($LASTEXITCODE -ne 0){throw 'Read-only source dump failed'}
& docker exec lesson24-ci-pg createdb -U postgres $database
if($LASTEXITCODE -ne 0){throw 'Dedicated database creation failed'}
& docker exec lesson24-ci-pg pg_restore -U postgres --no-owner --no-acl -d $database $dump
if($LASTEXITCODE -ne 0){throw 'Dedicated restore failed; retained for diagnosis'}
$names=@('LESSON17_INTERNAL_SERVICE_TOKEN','LESSON12_EMBEDDING_MODEL','LESSON12_EMBEDDING_REVISION','LESSON12_EMBEDDING_DIMENSIONS')
foreach($line in [IO.File]::ReadAllLines((Join-Path $repo 'target/lesson24-runtime.env'))){if($line -match '^([^#=]+)=(.*)$' -and $names -contains $Matches[1]){[Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')}}
$env:SPRING_AI_DASHSCOPE_API_KEY='controlled-fixture-only'
$env:LESSON12_EMBEDDING_API_KEY='controlled-fixture-only'
$env:AGENT_MANUS_BASE_URL='http://127.0.0.1:19664/v1'
$env:LESSON12_EMBEDDING_ENDPOINT='http://127.0.0.1:19664/embeddings'
$env:AGENT_MANUS_THINKING_ENABLED='false'
$env:LESSON12_DB_URL='jdbc:postgresql://127.0.0.1:15497/'+$database
$env:LESSON12_DB_USER='postgres';$env:LESSON12_DB_PASSWORD='enterprise_ci_only'
$env:AGENT_DB_SCHEMA_MODE='validate';$env:AGENT_SECURITY_MODE='required';$env:AGENT_USAGE_ENABLED='true'
$env:SERVER_PORT='19661';$env:SERVER_ADDRESS='127.0.0.1'
$env:LESSON17_WORKER_PORT='19662';$env:LESSON17_MCP_PORT='19663'
$env:AGENT_SECURITY_KNOWLEDGE_WORKER_ORIGIN='http://127.0.0.1:19662';$env:LESSON17_KNOWLEDGE_WORKER_ORIGIN='http://127.0.0.1:19662'
$env:AGENT_SECURITY_MCP_ORIGIN='http://127.0.0.1:19663';$env:AGENT_SECURITY_ALLOWED_ORIGINS='http://127.0.0.1:5362'
$env:LESSON12_EMBEDDING_MODE='http';$env:LESSON13_RERANK_MODE='rule'
$env:AGENT_SKILLS_FORMAL_DEFAULT_VERSION='v5'
$env:LESSON17_CONVERSATION_DIR=(Join-Path $private 'conversations');$env:AGENT_CONVERSATION_STORAGE_DIR=$env:LESSON17_CONVERSATION_DIR
$env:JAVA_TOOL_OPTIONS='-Xms16m -Xmx256m -XX:+UseSerialGC -XX:TieredStopAtLevel=1'
$fixture=Start-Process node -ArgumentList @((Join-Path $repo 'scripts/lesson27/controlled-model.mjs'),19664,(Join-Path $private 'model-counts.json')) -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'model.log') -RedirectStandardError (Join-Path $private 'model.err')
$record=@{kind='controlled-model-not-provider';sourceCommit=$source;database=$database;createdAt=(Get-Date).ToUniversalTime().ToString('o');jarPath=$jar;jarSha256=(Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLower();roles=@{};fixturePid=$fixture.Id;directory=$private}
$roles=@{worker='com.zxl.zxlaiagent.knowledge.scoped.FormalKnowledgeWorker';mcp='com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpWorker';main='com.zxl.enterprise.EnterpriseAgentApplication'}
foreach($role in @('worker','mcp','main')){
 $port=@{worker=19662;mcp=19663;main=19661}[$role]
 $arguments=@("-Dloader.main=$($roles[$role])",'-cp',$jar,'org.springframework.boot.loader.launch.PropertiesLauncher')
 if($role -eq 'main'){$arguments+='--spring.profiles.active=enterprise'}
 $process=Start-Process java -ArgumentList $arguments -WorkingDirectory $private -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private "$role.log") -RedirectStandardError (Join-Path $private "$role.err")
 $record.roles[$role]=@{pid=$process.Id;port=$port;createdAt=$process.StartTime.ToUniversalTime().ToString('o')}
 $record|ConvertTo-Json -Depth 6|Set-Content (Join-Path $private 'manifest.json')
 for($attempt=0;$attempt -lt 60;$attempt++){if(Test-Port $port){break};Start-Sleep -Milliseconds 500;$process.Refresh();if($process.HasExited){throw ('Role exited: '+$role)}}
 if(-not(Test-Port $port)){throw ('Role did not listen: '+$role)}
}
$preview=Join-Path $private 'preview.mjs'
$vite='file:///'+(Join-Path $repo 'target/mcp-fix-source/zxl-Ai-agent-fronted/node_modules/vite/dist/node/index.js').Replace('\','/')
$front=(Join-Path $repo 'target/mcp-fix-source/zxl-Ai-agent-fronted').Replace('\','/')
"import {preview} from '$vite';await preview({root:'$front',configFile:false,preview:{host:'127.0.0.1',port:5362,strictPort:true,proxy:{'/api':{target:'http://127.0.0.1:19661'}}}});"|Set-Content $preview
$proxy=Start-Process node -ArgumentList $preview -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'preview.log') -RedirectStandardError (Join-Path $private 'preview.err')
$record.proxy=@{pid=$proxy.Id;port=5362;script=$preview}
$record|ConvertTo-Json -Depth 6|Set-Content (Join-Path $private 'manifest.json')
Write-Output (Join-Path $private 'manifest.json')
