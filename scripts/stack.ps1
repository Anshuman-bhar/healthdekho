<#
.SYNOPSIS
  Build, start, stop and inspect the local HealthDekho container stack (PostgreSQL + backend + frontend).

.DESCRIPTION
  Run from anywhere. Requires Docker (Rancher Desktop or Docker Desktop) to be running.
  DB_PASSWORD and JWT_KEY come from the .env file in the project root (or your shell).
  For Amazon Bedrock the script reads credentials from your AWS CLI profile and places them in THIS PowerShell process
  only; they are passed to the backend container at run time and are never written to a file or an image.
  `down` never deletes the database volume.

.EXAMPLE
  .\scripts\stack.ps1 up
  .\scripts\stack.ps1 status
  .\scripts\stack.ps1 logs -Service backend
  .\scripts\stack.ps1 down
#>
[CmdletBinding()]
param(
  [Parameter(Position = 0)]
  [ValidateSet('up', 'down', 'restart', 'status', 'logs', 'build')]
  [string]$Action = 'status',
  [string]$Service = '',
  [string]$AwsProfile = 'default',
  [string]$Region = 'ap-south-1',
  [string]$ModelId = 'apac.amazon.nova-lite-v1:0',
  [switch]$NoAws
)

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)

function Set-AwsEnvironment {
  if ($NoAws) { Write-Host 'AWS disabled: recommendations will report "unavailable".'; return }
  if (-not $env:AWS_REGION) { $env:AWS_REGION = $Region }
  if (-not $env:BEDROCK_MODEL_ID) { $env:BEDROCK_MODEL_ID = $ModelId }
  if ($env:AWS_ACCESS_KEY_ID -and $env:AWS_SECRET_ACCESS_KEY) { Write-Host 'Using AWS credentials already in this shell.'; return }
  $lines = & aws configure export-credentials --profile $AwsProfile --format powershell 2>$null
  if ($LASTEXITCODE -ne 0 -or -not $lines) {
    Write-Warning "Could not export credentials for AWS profile '$AwsProfile'. Recommendations will report unavailable."
    return
  }
  foreach ($line in $lines) {
    # `aws configure export-credentials --format powershell` prints `$Env:NAME=value`; tolerate optional quotes.
    if ($line -match '^\$Env:(AWS_[A-Z_]+)=(.*)$') { Set-Item -Path "Env:$($Matches[1])" -Value $Matches[2].Trim("'", '"') }
  }
  if (-not ($env:AWS_ACCESS_KEY_ID -and $env:AWS_SECRET_ACCESS_KEY)) {
    Write-Warning "No credentials were parsed from profile '$AwsProfile'. Recommendations will report unavailable."
    return
  }
  Write-Host "Loaded AWS credentials from profile '$AwsProfile' into this shell only (region $env:AWS_REGION, model $env:BEDROCK_MODEL_ID)."
}

switch ($Action) {
  'build' { docker compose build }
  'up' {
    Set-AwsEnvironment
    docker compose up -d --build --wait --wait-timeout 420
    docker compose ps
    $port = if ($env:FRONTEND_PORT) { $env:FRONTEND_PORT } else { '8081' }
    Write-Host "`nOpen http://localhost:$port"
  }
  'restart' { Set-AwsEnvironment; docker compose up -d --force-recreate --wait --wait-timeout 420; docker compose ps }
  'down' { docker compose down; Write-Host 'Containers removed. The database volume healthdekho_pgdata was kept.' }
  'logs' { if ($Service) { docker compose logs --tail 100 -f $Service } else { docker compose logs --tail 100 -f } }
  'status' {
    docker compose ps
    Write-Host "`nHealth:"
    foreach ($s in 'postgres', 'backend', 'frontend') {
      $id = docker compose ps -q $s
      if ($id) { '{0,-9} {1}' -f $s, (docker inspect --format '{{.State.Status}} / health={{if .State.Health}}{{.State.Health.Status}}{{else}}n/a{{end}}' $id) }
      else { '{0,-9} not running' -f $s }
    }
    $port = if ($env:FRONTEND_PORT) { $env:FRONTEND_PORT } else { '8081' }
    Write-Host "`nFrontend: " -NoNewline
    try { (Invoke-WebRequest "http://localhost:$port/healthz" -UseBasicParsing -TimeoutSec 5).StatusCode } catch { 'unreachable' }
  }
}
