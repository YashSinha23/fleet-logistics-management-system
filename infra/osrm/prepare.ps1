$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$data = Join-Path $PSScriptRoot 'data'
$source = Join-Path $data 'NewYork.osm.pbf'
$graph = Join-Path $data 'graph/NewYork.osrm.mldgr'
$downloadUrl = 'https://download.bbbike.org/osm/bbbike/NewYork/NewYork.osm.pbf'

New-Item -ItemType Directory -Path $data -Force | Out-Null
if (-not (Test-Path -LiteralPath $graph -PathType Leaf) -and
    -not (Test-Path -LiteralPath $source -PathType Leaf)) {
    $partial = "$source.$([guid]::NewGuid().ToString('N')).download"
    try {
        Write-Host 'Downloading the New York OpenStreetMap extract from BBBike.'
        Invoke-WebRequest -Uri $downloadUrl -OutFile $partial -UseBasicParsing
        if ((Get-Item -LiteralPath $partial).Length -eq 0) {
            throw 'The downloaded map file is empty.'
        }
        Move-Item -LiteralPath $partial -Destination $source
    } finally {
        if (Test-Path -LiteralPath $partial) { Remove-Item -LiteralPath $partial }
    }
}

Push-Location -LiteralPath $root
try {
    docker compose run --rm --no-deps osrm-prepare
    if ($LASTEXITCODE -ne 0) { throw 'OSRM graph preparation failed.' }
} finally {
    Pop-Location
}
