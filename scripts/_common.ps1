# Shared helpers for start-all / stop-all / check-login. Works in Windows PowerShell 5.1 and 7.

$Root = Split-Path -Parent $PSScriptRoot
$Ports = [ordered]@{
  'discovery-server' = 8761; 'flight-service' = 8081; 'hotel-service' = 8082
  'payment-service' = 8083; 'booking-service' = 8084; 'api-gateway' = 8080; 'frontend' = 5173
}

# HTTP status of a request, 0 if nothing answered. Never returns the body.
function Get-HttpStatus([string]$Method, [string]$Url, [string]$Body) {
  try {
    $p = @{ Method = $Method; Uri = $Url; UseBasicParsing = $true; TimeoutSec = 10 }
    if ($Body) { $p.ContentType = 'application/json'; $p.Body = $Body }
    return [int](Invoke-WebRequest @p).StatusCode
  } catch {
    $r = $_.Exception.Response
    if ($r) { return [int]$r.StatusCode }
    return 0
  }
}

function Get-ListeningPid([int]$Port) {
  $c = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($c) { return $c.OwningProcess }
  return $null
}

# KEY=VALUE pairs from the root .env (comments and blank lines skipped). Values are never printed.
function Read-DotEnv {
  $file = Join-Path $Root '.env'
  $vars = @{}
  if (-not (Test-Path $file)) { return $vars }
  foreach ($line in [IO.File]::ReadAllLines($file)) {
    $t = $line.Trim()
    if (-not $t -or $t.StartsWith('#')) { continue }
    $i = $t.IndexOf('=')
    if ($i -lt 1) { continue }
    $key = $t.Substring(0, $i).Trim().TrimStart([char]0xFEFF)
    $val = $t.Substring($i + 1).Trim()
    if ($val.Length -ge 2 -and (($val[0] -eq '"' -and $val[-1] -eq '"') -or ($val[0] -eq "'" -and $val[-1] -eq "'"))) {
      $val = $val.Substring(1, $val.Length - 2)
    }
    $vars[$key] = $val
  }
  return $vars
}
