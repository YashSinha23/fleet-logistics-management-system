# Dot-sourced inside trip.ps1. Keep Tracking up during the simulated GPS outage.
Write-Host "Checking last-known position and stale alerts for $orderId."
Wait-For 'initial customer map' {
    $null -ne (Invoke-Api GET $mapPath 200).trip.position
} 35 | Out-Null
$alertId = Wait-For 'one dispatcher alert after 30 seconds without GPS' {
    Read-Database tracking_db "SELECT id FROM dispatcher_alerts WHERE order_id='$orderId' AND resolved_at IS NULL"
} 100
Assert-Condition ($alertId -match '^[0-9]+$') 'Missing alert ID.'
$frozen = (Invoke-Api GET $mapPath 200).trip
Assert-Condition ($null -ne $frozen.position -and $frozen.progress -lt 2) 'No in-progress map snapshot.'
Write-Host "PASS: alert $alertId opened. Last observation $($frozen.observedAt)."
Wait-For 'all 100 Fleet positions to age beyond 90 seconds' {
    (Read-Database $fleetDb "SELECT count(*) FROM driver_locations WHERE recorded_at < now() - interval '90 seconds'") -eq '100'
} 90 | Out-Null
$later = (Invoke-Api GET $mapPath 200).trip
Assert-Condition ($later.observedAt -eq $frozen.observedAt -and $later.progress -eq $frozen.progress -and
    $later.position.latitude -eq $frozen.position.latitude -and
    $later.position.longitude -eq $frozen.position.longitude) 'Map exposed motion during GPS loss.'
$probe = New-PendingOrder
Wait-For 'Fleet to defer the second order' {
    (Read-Database $fleetDb "SELECT count(*) FROM order_assignment_requests WHERE order_id='$probe' AND assignment_id IS NULL AND next_attempt_at > search_deadline_at AND next_attempt_at > now()") -eq '1'
} 30 | Out-Null
Assert-Condition ((Invoke-Api POST "/api/v1/orders/$probe/cancel" 200).status -eq 'CANCELLED') 'Probe cancellation failed.'
Write-Host 'PASS: map snapshot stayed fixed, stale fleet excluded and probe order cancelled.'
Wait-For 'fresh positions and customer map after GPS restoration' {
    $current = (Invoke-Api GET $mapPath 200).trip
    $current.observedAt -ne $frozen.observedAt -and $current.progress -gt $frozen.progress -and
        (Read-Database $fleetDb "SELECT count(*) >= 80 FROM driver_locations WHERE recorded_at > now() - interval '30 seconds'") -eq 't'
} 75 | Out-Null
Write-Host 'PASS: fresh GPS resumed and map caught up.'
