<#
.SYNOPSIS
  Tries the user and admin logins from the root .env (SEED_*) through the gateway (8080) and the
  frontend dev server (5173). Prints only OK or the HTTP status; never passwords or tokens.
#>
. "$PSScriptRoot\_common.ps1"

$envVars = Read-DotEnv
$accounts = @(
  @{ Label = 'user';  Name = $envVars['SEED_USER_USERNAME'];  Pass = $envVars['SEED_USER_PASSWORD'] },
  @{ Label = 'admin'; Name = $envVars['SEED_ADMIN_USERNAME']; Pass = $envVars['SEED_ADMIN_PASSWORD'] }
)
$targets = [ordered]@{ 'gateway  (8080)' = 'http://localhost:8080/api/auth/login'; 'frontend (5173)' = 'http://localhost:5173/api/auth/login' }

$failed = 0
foreach ($a in $accounts) {
  if (-not $a.Name -or -not $a.Pass) {
    Write-Host ("{0,-6} MISSING in .env (SEED_{1}_USERNAME / SEED_{1}_PASSWORD)" -f $a.Label, $a.Label.ToUpper()) -ForegroundColor Red
    $failed++; continue
  }
  $body = @{ username = $a.Name; password = $a.Pass } | ConvertTo-Json -Compress
  foreach ($t in $targets.Keys) {
    $code = Get-HttpStatus POST $targets[$t] $body
    if ($code -eq 200) { Write-Host ("{0,-6} {1}  OK" -f $a.Label, $t) -ForegroundColor Green }
    else { Write-Host ("{0,-6} {1}  HTTP {2}" -f $a.Label, $t, $code) -ForegroundColor Red; $failed++ }
  }
}
if ($failed) { exit 1 }
