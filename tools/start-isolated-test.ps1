$javaRoot = 'D:\FPT_PROCESS\semeters\S7_SU26\EXE101\miroir-java'
$state = Get-Content -LiteralPath (Join-Path $javaRoot 'work/test-state.json') -Raw | ConvertFrom-Json
if (-not $state.uri.StartsWith('mongodb://127.0.0.1:27029/') -or -not $state.dbName.EndsWith('_java')) { throw 'Refusing non-local test profile' }
$env:MONGODB_URI=$state.uri
$env:MONGODB_DB_NAME=$state.dbName
$env:MIROIR_PROFILE='test'
$env:WORKERS_ENABLED='false'
if (!$env:MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE) {
  $env:MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE='health,info,mappings'
}
$env:JWT_SECRET='miroir-isolated-e2e-secret-not-for-production'
$env:PORT='5001'
if(!$env:MIROIR_TEST_IMAGE_URL){$env:MIROIR_TEST_IMAGE_URL='http://127.0.0.1:5174/discover-1.png'}
New-Item -ItemType Directory -Force -Path (Join-Path $javaRoot 'work/runtime') | Out-Null
Copy-Item -LiteralPath (Join-Path $javaRoot 'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar') -Destination (Join-Path $javaRoot 'work/runtime/miroir.jar')
$process=Start-Process -FilePath 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe' -ArgumentList @('-Xms128m','-Xmx512m','-jar','work/runtime/miroir.jar') -WorkingDirectory $javaRoot -WindowStyle Hidden -RedirectStandardOutput (Join-Path $javaRoot 'work/server.log') -RedirectStandardError (Join-Path $javaRoot 'work/server.err.log') -PassThru
@{pid=$process.Id;port=5001;database=$state.dbName} | ConvertTo-Json | Set-Content (Join-Path $javaRoot 'work/server-process.json')
Write-Output ('Started isolated Java server PID '+$process.Id)
$ready=$false
for($attempt=0;$attempt -lt 80;$attempt++) {
  $process.Refresh()
  if($process.HasExited) { throw 'Isolated Java server exited; inspect work/server.log and work/server.err.log.' }
  try {
    $health=Invoke-RestMethod -Uri 'http://127.0.0.1:5001/api/health' -TimeoutSec 1
    if($health.success) { $ready=$true;break }
  } catch { }
  Start-Sleep -Milliseconds 250
}
if(!$ready) { throw 'Isolated Java server did not become ready in time.' }
Write-Output 'Isolated Java HTTP health is ready.'
