param([ValidateSet('Read','Actions','Search','Retry','Shipping','Gemini','Rag')][string]$Stage='Read',[switch]$IncludeGemini)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$envFile=Join-Path $root '../miroir/backend/.env'
foreach($line in [IO.File]::ReadAllLines([IO.Path]::GetFullPath($envFile))) {
 if($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
  $key=$Matches[1];$value=$Matches[2]
  if($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {$value=$value.Substring(1,$value.Length-2)}
  [Environment]::SetEnvironmentVariable($key,$value,'Process')
 }
}
$env:MIROIR_LIVE_PROVIDER_CHECK='true'
$env:MIROIR_LIVE_STAGE=$Stage
$env:MIROIR_LIVE_ROOT=$root
$env:MIROIR_LIVE_SKIP_GEMINI=if($IncludeGemini){'false'}else{'true'}
# These explicit tests never start Spring or workers, or initialize DB indexes.
Push-Location $root
try {
 & ./mvnw.cmd -B -pl miroir-infrastructure -am '-Dtest=LiveProviderProbe' '-Dsurefire.failIfNoSpecifiedTests=false' test
 if($LASTEXITCODE -ne 0){throw 'Live checks found failures; inspect work/live-provider-report.json (redacted).'}
} finally {Pop-Location}
