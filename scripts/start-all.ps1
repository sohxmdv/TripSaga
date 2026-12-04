<#
.SYNOPSIS
  Starts the whole TripSaga stack on the in-memory H2 profile, each service from its own folder
  (so ../.env is found), one log per service in logs/. Waits for each to be healthy and stops at
  the first one that fails, naming it and its first error. Finishes when login through the
  gateway answers.
.NOTES
  Accounts come only from the root .env (SEED_*). Any SEED_* set in this shell would override
  .env, so they are cleared for the child processes.
#>
. "$PSScriptRoot\_common.ps1"
$ErrorActionPreference = 'Stop'

$busy = @($Ports.Keys | Where-Object { Get-ListeningPid $Ports[$_] })
if ($busy.Count) {
  Write-Host "Already running: $($busy -join ', '). Run scripts\stop-all.ps1 first." -ForegroundColor Red
  exit 1
}
if (-not (Test-Path (Join-Path $Root '.env'))) {
  Write-Host 'No .env in the project root. Copy .env.example to .env and fill it in.' -ForegroundColor Red
  exit 1
}
$secret = (Read-DotEnv)['JWT_SECRET']
if (-not $secret -or [Text.Encoding]::UTF8.GetByteCount($secret) -lt 32) {
  Write-Host 'JWT_SECRET in .env is missing or shorter than 32 bytes (see .env.example). Not starting.' -ForegroundColor Red
  exit 1
}
foreach ($k in @(Get-ChildItem Env: | Where-Object { $_.Name -like 'SEED_*' -or $_.Name -eq 'JWT_SECRET' }).Name) { Remove-Item "Env:$k" }

$logDir = Join-Path $Root 'logs'
New-Item -ItemType Directory -Force $logDir | Out-Null
$pidFile = Join-Path $logDir 'pids.txt'
Set-Content $pidFile ''

function Show-FirstError([string]$name) {
  $log = Join-Path $logDir "$name.log"
  $line = $null
  if (Test-Path $log) {
    $line = Select-String -Path $log, (Join-Path $logDir "$name.err") -Pattern 'APPLICATION FAILED TO START', '\bERROR\b', 'Exception', 'BUILD FAILURE', 'Error:' -ErrorAction SilentlyContinue |
      Select-Object -First 1
  }
  Write-Host "FAILED: $name" -ForegroundColor Red
  if ($line) { Write-Host "  first error: $($line.Line.Trim())" -ForegroundColor Red }
  Write-Host "  full log: $log"
}

function Start-Service2([string]$name, [string]$profile) {
  $out = Join-Path $logDir "$name.log"; $err = Join-Path $logDir "$name.err"
  if ($name -eq 'frontend') {
    $p = Start-Process -FilePath 'npm.cmd' -ArgumentList 'run', 'dev' -WorkingDirectory (Join-Path $Root 'frontend') `
      -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
  } else {
    $mvnArgs = @('-q', 'spring-boot:run')
    if ($profile) { $mvnArgs += "-Dspring-boot.run.profiles=$profile" }
    $p = Start-Process -FilePath 'mvn.cmd' -ArgumentList $mvnArgs -WorkingDirectory (Join-Path $Root $name) `
      -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
  }
  Add-Content $pidFile $p.Id
  return $p
}

# Waits until $check returns $true; fails if the process exits or time runs out.
function Wait-Healthy([string]$name, $proc, [scriptblock]$check, [int]$seconds = 180) {
  $deadline = (Get-Date).AddSeconds($seconds)
  while ((Get-Date) -lt $deadline) {
    if ($proc.HasExited) { Show-FirstError $name; Write-Host '  (process exited)'; & "$PSScriptRoot\stop-all.ps1" | Out-Null; exit 1 }
    if (& $check) { Write-Host ("  OK   {0,-17} :{1}" -f $name, $Ports[$name]) -ForegroundColor Green; return }
    Start-Sleep -Seconds 2
  }
  Show-FirstError $name; Write-Host "  (not healthy after $seconds s)"; & "$PSScriptRoot\stop-all.ps1" | Out-Null; exit 1
}

$badLogin = '{"username":"start-all-probe","password":"x"}'
Write-Host 'Starting TripSaga (h2 profile)...'

$p = Start-Service2 'discovery-server' $null
Wait-Healthy 'discovery-server' $p { (Get-HttpStatus GET 'http://localhost:8761/eureka/apps') -eq 200 }

# These four do not depend on each other: start together, then wait for each.
$procs = [ordered]@{}
foreach ($n in 'flight-service', 'hotel-service', 'payment-service', 'booking-service') { $procs[$n] = Start-Service2 $n 'h2' }
Wait-Healthy 'flight-service'  $procs['flight-service']  { (Get-HttpStatus GET 'http://localhost:8081/flights') -eq 200 }
Wait-Healthy 'hotel-service'   $procs['hotel-service']   { (Get-HttpStatus GET 'http://localhost:8082/hotels') -eq 200 }
Wait-Healthy 'payment-service' $procs['payment-service'] { (Get-HttpStatus GET 'http://localhost:8083/payments/999999999') -gt 0 }
# 401 for an unknown account means booking-service is up and checking logins.
Wait-Healthy 'booking-service' $procs['booking-service'] { (Get-HttpStatus POST 'http://localhost:8084/auth/login' $badLogin) -eq 401 }

$p = Start-Service2 'api-gateway' $null
# 401 (not 503) means the gateway has found booking-service in Eureka.
Wait-Healthy 'api-gateway' $p { (Get-HttpStatus POST 'http://localhost:8080/api/auth/login' $badLogin) -eq 401 } 240

# Every service must be registered in Eureka, and booking-service / the gateway must have fetched
# that list (every 5 s), before a booking can reach flight, hotel and payment.
$needed = 'FLIGHT-SERVICE', 'HOTEL-SERVICE', 'PAYMENT-SERVICE', 'BOOKING-SERVICE', 'API-GATEWAY'
$deadline = (Get-Date).AddSeconds(120)
do {
  $apps = @()
  try {
    $r = Invoke-WebRequest 'http://localhost:8761/eureka/apps' -Headers @{ Accept = 'application/json' } -UseBasicParsing -TimeoutSec 5
    $apps = @(($r.Content | ConvertFrom-Json).applications.application | ForEach-Object { $_.name })
  } catch { }
  $missing = @($needed | Where-Object { $apps -notcontains $_ })
  if ($missing.Count) { Start-Sleep -Seconds 2 }
} while ($missing.Count -and (Get-Date) -lt $deadline)
if ($missing.Count) {
  Write-Host "FAILED: not registered in Eureka: $($missing -join ', ')" -ForegroundColor Red
  & "$PSScriptRoot\stop-all.ps1" | Out-Null; exit 1
}
Start-Sleep -Seconds 7
Write-Host '  OK   all services registered in Eureka' -ForegroundColor Green

$p = Start-Service2 'frontend' $null
Wait-Healthy 'frontend' $p { (Get-HttpStatus POST 'http://localhost:5173/api/auth/login' $badLogin) -eq 401 } 120

$seed = Select-String -Path (Join-Path $logDir 'booking-service.log') -Pattern 'account not seeded' -ErrorAction SilentlyContinue
if ($seed) { foreach ($s in $seed) { Write-Host "  WARNING: $($s.Line.Trim() -replace '^.*: ','')" -ForegroundColor Yellow } }
Write-Host "`nReady: http://localhost:5173  (logs in $logDir). Check logins: scripts\check-login.ps1" -ForegroundColor Green

