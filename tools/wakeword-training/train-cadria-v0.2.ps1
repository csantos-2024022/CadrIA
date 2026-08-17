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

if (-not (Test-Path -LiteralPath (Join-Path $toolRoot 'output\cadria_v0.1.onnx'))) {
    throw 'Falta output\cadria_v0.1.onnx, necesario para la comparación sobre el mismo validation set.'
}

$mount = ($toolRoot -replace '\\', '/')
docker run --rm `
    --cpus 4 `
    --memory 3g `
    --mount "type=bind,source=$mount,target=/workspace" `
    --entrypoint python `
    $imageName `
    scripts/train_cadria.py `
    --config config/train-v0.2.json
if ($LASTEXITCODE -ne 0) {
    throw "Falló el entrenamiento CadrIA v0.2 ($LASTEXITCODE). Revisa la etapa indicada en la salida."
}

Write-Host "Modelo experimental: $toolRoot\output\cadria_v0.2.onnx"
Write-Host "Reporte: $toolRoot\reports\cadria_v0.2-summary.json"
