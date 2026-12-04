<#
  TripSaga end-to-end demo through the API gateway (http://localhost:8080 by default).
  Runs: auth checks, success, every admin failure rule, a real declined card, real sold-out
  cases and the demo wallet (refund credit, debits, insufficient balance), and checks after each
  one that seats and rooms are back where they should be. It resets the user's wallet.

  Logins: taken from SEED_USER_USERNAME / SEED_USER_PASSWORD / SEED_ADMIN_USERNAME /
  SEED_ADMIN_PASSWORD if they are set in this shell, otherwise you are prompted. Nothing is printed.

  Needs fresh inventory (flight UK-303 with 1 seat, hotel Sunset Beach Inn with 1 room): run it
  right after starting flight-service and hotel-service on the h2 profile, or after resetting
  flight_db and hotel_db. It books real seats, so a second run without a reset will report
  the sold-out steps differently.

  Usage:  powershell -ExecutionPolicy Bypass -File scripts\demo-gateway.ps1 [-Gateway http://localhost:8080]
#>
param([string]$Gateway = 'http://localhost:8080')
$ErrorActionPreference = 'Stop'
$api = "$Gateway/api"
$script:fails = 0

function Get-Secret($envName, $prompt) {
  $v = [Environment]::GetEnvironmentVariable($envName)
  if ($v) { return $v }
  $s = Read-Host $prompt -AsSecureString
  return [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
}
function Get-Name($envName, $prompt) {
  $v = [Environment]::GetEnvironmentVariable($envName)
  if ($v) { return $v } else { return Read-Host $prompt }
}
function Check($ok, $what) {
  if ($ok) { Write-Host "  PASS  $what" -ForegroundColor Green } else { Write-Host "  FAIL  $what" -ForegroundColor Red; $script:fails++ }
}
function Status($method, $path, $headers = @{}, $body = $null) {
  try {
    $p = @{ Method = $method; Uri = "$api$path"; Headers = $headers; ContentType = 'application/json' }
    if ($body) { $p.Body = $body }
    Invoke-RestMethod @p | Out-Null; return 200
  } catch { return [int]$_.Exception.Response.StatusCode }
}
function Login($u, $p) {
  (Invoke-RestMethod -Method Post "$api/auth/login" -ContentType 'application/json' -Body (@{ username = $u; password = $p } | ConvertTo-Json)).token
}
# Windows PowerShell 5.1 passes a JSON array down the pipeline as one object: enumerate with foreach.
function Get-List($path, $headers = @{}) {
  $r = Invoke-RestMethod "$api$path" -Headers $headers
  $list = @(); foreach ($x in $r) { $list += $x }; return ,$list
}
function Inventory {
  $f = @{}; foreach ($x in (Get-List '/flights')) { $f[[int]$x.id] = $x.availableSeats }
  $h = @{}; foreach ($x in (Get-List '/hotels')) { $h[[int]$x.id] = $x.availableRooms }
  [pscustomobject]@{ F = $f; H = $h }
}
function Same($a, $b) { (($a.F.Keys | Where-Object { $a.F[$_] -ne $b.F[$_] }).Count -eq 0) -and (($a.H.Keys | Where-Object { $a.H[$_] -ne $b.H[$_] }).Count -eq 0) }
function Book($flightId, $hotelId, $card) {
  Invoke-RestMethod -Method Post "$api/bookings" -Headers $script:U -ContentType 'application/json' `
    -Body (@{ flightId = $flightId; hotelId = $hotelId; cardNumber = $card } | ConvertTo-Json)
}
function AdminView($id) { Invoke-RestMethod "$api/admin/bookings/$id" -Headers $script:A }
function Rule($type, $target, $on) {
  $b = @{ type = $type; enabled = $on }; if ($target) { $b.targetId = $target }
  Invoke-RestMethod -Method Put "$api/admin/failure-rules" -Headers $script:A -ContentType 'application/json' -Body ($b | ConvertTo-Json) | Out-Null
}
function Log($b) { ($b.steps | ForEach-Object { "$($_.step) $($_.action) $($_.outcome)" + $(if ($_.failureType) { " $($_.failureType)" } else { '' }) }) -join ' | ' }
function FailedFlow($label, $booking, $expectType, $expectStep, $before) {
  $adm = AdminView $booking.id
  Write-Host "    log: $(Log $adm)"
  Check ($booking.status -eq 'FAILED') "$label -> booking FAILED"
  Check ($adm.failureType -eq $expectType) "$label -> admin sees failureType $expectType (got $($adm.failureType))"
  Check ($null -eq $booking.failureType) "$label -> user response has no failureType"
  Check (-not (($booking | ConvertTo-Json -Depth 5) -match 'imulat|admin rule')) "$label -> user response never mentions simulation"
  $failed = $adm.steps | Where-Object { $_.action -eq 'EXECUTE' -and $_.outcome -eq 'FAILED' }
  Check ($failed.step -eq $expectStep) "$label -> fails at $expectStep"
  Check ($adm.compensationComplete -eq $true) "$label -> compensation complete"
  $comp = @($adm.steps | Where-Object action -eq 'COMPENSATE' | ForEach-Object step)
  $order = @('PAYMENT', 'HOTEL', 'FLIGHT') | Where-Object { $comp -contains $_ }
  Check ((($comp -join ',') -eq ($order -join ','))) "$label -> compensation runs in reverse order ($($comp -join ' -> '))"
  $after = Inventory
  Check (Same $before $after) "$label -> seats and rooms restored"
}

Write-Host "TripSaga demo through $Gateway"
$userName = Get-Name 'SEED_USER_USERNAME' 'User login'
$userPass = Get-Secret 'SEED_USER_PASSWORD' 'User password'
$adminName = Get-Name 'SEED_ADMIN_USERNAME' 'Admin login'
$adminPass = Get-Secret 'SEED_ADMIN_PASSWORD' 'Admin password'
$script:U = @{ Authorization = "Bearer $(Login $userName $userPass)" }
$script:A = @{ Authorization = "Bearer $(Login $adminName $adminPass)" }

Write-Host "`n1. Login and roles"
Check ((Status GET '/bookings') -eq 401) 'no token -> 401'
Check ((Status GET '/admin/failure-rules' $script:U) -eq 403) 'user on admin endpoint -> 403'
Check ((Status GET '/admin/failure-rules' $script:A) -eq 200) 'admin on admin endpoint -> 200'
Check ((Status POST '/auth/login' @{} (@{ username = $userName; password = 'definitely-wrong' } | ConvertTo-Json)) -eq 401) 'wrong password -> 401'
Check ((Status POST '/payments' $script:U '{}') -eq 404) 'payment endpoint blocked at gateway'
Check ((Status POST '/flight-reservations/1/release' $script:U) -eq 404) 'release endpoint blocked at gateway'
Invoke-RestMethod -Method Delete "$api/admin/failure-rules" -Headers $script:A | Out-Null

Write-Host "`n2. Success"
$before = Inventory
$b = Book 1 1 '4111 1111 1111 1111'
$after = Inventory
Write-Host "    log: $(Log $b)"
Check ($b.status -eq 'CONFIRMED') 'booking CONFIRMED'
Check (($after.F[1] -eq $before.F[1] - 1) -and ($after.H[1] -eq $before.H[1] - 1)) 'one seat and one room taken'

Write-Host "`n3. Admin rule: fail flight 2"
Rule FLIGHT 2 $true; $before = Inventory
FailedFlow 'fail flight' (Book 2 2 '4111111111111111') 'SIMULATED' 'FLIGHT' $before
Rule FLIGHT 2 $false

Write-Host "`n4. Admin rule: fail hotel 2"
Rule HOTEL 2 $true; $before = Inventory
FailedFlow 'fail hotel' (Book 2 2 '4111111111111111') 'SIMULATED' 'HOTEL' $before
Rule HOTEL 2 $false

Write-Host "`n5. Admin rule: decline payments"
Rule PAYMENT_DECLINE $null $true; $before = Inventory
FailedFlow 'decline payments' (Book 2 2 '4111111111111111') 'SIMULATED' 'PAYMENT' $before
Rule PAYMENT_DECLINE $null $false

Write-Host "`n6. Admin rule: fail after payment (refund)"
Rule AFTER_PAYMENT $null $true; $before = Inventory
$b = Book 2 2 '4111111111111111'
FailedFlow 'after payment' $b 'SIMULATED' 'CONFIRM' $before
$adm = AdminView $b.id
Check (@($adm.steps | Where-Object { $_.step -eq 'PAYMENT' -and $_.action -eq 'COMPENSATE' -and $_.outcome -eq 'SUCCESS' }).Count -eq 1) 'after payment -> refund recorded'

Write-Host "`n7. Several rules: the first matching step fails"
Rule HOTEL 2 $true; Rule PAYMENT_DECLINE $null $true; $before = Inventory
FailedFlow 'several rules' (Book 2 2 '4111111111111111') 'SIMULATED' 'HOTEL' $before
Invoke-RestMethod -Method Delete "$api/admin/failure-rules" -Headers $script:A | Out-Null
Check ((Get-List '/admin/failure-rules' $script:A).Count -eq 0) 'reset all -> no rules left'

Write-Host "`n8. Real declined card (ends in 0000)"
$before = Inventory
FailedFlow 'declined card' (Book 2 2 '4111111111110000') 'BUSINESS' 'PAYMENT' $before

Write-Host "`n9. Real sold-out flight (UK-303, 1 seat)"
$first = Book 3 2 '4111111111111111'
Check ($first.status -eq 'CONFIRMED') 'last seat on flight 3 booked'
$before = Inventory
Check ($before.F[3] -eq 0) 'flight 3 now shows 0 seats'
$b = Book 3 2 '4111111111111111'
FailedFlow 'sold-out flight' $b 'BUSINESS' 'FLIGHT' $before
Check ($b.failureReason -match 'No seats') "user sees the real reason: $($b.failureReason)"

Write-Host "`n10. Real sold-out hotel (Sunset Beach Inn, 1 room)"
$first = Book 1 3 '4111111111111111'
Check ($first.status -eq 'CONFIRMED') 'last room at hotel 3 booked'
$before = Inventory
Check ($before.H[3] -eq 0) 'hotel 3 now shows 0 rooms'
FailedFlow 'sold-out hotel' (Book 1 3 '4111111111111111') 'BUSINESS' 'HOTEL' $before

Write-Host "`n11. Demo wallet"
function Wallet { Invoke-RestMethod "$api/wallet" -Headers $script:U }
function BookWallet($flightId, $hotelId) {
  Invoke-RestMethod -Method Post "$api/bookings" -Headers $script:U -ContentType 'application/json' `
    -Body (@{ flightId = $flightId; hotelId = $hotelId; paymentMethod = 'WALLET' } | ConvertTo-Json)
}
Check ((Status GET '/wallet') -eq 401) 'wallet without token -> 401'
Check ((Status POST "/admin/wallets/$userName/reset" $script:U) -eq 403) 'user cannot reset a wallet -> 403'
Check ((Status GET '/wallets/1' $script:U) -eq 404) 'payment-service wallets are not exposed'
$start = [decimal](Invoke-RestMethod -Method Post "$api/admin/wallets/$userName/reset" -Headers $script:A).balance
Check ([decimal](Wallet).balance -eq $start) "admin reset -> balance $start"
$inv = Get-List '/flights'; $hot = Get-List '/hotels'
$price = [decimal](($inv | Where-Object id -eq 2).price) + [decimal](($hot | Where-Object id -eq 1).pricePerNight)

Rule AFTER_PAYMENT $null $true; $before = Inventory
$b = BookWallet 2 1
FailedFlow 'wallet, fail after payment' $b 'SIMULATED' 'CONFIRM' $before
Check ([decimal](Wallet).balance -eq $start) 'wallet debited then credited back: balance unchanged'
Invoke-RestMethod -Method Delete "$api/admin/failure-rules" -Headers $script:A | Out-Null

$expected = $start; $n = 0
while ($expected -ge $price -and $n -lt 5) {
  $before = Inventory
  $b = BookWallet 2 1
  if ($b.status -ne 'CONFIRMED') { break }
  $expected -= $price; $n++
  Check ($b.paymentMethod -eq 'WALLET' -and $null -eq $b.cardLastFour) "wallet booking $n confirmed, no card stored"
}
Check ($n -gt 0) "at least one wallet booking confirmed ($n)"
Check ([decimal](Wallet).balance -eq $expected) "balance after $n booking(s) is $expected"
$hot = Get-List '/hotels'; $flt = Get-List '/flights'
$fid = ($flt | Where-Object { $_.availableSeats -gt 0 } | Select-Object -First 1).id
$hid = ($hot | Where-Object { $_.availableRooms -gt 0 } | Select-Object -First 1).id
$cost = [decimal](($flt | Where-Object id -eq $fid).price) + [decimal](($hot | Where-Object id -eq $hid).pricePerNight)
if ($fid -and $hid -and $cost -gt $expected) {
  $before = Inventory
  $b = BookWallet $fid $hid
  FailedFlow 'insufficient balance' $b 'BUSINESS' 'PAYMENT' $before
  Check ($b.failureReason -match 'Insufficient balance') "user sees: $($b.failureReason)"
  Check ([decimal](Wallet).balance -eq $expected) 'balance unchanged after the decline'
} else {
  Write-Host '  SKIP  insufficient balance (not enough inventory left, or the balance still covers a trip)' -ForegroundColor Yellow
}
$entries = @((Wallet).entries)
Check ((@($entries | Where-Object type -eq 'REFUND_CREDIT')).Count -ge 1) 'wallet history shows the refund credit'

Write-Host "`n12. Ownership"
$mine = Get-List '/bookings' $script:U
Check (@($mine | Where-Object { $_.ownerUsername -ne $userName }).Count -eq 0) "user list contains only $userName's bookings ($($mine.Count))"

Write-Host ''
if ($script:fails) { Write-Host "$script:fails check(s) FAILED" -ForegroundColor Red; exit 1 } else { Write-Host 'All checks passed' -ForegroundColor Green }
