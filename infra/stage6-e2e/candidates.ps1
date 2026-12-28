# Called by stage4-e2e/verify.ps1 with assignment consumers paused in an isolated stack.
function Assert-CandidateStatus([int] $Expected) {
    try {
        $status = (Invoke-WebRequest -UseBasicParsing -Uri "$gateway$candidatePath" -Headers @{
            Authorization = "Bearer $token"
        } -TimeoutSec 10).StatusCode
    } catch {
        $status = [int]$_.Exception.Response.StatusCode
    }
    Assert-Condition ($status -eq $Expected) "Expected $Expected for $candidatePath, got $status."
}

$orderId = New-PendingOrder
$candidatePath = "/api/v1/orders/$orderId/driver-candidates"
$ownerToken = $token
$token = $null
Assert-CandidateStatus 401
$other = @{ email = "other-$runId@example.test"; password = "Test-order-$(New-Guid)!" }
Invoke-Api POST '/api/v1/auth/register' 201 ($other + @{ fullName = "Fleet Test Customer" }) | Out-Null
$token = (Invoke-Api POST '/api/v1/auth/login' 200 $other).accessToken
Assert-CandidateStatus 404
Read-Database auth_db "UPDATE users SET role='DISPATCHER' WHERE email='$($other.email)';" | Out-Null
$token = (Invoke-Api POST '/api/v1/auth/login' 200 $other).accessToken
Assert-CandidateStatus 403
$token = $ownerToken
Assert-Condition ((Invoke-Api GET $candidatePath 200).candidateCount -eq 0) 'Unavailable driver leaked.'
Enable-Driver SIM-NYC-001
Enable-Driver SIM-NYC-002
Stop-App 'fleet-assignment-service'
Read-Database $fleetDb @"
UPDATE drivers SET available=TRUE WHERE id IN
(SELECT driver_id FROM vehicles WHERE registration_code='SIM-NYC-003');
UPDATE driver_locations SET latitude=40.85 WHERE driver_id IN
(SELECT driver_id FROM vehicles WHERE registration_code='SIM-NYC-003');
"@ | Out-Null
Start-App 'fleet-assignment-service' 18082 $fleetProfiles
Wait-For 'Fleet to index all existing driver positions' {
    (Test-Http 'http://127.0.0.1:18082/actuator/health') -and
        (Read-Database $fleetDb 'SELECT count(h3_cell) FROM driver_locations;') -eq '100'
} 120 | Out-Null
Read-Database $fleetDb 'UPDATE driver_locations SET recorded_at=clock_timestamp();' | Out-Null
$found = Invoke-Api GET $candidatePath 200
Assert-Condition ($found.candidateCount -eq 2 -and $found.status -eq 'SEARCHING') 'Missing candidates.'
$first = $found.candidates[0]
Assert-Condition (($first.PSObject.Properties.Name | Sort-Object) -join ',' -eq 'latitude,longitude,markerId') 'Unexpected marker fields.'
Assert-Condition ($first.latitude -eq 40.753 -and $first.longitude -eq -73.984) 'Expected rounded coordinates.'
Assert-Condition ((Invoke-Api GET $candidatePath 200).candidates[0].markerId -eq $first.markerId) 'Marker changed on refresh.'
$second = New-PendingOrder
$markers = (Invoke-Api GET "/api/v1/orders/$second/driver-candidates" 200).candidates
Assert-Condition ($markers.markerId -notcontains $first.markerId) 'Marker reused across orders.'
Read-Database $fleetDb @"
UPDATE drivers SET break_until=now()+interval '1 minute' WHERE id IN
(SELECT driver_id FROM vehicles WHERE registration_code='SIM-NYC-001');
UPDATE driver_locations SET recorded_at=now()-interval '91 seconds' WHERE driver_id IN
(SELECT driver_id FROM vehicles WHERE registration_code='SIM-NYC-002');
"@ | Out-Null
Assert-Condition ((Invoke-Api GET $candidatePath 200).candidateCount -eq 0) 'Break or stale driver leaked.'
Invoke-Api POST "/api/v1/orders/$orderId/cancel" 200 | Out-Null
Assert-CandidateStatus 409
$candidatePath = "/api/v1/orders/$second/driver-candidates"
Enable-Driver SIM-NYC-002
Read-Database $fleetDb @"
INSERT INTO assignments(id, order_id, driver_id, distance_km, driver_start_latitude, driver_start_longitude)
SELECT gen_random_uuid(), '$second', driver_id, 0, 40.7527, -73.9842 FROM vehicles WHERE registration_code='SIM-NYC-002';
"@ | Out-Null
Assert-CandidateStatus 409
Stop-App 'order-service'
Assert-CandidateStatus 503
Write-Host 'PASS: customer discovery, ownership, marker privacy, GPS, breaks, cancellation, assignment lag and Order outage.'
