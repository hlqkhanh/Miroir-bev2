param([Parameter(Mandatory)][string]$OutputPath, [Parameter(Mandatory)][string]$StopPath, [string]$RuntimePath)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
if(!$RuntimePath){$RuntimePath=Join-Path $root 'work/distributed-processes.json'}
$state=Get-Content -LiteralPath $RuntimePath -Raw | ConvertFrom-Json
if(!$state.fixture){throw 'Only the local fixture runtime may be load-tested.'}
$deadline=[DateTime]::UtcNow.AddMinutes(5)
while(!(Test-Path -LiteralPath $StopPath) -and [DateTime]::UtcNow -lt $deadline) {
    $samples=@()
    foreach($instance in $state.instances) {
        if($instance.container){continue}
        $process=Get-Process -Id $instance.pid -ErrorAction SilentlyContinue
        if($process) {
            $samples+=@{id=$instance.id;pid=$process.Id;cpuSeconds=$process.CPU;
                workingSetMB=[Math]::Round($process.WorkingSet64/1MB,2);
                privateMB=[Math]::Round($process.PrivateMemorySize64/1MB,2);
                threads=$process.Threads.Count}
        }
    }
    $containers=@()
    if($state.dockerApi) {
        $ids=@($state.instances | Where-Object container | ForEach-Object container)
        $raw=& docker stats --no-stream --format '{{json .}}' @ids 2>$null
        if($LASTEXITCODE -eq 0){$containers=@($raw | ForEach-Object {$_ | ConvertFrom-Json})}
    }
    $hostCpu=Get-CimInstance Win32_PerfFormattedData_PerfOS_Processor -Filter "Name='_Total'" -ErrorAction SilentlyContinue
    @{at=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds();hostCpuPercent=$hostCpu.PercentProcessorTime;processes=$samples;containers=$containers} |
        ConvertTo-Json -Depth 4 -Compress | Add-Content -LiteralPath $OutputPath
    Start-Sleep -Seconds 2
}
