param([switch]$Fixture, [switch]$DockerApi, [ValidateSet('api-1','api-2','worker-1')][string]$OnlyInstance)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Set-Location $root
$ports=if($OnlyInstance){@(@{'api-1'=5101;'api-2'=5102;'worker-1'=5103}[$OnlyInstance])}else{@(5101,5102,5103,$(if($Fixture){5001}else{5003}))}
foreach($port in $ports) {
    if(Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) {
        throw "Port $port is occupied. Stop only the previous owned runtime before starting this cluster."
    }
}
$artifact=Join-Path $root 'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar'
if(!(Test-Path $artifact)){throw 'Build the JAR first.'}
if($Fixture) {
    $state=Get-Content work/test-state.json -Raw | ConvertFrom-Json
    if(!$state.uri.StartsWith('mongodb://127.0.0.1:27029/') -or !$state.dbName.EndsWith('_java')) {throw 'Local fixture required.'}
    $env:MONGODB_URI=$state.uri; $env:MONGODB_DB_NAME=$state.dbName
    $env:MIROIR_PROFILE='test'; $env:JWT_SECRET='miroir-isolated-e2e-secret-not-for-production'
    $env:PIAPI_KEY='local-piapi-test-key'; $env:TRYON_PROVIDER='piapi'
    $env:GEMINI_API_KEY='local-gemini-test-key'; $env:GROQ_API_KEY=''
    $env:STYLIST_GENERATION_PROVIDER='gemini'; $env:GEMINI_EMBEDDING_RETRY_COUNT='0'
    $env:GEMINI_EMBEDDING_MIN_INTERVAL_MS='0'
    $env:MIROIR_TEST_PIAPI_URL='http://127.0.0.1:5020/api/v1'
    $env:MIROIR_TEST_GEMINI_URL='http://127.0.0.1:5020/v1beta'
    $env:MIROIR_TEST_IMAGE_URL='http://127.0.0.1:5174/discover-1.png'
    $env:MIROIR_GATEWAY_PORT='5001'; $env:MIROIR_ENVIRONMENT='cluster-fixture'
} else {
    foreach($line in [IO.File]::ReadAllLines((Join-Path $root '../miroir/backend/.env'))) {
        if($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
            $key=$Matches[1];$value=$Matches[2]
            if($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {$value=$value.Substring(1,$value.Length-2)}
            [Environment]::SetEnvironmentVariable($key,$value,'Process')
        }
    }
    $env:MIROIR_PROFILE='live-check'; $env:MIROIR_GATEWAY_PORT='5003'; $env:MIROIR_ENVIRONMENT='local-atlas'
}
$env:CATALOG_CACHE_ENABLED='true'; $env:CATALOG_REDIS_HOST='127.0.0.1'; $env:CATALOG_REDIS_PORT='6380'
$env:CATALOG_JOBS_EXTERNAL='true'; $env:MONGO_INITIALIZE_INDEXES='false'
$env:CHAT_ENABLED='false'; $env:SOCKET_ENABLED='false'
$env:MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE='health,info,prometheus'
$env:MIROIR_METRICS_TOKEN=[IO.File]::ReadAllText((Join-Path $root 'monitoring/secrets/metrics_token')).Trim()
$env:LOGGING_LEVEL_ORG_MONGODB_DRIVER='WARN'
$env:COMMERCE_WORKER_INTERVAL_MS='300000'
$env:SPRING_TASK_SCHEDULING_POOL_SIZE='4'
$env:AUTH_RATE_LIMIT_ENABLED='true'
if(!$env:AUTH_REDIS_HOST){$env:AUTH_REDIS_HOST='127.0.0.1'}
if(!$env:AUTH_REDIS_PORT){$env:AUTH_REDIS_PORT='6381'}
docker compose -f cache/compose.yml up -d --wait
if($LASTEXITCODE){throw 'Redis failed to start.'}
$runtime=Join-Path $root 'work/distributed'
New-Item -ItemType Directory -Force $runtime | Out-Null
if(!$OnlyInstance){Copy-Item $artifact (Join-Path $runtime 'miroir.jar')}
$composeFiles=@('deploy/distributed/compose.yml')
if($DockerApi) {
    $composeFiles+='deploy/distributed/compose.docker-api.yml'
    # Forward application configuration only. Never serialize the whole host environment.
    $keys=@('MIROIR_PROFILE','MIROIR_ENVIRONMENT','MONGODB_URI','MONGODB_DB_NAME','JWT_SECRET',
        'CATALOG_CACHE_ENABLED','CATALOG_REDIS_HOST','CATALOG_REDIS_PORT','CATALOG_JOBS_EXTERNAL',
        'MONGO_INITIALIZE_INDEXES','CHAT_ENABLED','SOCKET_ENABLED','MIROIR_METRICS_TOKEN',
        'MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE','LOGGING_LEVEL_ORG_MONGODB_DRIVER',
        'PIAPI_KEY','TRYON_PROVIDER','GEMINI_API_KEY','GROQ_API_KEY','STYLIST_GENERATION_PROVIDER',
        'GEMINI_EMBEDDING_RETRY_COUNT','GEMINI_EMBEDDING_MIN_INTERVAL_MS',
        'AUTH_RATE_LIMIT_ENABLED','AUTH_REDIS_HOST','AUTH_REDIS_PORT','AUTH_REDIS_PASSWORD','AUTH_RATE_LIMIT_KEY_SECRET',
        'MIROIR_TEST_PIAPI_URL','MIROIR_TEST_GEMINI_URL','MIROIR_TEST_IMAGE_URL')
    foreach($line in [IO.File]::ReadAllLines((Join-Path $root '../miroir/backend/.env'))) {
        if($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=') {$keys+=$Matches[1]}
    }
    $keys+=@([Environment]::GetEnvironmentVariables('Process').Keys | Where-Object {$_ -like 'AUTH_RATE_*' -or $_ -like 'AI_CIRCUIT_*' -or $_ -like 'PRODUCT_IMAGE_*' -or $_ -like 'CATALOG_CACHE_*' -or $_ -like 'CATALOG_OUTBOX_*' -or $_ -eq 'MONGODB_PRODUCT_IMAGE_VECTOR_INDEX'})
    $apiEnvironment=@{}
    foreach($key in ($keys | Sort-Object -Unique)) {
        $value=[Environment]::GetEnvironmentVariable($key,'Process')
        if($null -ne $value){$apiEnvironment[$key]=$value}
    }
    $apiEnvironment['MIROIR_ROLE']='api'; $apiEnvironment['WORKERS_ENABLED']='false'
    $apiEnvironment['CATALOG_REDIS_HOST']='host.docker.internal'
    if($apiEnvironment['AUTH_REDIS_HOST'] -in @('127.0.0.1','localhost')){$apiEnvironment['AUTH_REDIS_HOST']='host.docker.internal'}
    if($Fixture) {
        # The fixture URI is validated above; only its loopback transport changes.
        $apiEnvironment['MONGODB_URI']=$state.uri.Replace('127.0.0.1','host.docker.internal')
        $apiEnvironment['MIROIR_PROFILE']='docker-fixture'
        foreach($key in @('MIROIR_TEST_PIAPI_URL','MIROIR_TEST_GEMINI_URL','MIROIR_TEST_IMAGE_URL')) {
            $apiEnvironment[$key]=$apiEnvironment[$key].Replace('127.0.0.1','host.docker.internal')
        }
    }
    $envLines=foreach($key in ($apiEnvironment.Keys | Sort-Object)) {
        if($apiEnvironment[$key] -match '[\r\n]'){throw ('Multiline environment value unsupported: '+$key)}
        $key+'='+$apiEnvironment[$key]
    }
    # Ignored work directory; raw env_file avoids interpolation of secret characters.
    [IO.File]::WriteAllLines((Join-Path $runtime 'docker-api.env'),[string[]]$envLines)
}
$composeArgs=@('compose')
foreach($file in $composeFiles){$composeArgs+=@('-f',$file)}
$instances=@(); $started=@()
try {
    $specs=@(@{id='api-1';port=5101;role='api'},@{id='api-2';port=5102;role='api'},@{id='worker-1';port=5103;role='worker'})
    if($OnlyInstance){$specs=@($specs | Where-Object id -eq $OnlyInstance)}
    foreach($spec in $specs) {
        if($DockerApi -and $spec.role -eq 'api') {
            & docker @composeArgs up -d --no-deps $spec.id
            if($LASTEXITCODE){throw ('Container failed to start: '+$spec.id)}
            $containerId=(& docker @composeArgs ps -q $spec.id).Trim()
            $ready=$false
            for($attempt=0;$attempt -lt 100;$attempt++) {
                try {if((Invoke-RestMethod ('http://127.0.0.1:'+$spec.port+'/actuator/health') -TimeoutSec 1).status -eq 'UP'){$ready=$true;break}} catch {}
                Start-Sleep -Milliseconds 500
            }
            if(!$ready){throw ('Container not ready: '+$spec.id)}
            $instances+=@{id=$spec.id;role=$spec.role;port=$spec.port;container=$containerId}
            Write-Output ($spec.id+' ready in Docker at '+$spec.port)
            continue
        }
        $env:INSTANCE_ID=$spec.id; $env:MIROIR_ROLE=$spec.role
        $env:AUTH_RATE_LIMIT_ENABLED=if($spec.role -eq 'api'){'true'}else{'false'}
        $env:WORKERS_ENABLED=if($spec.role -eq 'worker'){'true'}else{'false'}
        $env:PORT=[string]$spec.port; $env:MANAGEMENT_PORT=[string]$spec.port
        $java='C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe'
        $process=Start-Process $java -ArgumentList @('-Xms64m','-Xmx512m','-jar','work/distributed/miroir.jar') -WorkingDirectory $root -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime ($spec.id+'.log')) -RedirectStandardError (Join-Path $runtime ($spec.id+'.err.log')) -PassThru
        $started+=$process; $instances+=@{id=$spec.id;role=$spec.role;port=$spec.port;pid=$process.Id}
        $ready=$false
        for($attempt=0;$attempt -lt 100;$attempt++) {
            $process.Refresh(); if($process.HasExited){throw ('Instance exited: '+$spec.id)}
            try {if((Invoke-RestMethod ('http://127.0.0.1:'+$spec.port+'/actuator/health') -TimeoutSec 1).status -eq 'UP'){$ready=$true;break}} catch {}
            Start-Sleep -Milliseconds 500
        }
        if(!$ready){throw ('Instance not ready: '+$spec.id)}
        Write-Output ($spec.id+' ready at '+$spec.port)
    }
    if(!$OnlyInstance){
        & docker @composeArgs up -d --wait
        if($LASTEXITCODE){throw 'Nginx failed to start.'}
    } else {
        $previous=Get-Content work/distributed-processes.json -Raw | ConvertFrom-Json
        $instances=@($previous.instances | Where-Object id -ne $OnlyInstance)+$instances
    }
    @{fixture=[bool]$Fixture;dockerApi=[bool]$DockerApi;composeFiles=$composeFiles;gatewayPort=[int]$env:MIROIR_GATEWAY_PORT;instances=$instances;artifactSha256=(Get-FileHash $artifact).Hash;cacheEnabled=$true;chatEnabled=$false;at=(Get-Date).ToString('o')} | ConvertTo-Json -Depth 5 | Set-Content work/distributed-processes.json
    Write-Output ('Cluster ready through Nginx '+$env:MIROIR_GATEWAY_PORT)
} catch {
    foreach($process in $started){$process.Refresh();if(!$process.HasExited){Stop-Process -Id $process.Id}}
    if($DockerApi) {
        if(!$OnlyInstance){& docker @composeArgs down}
        elseif($OnlyInstance -ne 'worker-1'){& docker @composeArgs stop $OnlyInstance}
    }
    throw
}
