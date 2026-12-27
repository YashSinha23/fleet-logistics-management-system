# Dot-sourced by trip.ps1 only in the isolated -CheckRestart scenario.
function Restart-Simulation {
    Stop-App 'simulation-service'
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
Restart-Simulation
$after = Invoke-Api GET $mapPath 200
Assert-Condition ($after.order.status -eq 'IN_TRANSIT' -and $after.trip.progress -eq 1 -and
    $after.trip.toPickup.Count -eq $before.toPickup.Count -and
    $after.trip.toDelivery.Count -eq $before.toDelivery.Count -and
    $after.trip.position.latitude -eq $before.position.latitude -and
    $after.trip.position.longitude -eq $before.position.longitude) 'Restart reset the route or skipped the wait.'
Assert-Condition ((Get-Content "$logDir/simulation-service.log" -Raw) -match "Resumed assignment $assignmentId .*1 accepted") 'Missing reconciliation.'
Write-Host "PASS: recovered $assignmentId at pickup with its original route, wait and accepted receipt."
