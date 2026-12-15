param(
 [string]$Artifact=(Join-Path $PSScriptRoot '../miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar'),
 [switch]$EnableCatalogCache,
 [switch]$DisableCatalogCache
)
$ErrorActionPreference='Stop'
if($EnableCatalogCache -and $DisableCatalogCache){throw 'Choose either EnableCatalogCache or DisableCatalogCache.'}
$root=Split-Path $PSScriptRoot -Parent
foreach($port in @(5003,5004)) {
 if(Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) {
  throw "Port $port is already in use; this launcher does not stop existing processes."
 }
}
if(!(Test-Path -LiteralPath $Artifact)){throw 'Backend artifact does not exist.'}
$envFile=[IO.Path]::GetFullPath((Join-Path $root '../miroir/backend/.env'))
foreach($line in [IO.File]::ReadAllLines($envFile)) {
 if($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
  $key=$Matches[1];$value=$Matches[2]
  if($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {$value=$value.Substring(1,$value.Length-2)}
  [Environment]::SetEnvironmentVariable($key,$value,'Process')
 }
}
# Native Java runtime used by frontend-java; preserve unrelated test and Node listeners.
$env:PORT='5003';$env:SOCKET_PORT='5004';$env:SOCKET_HOST='127.0.0.1'
$env:SOCKET_ENABLED='true';$env:MANAGEMENT_PORT='5003';$env:MIROIR_ENVIRONMENT='local-atlas'
if($EnableCatalogCache) {
 $env:CATALOG_CACHE_ENABLED='true'
 $env:CATALOG_REDIS_HOST='127.0.0.1';$env:CATALOG_REDIS_PORT='6380'
}
if($DisableCatalogCache) { $env:CATALOG_CACHE_ENABLED='false' }
$env:MIROIR_PROFILE='live-check';$env:WORKERS_ENABLED='false';$env:MONGO_INITIALIZE_INDEXES='false'
$env:MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE='health,info,prometheus'
$metricsTokenFile=Join-Path $root 'monitoring/secrets/metrics_token'
if(!$env:MIROIR_METRICS_TOKEN -and (Test-Path -LiteralPath $metricsTokenFile)) {
 $env:MIROIR_METRICS_TOKEN=[IO.File]::ReadAllText($metricsTokenFile).Trim()
}
$env:LOGGING_LEVEL_ORG_MONGODB_DRIVER='WARN'
$runtime=Join-Path $root 'work/live-runtime'
New-Item -ItemType Directory -Force -Path $runtime | Out-Null
Copy-Item -LiteralPath $Artifact -Destination (Join-Path $runtime 'miroir.jar')
$java=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin/java.exe'}else{'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe'}
$process=Start-Process -FilePath $java -ArgumentList @('-Xms128m','-Xmx512m','-jar','work/live-runtime/miroir.jar') -WorkingDirectory $root -WindowStyle Hidden -RedirectStandardOutput (Join-Path $root 'work/live-server.log') -RedirectStandardError (Join-Path $root 'work/live-server.err.log') -PassThru
@{pid=$process.Id;httpPort=5003;managementPort=5003;socketPort=5004;workersEnabled=$false;indexInitialization=$false;realAdapters=$true;catalogCacheEnabled=($env:CATALOG_CACHE_ENABLED -eq 'true');artifactSha256=(Get-FileHash -LiteralPath (Join-Path $runtime 'miroir.jar')).Hash} | ConvertTo-Json | Set-Content (Join-Path $root 'work/live-server-process.json')
Write-Output ('Started real-config Java backend PID '+$process.Id)
$ready=$false
for($attempt=0;$attempt -lt 80;$attempt++) {
 $process.Refresh();if($process.HasExited){throw 'Real-config server exited; inspect work/live-server.log.'}
 try {$health=Invoke-RestMethod -Uri 'http://127.0.0.1:5003/api/health' -TimeoutSec 1;if($health.success){$ready=$true;break}} catch { }
 Start-Sleep -Milliseconds 250
}
if(!$ready){throw 'Real-config server did not become ready.'}
Write-Output 'Real-config Java HTTP health is ready.'
