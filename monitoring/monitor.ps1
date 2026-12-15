param(
    [ValidateSet('Init', 'Up', 'Down', 'Status', 'Check', 'SetTarget', 'EnableMongo', 'DisableMongo')]
    [string]$Action = 'Status',
    [ValidatePattern('^[a-zA-Z0-9.-]+:[0-9]+$')]
    [string]$Target
)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot

function Invoke-Compose {
    param([string[]]$Arguments)
    & docker compose --env-file .env -f compose.yml @Arguments
    if ($LASTEXITCODE -ne 0) { throw 'Monitoring Compose command failed.' }
}

function New-SecretFile {
    param([string]$Path)
    if (Test-Path -LiteralPath $Path) { return }
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    [IO.File]::WriteAllText((Join-Path $PSScriptRoot $Path), [Convert]::ToBase64String($bytes))
}

try {
    if ($Action -eq 'Init') {
        New-Item -ItemType Directory -Force secrets, targets | Out-Null
        if (!(Test-Path -LiteralPath .env)) { Copy-Item -LiteralPath .env.example -Destination .env }
        New-SecretFile 'secrets/metrics_token'
        New-SecretFile 'secrets/grafana_admin_password'
        if (!(Test-Path -LiteralPath 'mongodb-exporter.env')) {
            [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'mongodb-exporter.env'), "MONGODB_URI=`n")
        }
        if (!(Test-Path -LiteralPath 'targets/mongodb.json')) {
            [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'targets/mongodb.json'), '[]')
        }
    } elseif (!(Test-Path -LiteralPath .env)) {
        throw 'Initialize first: ./monitor.ps1 Init'
    }

    $settings = @{}
    foreach ($line in [IO.File]::ReadAllLines((Join-Path $PSScriptRoot '.env'))) {
        if ($line -match '^([A-Z_]+)=(.*)$') { $settings[$Matches[1]] = $Matches[2].Trim() }
    }

    if ($Action -in @('Init', 'SetTarget', 'Up')) {
        if ($Action -eq 'SetTarget' -and !$Target) { throw 'Supply -Target host.docker.internal:5003' }
        $scrapeTarget = if ($Target) { $Target } else { $settings['API_METRICS_TARGET'] }
        if ($scrapeTarget -notmatch '^[a-zA-Z0-9.-]+:[0-9]+$') { throw 'Invalid API_METRICS_TARGET.' }
        $apiTargets = @(@{targets = @($scrapeTarget); labels = @{service = 'miroir-java'}})
        [IO.File]::WriteAllText(
            (Join-Path $PSScriptRoot 'targets/api.json'),
            (ConvertTo-Json -InputObject $apiTargets -Depth 5)
        )
        if ($Target) {
            $content = [IO.File]::ReadAllText((Join-Path $PSScriptRoot '.env'))
            $content = [regex]::Replace($content, '(?m)^API_METRICS_TARGET=.*$', "API_METRICS_TARGET=$Target")
            [IO.File]::WriteAllText((Join-Path $PSScriptRoot '.env'), $content)
        }
    }

    switch ($Action) {
        'Init' { Write-Output 'Monitoring initialized. Secrets are in monitoring/secrets; none printed.' }
        'Up' { Invoke-Compose @('up', '-d', 'prometheus', 'grafana') }
        'Down' { Invoke-Compose @('--profile', 'mongodb', 'down') }
        'Status' { Invoke-Compose @('--profile', 'mongodb', 'ps') }
        'SetTarget' { Write-Output "API scrape target: $scrapeTarget (file discovery refreshes automatically)." }
        'Check' {
            Invoke-Compose @('exec', '-T', 'prometheus', 'promtool', 'check', 'config', '/etc/prometheus/prometheus.yml')
            Invoke-Compose @('exec', '-T', 'prometheus', 'promtool', 'check', 'rules', '/etc/prometheus/alerts.yml')
            Invoke-Compose @('exec', '-T', 'prometheus', 'promtool', 'test', 'rules', '/etc/prometheus/tests/alerts.test.yml')
            $targets = Invoke-RestMethod "http://127.0.0.1:$($settings['PROMETHEUS_PORT'])/api/v1/targets"
            $targets.data.activeTargets | ForEach-Object {
                [pscustomobject]@{Job = $_.labels.job; Target = $_.scrapeUrl; Health = $_.health}
            } | Format-Table
        }
        'EnableMongo' {
            if ([IO.File]::ReadAllText((Join-Path $PSScriptRoot 'mongodb-exporter.env')) -notmatch '(?m)^MONGODB_URI=.+') {
                throw 'Set MONGODB_URI in monitoring/mongodb-exporter.env using a monitoring account first.'
            }
            Invoke-Compose @('--profile', 'mongodb', 'up', '-d', 'mongodb-exporter')
            $mongoTargets = @(@{targets = @('mongodb-exporter:9216'); labels = @{database_scope = 'self-hosted'}})
            [IO.File]::WriteAllText(
                (Join-Path $PSScriptRoot 'targets/mongodb.json'),
                (ConvertTo-Json -InputObject $mongoTargets -Depth 5)
            )
        }
        'DisableMongo' {
            [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'targets/mongodb.json'), '[]')
            Invoke-Compose @('--profile', 'mongodb', 'stop', 'mongodb-exporter')
        }
    }
} finally {
    Pop-Location
}
