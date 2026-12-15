param([string]$Version = '2.4.0')
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$release = Invoke-RestMethod "https://api.github.com/repos/grafana/k6/releases/tags/v$Version"
$asset = $release.assets | Where-Object name -eq "k6-v$Version-windows-amd64.zip"
if (!$asset -or !$asset.digest.StartsWith('sha256:')) { throw 'Official k6 asset/checksum is missing.' }
$archive = Join-Path $root "work/k6-v$Version-windows-amd64.zip"
New-Item -ItemType Directory -Force (Join-Path $root 'work'), (Join-Path $root '.tools/k6') | Out-Null
if (!(Test-Path -LiteralPath $archive)) {
    Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $archive
}
if ((Get-FileHash -LiteralPath $archive).Hash.ToLowerInvariant() -ne $asset.digest.Substring(7)) {
    throw 'Downloaded k6 archive does not match the official SHA-256.'
}
Expand-Archive -LiteralPath $archive -DestinationPath (Join-Path $root '.tools/k6') -Force
& (Join-Path $root ".tools/k6/k6-v$Version-windows-amd64/k6.exe") version
