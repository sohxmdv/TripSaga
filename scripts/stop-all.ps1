<#
.SYNOPSIS
  Stops every TripSaga process: whatever listens on 8761, 8080-8084 and 5173, and the Maven /
  npm parent processes start-all.ps1 recorded in logs/pids.txt.
#>
. "$PSScriptRoot\_common.ps1"

$killed = 0
$pidFile = Join-Path $Root 'logs\pids.txt'
$ids = @()
if (Test-Path $pidFile) { $ids += Get-Content $pidFile | Where-Object { $_ -match '^\d+$' } | ForEach-Object { [int]$_ } }
foreach ($name in $Ports.Keys) {
  $id = Get-ListeningPid $Ports[$name]
  if ($id) { $ids += [int]$id }
}
foreach ($id in ($ids | Sort-Object -Unique)) {
  # taskkill /T also ends the child java/node process of a mvn/npm wrapper.
  cmd /c "taskkill /PID $id /T /F >nul 2>&1"
  if ($LASTEXITCODE -eq 0) { $killed++ }
}
if (Test-Path $pidFile) { Remove-Item $pidFile -Force }

Start-Sleep -Seconds 2
$still = @($Ports.Keys | Where-Object { Get-ListeningPid $Ports[$_] })
if ($still.Count) {
  Write-Host "Still running: $($still -join ', ')" -ForegroundColor Red
  exit 1
}
Write-Host "Stopped ($killed process trees). Ports 8761, 8080-8084 and 5173 are free." -ForegroundColor Green

