# Dot-sourced by trip.ps1 only in the isolated -CheckRestart scenario.
# The customer token stays in the parent scope. Only this disposable database gets a test admin.
$admin = @{ email = "trip-admin-$runId@example.test"; password = [guid]::NewGuid().ToString('N') }
Invoke-Api POST '/api/v1/auth/register' 201 ($admin + @{ fullName = "Fleet Test Customer" }) | Out-Null
Read-Database auth_db "UPDATE users SET role='ADMIN' WHERE email='$($admin.email)'" | Out-Null
$adminToken = (Invoke-Api POST '/api/v1/auth/login' 200 $admin).accessToken
function Read-Admin([string]$Path, [int]$Code = 200) {
    $token = $adminToken
    Invoke-Api GET $Path $Code
}

function Restart-Simulation([switch]$CheckOffline) {
    Stop-App 'simulation-service'
    if ($CheckOffline) {
        $offline = Read-Admin "$driverPath/trip"
        Assert-Condition ($offline.routeStatus -eq 'UNAVAILABLE' -and $null -eq $offline.route -and
            $offline.stops.pickup.address -eq $pickup.address) 'Offline Simulation lost stops or exposed a route.'
    }
    Start-App 'simulation-service' 18085 'trip-workers'
    Wait-For 'Simulation to restart' { (Get-Content "$logDir/simulation-service.log" -Raw) -match 'Started SimulationServiceApplication' } 120 | Out-Null
}

$before = Wait-For 'accepted pickup during the simulated wait' {
    $view = Invoke-Api GET $mapPath 200
    if ($view.order.status -eq 'IN_TRANSIT' -and $view.trip.progress -eq 1) { $view.trip }
} 180
$assignmentId = Read-Database $fleetDb "SELECT id FROM assignments WHERE order_id='$orderId' AND status='ACTIVE';"
$receiptUrl = "http://127.0.0.1:18084/internal/v1/simulation-receipts/$assignmentId"
try {
    $statusCode = (Invoke-WebRequest $receiptUrl -UseBasicParsing).StatusCode
} catch {
    $statusCode = [int]$_.Exception.Response.StatusCode
}
Assert-Condition ($statusCode -in 401,403) 'Anonymous receipt access was allowed.'
$receipts = Invoke-RestMethod $receiptUrl -Headers @{ 'X-Simulation-Key' = $env:SIMULATION_CATALOG_KEY }
Assert-Condition ($receipts.Count -eq 1) 'Expected one accepted pickup.'
$driverId = Read-Database $fleetDb "SELECT driver_id FROM assignments WHERE id='$assignmentId'"
$driverPath = "/api/v1/admin/fleet/drivers/$driverId"
$detail = Read-Admin $driverPath
Assert-Condition ($detail.driver.driverId -eq $driverId -and $detail.assignment.assignmentId -eq $assignmentId -and
    $detail.available -eq $false -and $detail.registrationCode) 'Missing busy driver details.'
$activeTrip = Read-Admin "$driverPath/trip"
Assert-Condition ($activeTrip.assignment.orderId -eq $orderId -and $activeTrip.routeStatus -eq 'READY' -and
    $activeTrip.stops.pickup.address -eq $pickup.address -and $activeTrip.stops.delivery.address -eq $delivery.address -and
    $activeTrip.route.toPickup.Count -eq $before.toPickup.Count -and $activeTrip.route.toDelivery.Count -eq $before.toDelivery.Count -and
    $activeTrip.route.progress -eq 1 -and $activeTrip.route.roadMeters -gt 0) 'Admin stops or route differ from customer trip.'
$internal = "http://127.0.0.1:18085/internal/v1/assignments/$assignmentId/route?driverId=$driverId&orderId=$orderId"
try { $code = (Invoke-WebRequest $internal -UseBasicParsing).StatusCode } catch { $code = [int]$_.Exception.Response.StatusCode }
Assert-Condition ($code -eq 403) 'Anonymous private route access succeeded.'
Restart-Simulation -CheckOffline
Assert-Condition ((Read-Admin "$driverPath/trip").routeStatus -eq 'READY') 'Admin route missing after restart.'
Write-Host 'PASS: active driver, addresses and route verified before, during and after Simulation restart.'
$after = Invoke-Api GET $mapPath 200
Assert-Condition ($after.order.status -eq 'IN_TRANSIT' -and $after.trip.progress -eq 1 -and
    $after.trip.toPickup.Count -eq $before.toPickup.Count -and
    $after.trip.toDelivery.Count -eq $before.toDelivery.Count -and
    $after.trip.position.latitude -eq $before.position.latitude -and
    $after.trip.position.longitude -eq $before.position.longitude) 'Restart reset the route or skipped the wait.'
Assert-Condition ((Get-Content "$logDir/simulation-service.log" -Raw) -match "Resumed assignment $assignmentId .*1 accepted") 'Missing reconciliation.'
Write-Host "PASS: recovered $assignmentId at pickup with its original route, wait and accepted receipt."
if ($env:FLEET_E2E_ADMIN_UI -eq '1') {
    $fixture = $admin + @{ driverId = $driverId; pickup = $pickup.address; delivery = $delivery.address }
    $fixture | ConvertTo-Json -Compress | node (Join-Path $root 'frontend/scripts/admin-live.mjs')
    Assert-Condition ($LASTEXITCODE -eq 0) 'Live admin trip UI check failed.'
}
