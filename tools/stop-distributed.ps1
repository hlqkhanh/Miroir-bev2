$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Set-Location $root
$stateFile=Join-Path $root 'work/distributed-processes.json'
if(!(Test-Path $stateFile)){throw 'No cluster process metadata found.'}
$state=Get-Content $stateFile -Raw | ConvertFrom-Json
foreach($instance in $state.instances) {
    if($instance.container){continue}
    $process=Get-CimInstance Win32_Process -Filter ('ProcessId='+$instance.pid)
    if(!$process){continue}
    if($process.Name -ne 'java.exe' -or !$process.CommandLine.Contains('work/distributed/miroir.jar')) {
        throw ('Process identity changed; refusing to stop '+$instance.id)
    }
    Stop-Process -Id $instance.pid
}
$composeArgs=@('compose')
$files=if($state.composeFiles){$state.composeFiles}else{@('deploy/distributed/compose.yml')}
foreach($file in $files){$composeArgs+=@('-f',$file)}
& docker @composeArgs down
if($LASTEXITCODE){throw 'Could not stop the owned Nginx gateway.'}
Copy-Item $stateFile (Join-Path $root 'work/distributed-processes.last.json')
Write-Output 'Stopped the owned cluster; shared Redis and MongoDB were retained.'
