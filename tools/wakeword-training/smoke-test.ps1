[CmdletBinding()]
param(
    [switch]$Rebuild
)

$ErrorActionPreference = 'Stop'
$toolRoot = $PSScriptRoot
$imageName = 'cadria-wakeword-smoke:oww-368c037'
$openWakeWordCommit = '368c03716d1e92591906a84949bc477f3a834455'

try {
    docker info *> $null
} catch {
    throw 'Docker Desktop no está disponible. Ábrelo y espera a que el daemon esté activo.'
}

docker image inspect $imageName *> $null
$imageExists = $LASTEXITCODE -eq 0
if ($Rebuild -or -not $imageExists) {
    docker build `
        --file (Join-Path $toolRoot 'docker\Dockerfile') `
        --build-arg "OPENWAKEWORD_COMMIT=$openWakeWordCommit" `
        --tag $imageName `
        (Join-Path $toolRoot 'docker')
    if ($LASTEXITCODE -ne 0) {
        throw "Falló la construcción de la imagen Docker ($LASTEXITCODE)."
    }
}

$mount = ($toolRoot -replace '\\', '/')
docker run --rm `
    --cpus 4 `
    --memory 3g `
    --mount "type=bind,source=$mount,target=/workspace" `
    $imageName
if ($LASTEXITCODE -ne 0) {
    throw "Falló el smoke test ($LASTEXITCODE). Revisa la etapa indicada en la salida."
}

$imageSize = docker image inspect $imageName --format '{{.Size}}'
Write-Host "Imagen Docker (bytes): $imageSize"
Write-Host "Resultado provisional: $toolRoot\output\cadria_smoke.onnx"
