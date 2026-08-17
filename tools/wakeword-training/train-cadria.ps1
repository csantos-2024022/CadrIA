[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$toolRoot = $PSScriptRoot
$imageName = 'cadria-wakeword-smoke:oww-368c037'

try {
    docker info *> $null
} catch {
    throw 'Docker Desktop no está disponible. Ábrelo y espera a que el daemon esté activo.'
}

docker image inspect $imageName *> $null
if ($LASTEXITCODE -ne 0) {
    throw "No existe la imagen $imageName. Ejecuta primero .\tools\wakeword-training\smoke-test.ps1."
}

$mount = ($toolRoot -replace '\\', '/')
docker run --rm `
    --cpus 4 `
    --memory 3g `
    --mount "type=bind,source=$mount,target=/workspace" `
    --entrypoint python `
    $imageName `
    scripts/train_cadria.py
if ($LASTEXITCODE -ne 0) {
    throw "Falló el entrenamiento CadrIA v0.1 ($LASTEXITCODE). Revisa la etapa indicada en la salida."
}

Write-Host "Modelo experimental: $toolRoot\output\cadria_v0.1.onnx"
Write-Host "Reporte: $toolRoot\reports\cadria-v0.1-summary.json"

