# Only loaded by verify.ps1 inside a fresh disposable Compose project.
Add-Type -AssemblyName System.Net.Http
Wait-For '90 reporting drivers' {
    (Read-Database tracking_db 'SELECT count(distinct driver_id) FROM driver_location_reports') -eq '90'
} 120 | Out-Null

# Let offline locations expire naturally, keeping all other drivers moving.
Wait-For 'ten stale GPS positions' {
    (Read-Database $fleetDb "SELECT count(*) FROM driver_locations WHERE recorded_at < clock_timestamp() - interval '90 seconds'") -eq '10'
} 150 | Out-Null

$stale = @(Read-Database $fleetDb "SELECT driver_id FROM driver_locations WHERE recorded_at < clock_timestamp() - interval '90 seconds'")
Assert-Condition ($stale.Count -eq 10) 'Stale population changed.'
$osrm = docker compose -f (Join-Path $root 'compose.yaml') --profile routing ps -q osrm
Assert-Condition ($LASTEXITCODE -eq 0 -and [bool]$osrm) 'Start the routing profile OSRM service first.'
$since = [DateTime]::UtcNow.ToString('o')
$client = [System.Net.Http.HttpClient]::new()
try {
    $client.DefaultRequestHeaders.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $token)
    $body = @{ pickup = $pickup; delivery = $delivery } | ConvertTo-Json -Depth 5
    $timer = [Diagnostics.Stopwatch]::StartNew()
    # Dispatch all requests before waiting for any response.
    $tasks = foreach ($i in 1..10) {
        $client.PostAsync("$gateway/api/v1/orders", [System.Net.Http.StringContent]::new($body,[Text.Encoding]::UTF8,'application/json'))
    }
    $dispatchMs = $timer.ElapsedMilliseconds
    $ids = foreach ($task in $tasks) {
        $response = $task.GetAwaiter().GetResult()
        $order = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult() | ConvertFrom-Json
        Assert-Condition ([int]$response.StatusCode -eq 201 -and $order.status -eq 'PENDING') 'Expected 201 PENDING.'
        ([guid]$order.id).ToString()
    }
    $clientMs = $timer.ElapsedMilliseconds
} finally { $client.Dispose() }
Assert-Condition (($ids | Sort-Object -Unique).Count -eq 10) 'Duplicate orders.'
$sample = Invoke-Api GET "/api/v1/orders/$($ids[0])/driver-candidates" 200
Assert-Condition ($sample.candidateCount -ge 10) 'Insufficient nearby fleet.'
$span = Read-Database $orderDb 'SELECT round(1000*extract(epoch FROM max(created_at)-min(created_at))) FROM orders'
Write-Host "Creation span $span ms, responses $clientMs ms, candidates $($sample.candidateCount)"
Assert-Condition ($dispatchMs -le 2000 -and [int]$span -le 2000) 'Order creation exceeded two seconds.'
Wait-For 'ten simultaneous assignments' {
    (Read-Database $fleetDb "SELECT count(*) FROM assignments WHERE status='ACTIVE'") -eq '10'
} 60 | Out-Null
$rows = @(Read-Database $fleetDb @"
SELECT a.order_id,a.driver_id,a.id,extract(epoch FROM r.search_deadline_at-r.received_at),
       extract(epoch FROM a.assigned_at-r.received_at),a.assigned_at>=r.search_deadline_at
FROM assignments a JOIN order_assignment_requests r ON r.order_id=a.order_id AND r.assignment_id=a.id
"@)
$claims = @{}
foreach ($row in $rows) {
    $id,$driver,$assignment,$window,$elapsed,$onTime = $row.Split('|')
    Assert-Condition ($id -in $ids -and $driver -notin $stale -and $driver -notin $claims.Values) 'Invalid claim.'
    Assert-Condition ([double]$window -ge 5 -and [double]$window -le 15 -and $onTime -eq 't') 'Invalid search timing.'
    $claims.Add($id,$driver)
}
Assert-Condition ($claims.Count -eq 10) 'Missing independent searches.'
# order | driver | assignment | planned seconds | elapsed seconds | deadline met
$rows | Set-Content "$logDir/claims.txt"
$state = Join-Path $env:SIMULATION_STATE_DIR 'trips-v1.json'
Wait-For 'ten persisted trips' {
    (Test-Path $state) -and (Get-Content $state -Raw | ConvertFrom-Json).trips.Count -eq 10
} 30 | Out-Null
$rss = ($services.Values | ForEach-Object { $_.Refresh(); $_.WorkingSet64 } | Measure-Object -Sum).Sum / 1MB
# Freeze the pre-restart snapshot before comparing trip and event IDs.
Stop-App 'simulation-service'
$before = (Get-Content $state -Raw | ConvertFrom-Json).trips
Copy-Item "$logDir/simulation-service.log" "$logDir/simulation-before.log"
Start-App 'simulation-service' 18085 'trip-workers'
Wait-For 'Simulation recovery' { (Get-Content "$logDir/simulation-service.log" -Raw) -match 'Started SimulationServiceApplication' } 120 | Out-Null

$after = (Get-Content $state -Raw | ConvertFrom-Json).trips
$log = Get-Content "$logDir/simulation-service.log" -Raw
Assert-Condition ($before.Count -eq 10) 'A trip ended before restart.'
foreach ($trip in $before) {
    $saved = $after | Where-Object tripId -eq $trip.tripId
    Assert-Condition ($log.Contains("Resumed assignment $($trip.event.assignmentId) ") -and
        $saved.pickupId -eq $trip.pickupId -and $saved.deliveryId -eq $trip.deliveryId -and
        $saved.progress -ge $trip.progress) 'Lost checkpoint or milestone identity.'
}
Write-Host 'PASS: ten distinct, timely, fresh claims and ten resumed trips.'
Wait-For 'ten delivered orders' {
    (Read-Database $orderDb "SELECT count(*) FROM orders WHERE status='DELIVERED'") -eq '10'
} 240 | Out-Null
Wait-For 'ten completed assignments' {
    (Read-Database $fleetDb "SELECT count(*) FROM assignments WHERE status='COMPLETED'") -eq '10'
} 60 | Out-Null
$notices = Wait-For '20 inbox notifications' {
    $items = Invoke-Api GET '/api/v1/inbox/notifications' 200
    if ($items.Count -ge 20) { $items }
}
foreach ($id in $ids) {
    $types = @($notices | Where-Object orderId -eq $id | Select-Object -ExpandProperty type | Sort-Object)
    Assert-Condition (($types -join ',') -eq 'PARCEL_DELIVERED,PARCEL_PICKED_UP') "Incorrect inbox for $id"
    $view = Invoke-Api GET "/api/v1/tracking/$id" 200
    Assert-Condition ($view.order.status -eq 'DELIVERED' -and $view.trip.progress -eq 2) "Incomplete map for $id"
}
$counts = Read-Database tracking_db @"
SELECT count(*),count(distinct s.order_id), (SELECT count(*) FROM trip_milestones)
FROM synthetic_trip_summaries s JOIN synthetic_trip_features f USING(trip_id)
JOIN synthetic_trip_outcomes o USING(trip_id) WHERE s.data_source='SIMULATED'
"@
Assert-Condition ($counts -eq '10|10|20') "Unexpected summaries or milestones: $counts"
Write-Host "PASS: ten deliveries, 20 notifications and ten summaries in $($timer.Elapsed.TotalSeconds)s. JVM working sets $rss MiB."
$lag = Invoke-Compose -Arguments @('exec','-T','kafka','/opt/kafka/bin/kafka-consumer-groups.sh',
    '--bootstrap-server','kafka:19092','--describe','--all-groups')
$lag | Set-Content "$logDir/lag.txt"
$routes = @(docker logs --since $since $osrm | Select-String '/route/v1/')
Assert-Condition ($LASTEXITCODE -eq 0 -and $routes.Count -gt 0) 'No OSRM route evidence.'
$partitions = @($lag | Where-Object { $_ -match '^\S+\s+\S+\s+\d+\s+\d+\s+\d+\s+\d+' })
Assert-Condition ($partitions.Count -gt 0) 'No numeric Kafka lag readings.'
$lagTotal = ($partitions | ForEach-Object { [long](($_ -split '\s+')[5]) } | Measure-Object -Sum).Sum
[ordered]@{
    dispatchMs = $dispatchMs
    responseMs = $clientMs
    creationSpanMs = [int]$span
    candidates = $sample.candidateCount
    jvmWorkingSetMiB = [math]::Round($rss,1)
    osrmRouteRequests = $routes.Count
    kafkaPartitionReadings = $partitions.Count
    kafkaLag = $lagTotal
    sampleSeconds = [math]::Round($timer.Elapsed.TotalSeconds,1)
} | ConvertTo-Json | Tee-Object -FilePath "$logDir/burst-results.json" | Write-Host
