param(
    [int]$Threads = 200,
    [int]$DurationSeconds = 120,
    [int]$RampSeconds = 1,
    [string]$JMeter = 'C:/Users/Acer/Downloads/apache-jmeter-5.6.3/apache-jmeter-5.6.3/bin/jmeter.bat'
)

$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
if (!(Test-Path -LiteralPath $JMeter)) {
    throw 'JMeter not found. Pass -JMeter with the full path to bin/jmeter.bat.'
}
if ($Threads -lt 1 -or $DurationSeconds -lt 1 -or $RampSeconds -lt 0) {
    throw 'Threads and duration must be positive; ramp must be non-negative.'
}

$health = Invoke-RestMethod 'http://127.0.0.1:5003/api/health' -TimeoutSec 10
if (!$health.success) {
    throw 'Backend 5003 is not healthy.'
}

$runId = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$output = Join-Path $root "work/jmeter/$runId"
New-Item -ItemType Directory -Path $output | Out-Null
$plan = Join-Path $PSScriptRoot 'catalog-continuous.jmx'

& $JMeter -n -t $plan `
    "-Jthreads=$Threads" `
    "-Jduration=$DurationSeconds" `
    "-Jramp=$RampSeconds" `
    -l (Join-Path $output 'results.jtl') `
    -j (Join-Path $output 'jmeter.log') `
    -e -o (Join-Path $output 'html')

if ($LASTEXITCODE -ne 0) {
    throw "JMeter exited with code $LASTEXITCODE. Logs: $output"
}

$samples = @(Import-Csv (Join-Path $output 'results.jtl'))
$failed = @($samples | Where-Object { $_.success -ne 'true' }).Count
Write-Output "Samples: $($samples.Count); failed: $failed."
Write-Output ('HTML report: ' + (Join-Path $output 'html/index.html'))
Write-Output 'A zero JMeter process exit code does not mean every request succeeded; check Error %.'
