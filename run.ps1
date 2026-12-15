param(
  [ValidateSet('Run','Build','Verify','SeedAdmin')][string]$Action='Run',
  [string]$EnvFile=(Join-Path $PSScriptRoot '.env')
)
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
  if(Test-Path -LiteralPath $EnvFile) {
    foreach($line in [IO.File]::ReadAllLines($EnvFile)) {
      if($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
        $key=$Matches[1];$value=$Matches[2]
        if($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) { $value=$value.Substring(1,$value.Length-2) }
        [Environment]::SetEnvironmentVariable($key,$value,'Process')
      }
    }
  }
  # A separate scrape credential; never reuse a customer's JWT or database password.
  $metricsTokenFile=Join-Path $PSScriptRoot 'monitoring/secrets/metrics_token'
  if(!$env:MIROIR_METRICS_TOKEN -and (Test-Path -LiteralPath $metricsTokenFile)) {
    $env:MIROIR_METRICS_TOKEN=[IO.File]::ReadAllText($metricsTokenFile).Trim()
  }
  if($Action -eq 'Build' -or $Action -eq 'Verify') {
    $goal=if($Action -eq 'Verify'){'verify'}else{'package'}
    & ./mvnw.cmd -B $goal
    if($LASTEXITCODE -ne 0) { throw "Maven $goal failed ($LASTEXITCODE)" }
    return
  }
  $jar=Join-Path $PSScriptRoot 'miroir-start/target/miroir-start-1.0.0-SNAPSHOT.jar'
  if(!(Test-Path -LiteralPath $jar)) { throw 'Build first: ./run.ps1 Build' }
  $java=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin/java.exe'}else{(Get-Command java).Source}
  if($Action -eq 'SeedAdmin') { & $java -jar $jar --seed-admin }
  else { & $java -jar $jar }
  if($LASTEXITCODE -ne 0) { throw "Java exited with code $LASTEXITCODE" }
} finally { Pop-Location }
