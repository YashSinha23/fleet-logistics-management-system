# Dot-sourced by verify.ps1 -Stage5 inside its process and Compose cleanup scope.
Start-App 'tracking-service' 18084 'trip-workers'
Start-App 'simulation-service' 18085 'trip-workers'
Wait-For 'Tracking startup' { Test-Http 'http://127.0.0.1:18084/actuator/health' } 120 | Out-Null
if ($CheckBurst) {
    . (Join-Path $root 'infra/stage6-e2e/burst.ps1')
    return
}
Wait-For 'simulated driver reports' {
    (Read-Database tracking_db 'SELECT count(distinct driver_id) FROM driver_location_reports') -eq '100'
} 120 | Out-Null
if ($CheckRoaming) {
    # A heartbeat repeats one point. Require real motion before any orders exist.
    Wait-For 'at least 80 drivers reporting multiple positions without orders' {
        (Read-Database tracking_db @"
SELECT count(*) >= 80 FROM (
    SELECT driver_id FROM driver_location_reports GROUP BY driver_id
    HAVING count(DISTINCT (latitude, longitude)) >= 3
) moving
"@) -eq 't'
    } 150 | Out-Null
    Write-Host 'PASS: at least 80 drivers moved before any order.'
}
if ($CheckBehaviour) {
    $catalogUrl = 'http://127.0.0.1:18082/internal/v1/simulated-drivers'
    $headers = @{ 'X-Simulation-Key' = $env:SIMULATION_CATALOG_KEY }
    $resting = Wait-For 'a natural driver break and both other activities' {
        $log = Get-Content "$logDir/simulation-service.log" -Raw
        if ($log -match 'activity WAITING' -and $log -match 'activity REPOSITIONING' -and $log -match 'activity ON_BREAK') {
            $drivers = Invoke-RestMethod $catalogUrl -Headers $headers
            $drivers | Where-Object { $_.onBreak -and -not $_.available } | Select-Object -First 1
        }
    } 150
    $id = ([guid]$resting.driverId).ToString()
    Assert-Condition ((Read-Database $fleetDb "SELECT activity FROM fleet_driver_activity WHERE driver_id='$id'") -eq 'ON_BREAK') 'Break missing from Fleet activity.'
    Write-Host "PASS: waiting and repositioning observed. Driver $id is on break and unavailable."
    Wait-For 'break expiry and restored availability' {
        $drivers = Invoke-RestMethod $catalogUrl -Headers $headers
        $drivers | Where-Object { $_.driverId -eq $id -and $_.available -and -not $_.onBreak }
    } 90 | Out-Null
    Wait-For 'all idle activities projected from Kafka' {
        (Read-Database $fleetDb "SELECT count(*) = 100 AND count(DISTINCT activity) FILTER (WHERE activity IN ('ROAMING','WAITING','REPOSITIONING')) = 3 FROM fleet_driver_activity") -eq 't'
    } 120 | Out-Null
    Write-Host 'PASS: all 100 drivers present and all three idle activities projected.'
    Write-Host 'PASS: Fleet automatically restored eligibility after the break.'
}
if (-not $CheckGps -and -not $CheckRestart) {
    Stop-App 'tracking-service'
    Copy-Item "$logDir/tracking-service.log" "$logDir/tracking-before-stop.log"
}

$pickup = @{ address = 'Midtown'; latitude = 40.758; longitude = -73.98 }
$orderId = New-PendingOrder
function Read-InitialEstimate {
    Read-Database $orderDb @"
SELECT concat_ws('|', quoted_at, distance_meters, drive_seconds, base_fee_cents,
                 rate_cents_per_mile, distance_fee_cents, total_cents, eta_min_seconds, eta_max_seconds)
FROM order_initial_quotes WHERE order_id='$orderId'
  AND distance_fee_cents = round(distance_meters * rate_cents_per_mile / 1609.344)
  AND eta_min_seconds = ceil(drive_seconds) + 150 AND eta_max_seconds = ceil(drive_seconds) + 780
"@
}
$initialEstimate = Read-InitialEstimate
Assert-Condition (![string]::IsNullOrWhiteSpace($initialEstimate)) 'Incorrect initial road charge or ETA.'

$mapPath = "/api/v1/tracking/$orderId"
if ($CheckRestart) {
    . (Join-Path $root 'infra/stage6-e2e/restart.ps1')
} elseif ($CheckGps) {
    . (Join-Path $PSScriptRoot 'gps.ps1')
} else {
    Write-Host "Tracking stopped. Waiting for pickup on the live map for $orderId."
    $view = Wait-For 'arrival while Tracking is offline' {
        $snapshot = Invoke-Api GET $mapPath 200
        if ($snapshot.trip.progress -ge 1) { $snapshot }
    } 240
    Assert-Condition ($view.order.status -eq 'ASSIGNED') 'Order advanced without Tracking.'
    Assert-Condition ($view.trip.toPickup.Count -ge 2 -and $view.trip.toDelivery.Count -ge 2 -and
        $null -ne $view.trip.position) 'Missing map geometry or position.'
    Assert-Condition ((Read-Database tracking_db "SELECT count(*) FROM trip_milestones WHERE order_id='$orderId'") -eq '0') 'Unexpected persisted arrival.'
    if ($CheckBehaviour) {
        Assert-Condition ((Read-Database $fleetDb "SELECT activity FROM fleet_driver_activity WHERE order_id='$orderId'") -eq 'ASSIGNED') 'Unaccepted pickup changed Fleet activity.'
    }
    Write-Host 'PASS: live route reached pickup while Order remained ASSIGNED. Restarting Tracking.'
    Start-App 'tracking-service' 18084 'trip-workers'
}
Wait-For 'delivery after recovery' {
    $snapshot = Invoke-Api GET $mapPath 200
    $snapshot.order.status -eq 'DELIVERED' -and $snapshot.trip.progress -eq 2
} 300 | Out-Null
Wait-For 'completed assignment and available driver' {
    (Read-Database $fleetDb "SELECT a.status || '|' || d.available::text FROM assignments a JOIN drivers d ON d.id=a.driver_id WHERE a.order_id='$orderId'") -eq 'COMPLETED|true'
} | Out-Null
if ($CheckBehaviour) {
    Wait-For 'accepted pickup and return to idle activity' {
        (Read-Database $fleetDb "SELECT v.activity IN ('ROAMING','REPOSITIONING','WAITING','ON_BREAK') FROM assignments a JOIN fleet_driver_activity v USING(driver_id) WHERE a.order_id='$orderId' AND a.pickup_accepted_at IS NOT NULL AND v.assignment_id IS NULL") -eq 't'
    } 90 | Out-Null
    Write-Host 'PASS: Fleet recorded the accepted pickup and cleared active work after delivery.'
}
Write-Host 'PASS: order delivered and driver released.'
if ($CheckGps) {
    Wait-For 'the same alert to resolve' {
        (Read-Database tracking_db "SELECT count(*) FROM dispatcher_alerts WHERE order_id='$orderId' AND id=$alertId AND resolved_at IS NOT NULL") -eq '1'
    } | Out-Null
    $evidence = Read-Database tracking_db @"
SELECT count(*) = 1 AND bool_and(m.reached_at < m.accepted_at - interval '5 seconds')
FROM trip_milestones m WHERE order_id='$orderId' AND milestone='DeliveryReached'
"@
    Assert-Condition ($evidence -eq 't') 'Delivery was not observed during the interruption.'
    Assert-Condition ((Read-Database tracking_db "SELECT count(*) FROM dispatcher_alerts WHERE order_id='$orderId'") -eq '1') 'Unexpected duplicate alerts.'
    Write-Host "PASS: alert $alertId resolved and the delayed delivery kept its original arrival time."
}

# Rebuild valid envelopes with original IDs, then fresh IDs for the same stops.
# The last fresh ID is a processing barrier on the same Kafka partition.
$marker = [guid]::NewGuid().ToString()
$messages = @(Read-Database tracking_db @"
SELECT json_build_object('eventId', CASE WHEN n=1 THEN event_id
    WHEN milestone='DeliveryReached' THEN '$marker'::uuid ELSE gen_random_uuid() END,
    'orderId',order_id,'driverId',driver_id,'assignmentId',assignment_id,
    'eventType',milestone,'schemaVersion',1,'occurredAt',reached_at,
    'reachedAt',reached_at,'latitude',latitude,'longitude',longitude)
FROM trip_milestones CROSS JOIN generate_series(1,2) AS n
WHERE order_id='$orderId' ORDER BY n, milestone DESC
"@)
Assert-Condition ($messages.Count -eq 4) 'Expected two milestones to replay.'
Publish-Events 'simulation.events.v1' $orderId $messages
Wait-For 'duplicate reports to be consumed' {
    (Read-Database tracking_db "SELECT count(*) FROM tracking_processed_events WHERE event_id='$marker'") -eq '1'
} | Out-Null
$counts = Read-Database tracking_db @"
SELECT (SELECT count(*) FROM trip_milestones WHERE order_id='$orderId'),
       (SELECT count(*) FROM tracking_outbox WHERE event_key='$orderId'),
       (SELECT count(*) FROM synthetic_trip_summaries WHERE order_id='$orderId')
"@
Assert-Condition ($counts -eq '2|2|1') "Unexpected milestones, outbox and summary counts: $counts"
$summary = Read-Database tracking_db @"
SELECT s.data_source, f.road_meters, f.estimated_seconds, o.actual_seconds
FROM synthetic_trip_summaries s JOIN synthetic_trip_features f USING(trip_id)
JOIN synthetic_trip_outcomes o USING(trip_id) WHERE s.order_id='$orderId'
"@
Assert-Condition ($summary -like 'SIMULATED|*') 'Missing synthetic features or outcome.'
$accepted = Read-Database tracking_db @"
SELECT assignment_id, max(accepted_at) FILTER (WHERE milestone='PickupReached'),
       max(accepted_at) FILTER (WHERE milestone='DeliveryReached')
FROM trip_milestones WHERE order_id='$orderId' GROUP BY assignment_id
"@
$observed = Read-Database $orderDb @"
SELECT assignment_id, pickup_accepted_at, delivery_accepted_at FROM order_eta_history
WHERE order_id='$orderId' AND status='DELIVERED' AND observed_elapsed_seconds > 0
"@
Assert-Condition ($observed -eq $accepted -and $initialEstimate -eq (Read-InitialEstimate)) 'Estimate or accepted outcome changed during delivery and replay.'
Write-Host 'PASS: initial price and ETA survived replay and the accepted milestones match Tracking.'
$notices = Invoke-Api GET '/api/v1/inbox/notifications' 200
Assert-Condition ($notices.Count -eq 2 -and $notices[0].orderId -eq $orderId -and
    $notices[1].orderId -eq $orderId -and ($notices.type -join ',') -eq 'PARCEL_DELIVERED,PARCEL_PICKED_UP') 'Unexpected customer inbox.'
Write-Host "PASS: replay left two notices and one summary (source|metres|estimate seconds|actual seconds): $summary"
if ($CheckRoaming) {
    $final = Invoke-Api GET $mapPath 200
    Wait-For 'released driver to resume roaming' {
        (Read-Database tracking_db @"
SELECT count(DISTINCT (r.latitude, r.longitude)) >= 3
FROM driver_location_reports r JOIN trip_milestones m ON r.driver_id=m.driver_id
WHERE m.order_id='$orderId' AND m.milestone='DeliveryReached' AND r.recorded_at > m.reached_at
"@) -eq 't'
    } 150 | Out-Null
    $later = Invoke-Api GET $mapPath 200
    Assert-Condition ($later.trip.progress -eq 2 -and
        $later.trip.position.latitude -eq $final.trip.position.latitude -and
        $later.trip.position.longitude -eq $final.trip.position.longitude) 'Completed map followed the roaming driver.'
    Write-Host 'PASS: driver resumed roaming and the completed map stayed at delivery.'
}
if ($CheckRestart) {
    Read-Admin "$driverPath/trip" 204 | Out-Null
    Assert-Condition ($null -eq (Read-Admin $driverPath).assignment) 'Completed assignment still attached.'
    Write-Host 'PASS: completed customer route is absent from active admin trip.'
    Restart-Simulation
    Wait-For 'the completed map to survive another restart' {
        (Invoke-Api GET $mapPath 200).trip.progress -eq 2
    } 120 | Out-Null
    Assert-Condition ((Read-Database tracking_db "SELECT count(*) FROM trip_milestones WHERE order_id='$orderId'") -eq '2') 'Duplicate milestones after second restart.'
    Write-Host 'PASS: completed map restored after second restart.'
}
Write-Host 'Stage 5 trip checks passed.'
