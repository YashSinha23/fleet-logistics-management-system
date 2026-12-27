# Run through verify.ps1 -CheckSearch with real Kafka, database clocks and assignment workers.
function Wait-SearchDeadline([string] $Id) {
    Wait-For 'Fleet to persist the search deadline' {
        Read-Database $fleetDb "SELECT search_deadline_at FROM order_assignment_requests WHERE order_id='$Id';"
    }
}

Enable-Driver SIM-NYC-001
$cancelled = New-PendingOrder
Wait-SearchDeadline $cancelled | Out-Null
$visible = Invoke-Api GET "/api/v1/orders/$cancelled/driver-candidates" 200
Assert-Condition ($visible.candidateCount -eq 1) 'Expected a visible driver during search.'
Invoke-Api POST "/api/v1/orders/$cancelled/cancel" 200 | Out-Null
Wait-For 'Fleet cancellation marker' {
    (Read-Database $fleetDb "SELECT count(*) FROM cancelled_orders WHERE order_id='$cancelled';") -eq '1'
} | Out-Null

# Change the only eligible driver during the window, before the first claim.
$moving = New-PendingOrder
Wait-SearchDeadline $moving | Out-Null
Read-Database $fleetDb 'UPDATE drivers SET available=false;' | Out-Null
Enable-Driver SIM-NYC-002
Wait-For 'assignment after eligibility changed' {
    (Invoke-Api GET "/api/v1/orders/$moving" 200).status -eq 'ASSIGNED'
} | Out-Null
$winner = Read-Database $fleetDb "SELECT registration_code FROM assignments JOIN vehicles USING(driver_id) WHERE order_id='$moving';"
Assert-Condition ($winner -eq 'SIM-NYC-002') 'Fleet used a driver from the old snapshot.'

Enable-Driver SIM-NYC-001
$one = New-PendingOrder
$two = New-PendingOrder
$deadline = Wait-SearchDeadline $one
Wait-SearchDeadline $two | Out-Null
Assert-Condition ((Read-Database $fleetDb "SELECT count(*) FROM assignments WHERE order_id IN ('$one','$two');") -eq '0') 'Premature reservation.'
Stop-App 'fleet-assignment-service'
Start-App 'fleet-assignment-service' 18082 $fleetProfiles
Wait-For 'one claim and one deferred order after restart' {
    (Read-Database $fleetDb @"
SELECT count(*) FROM order_assignment_requests WHERE order_id IN ('$one','$two')
AND (assignment_id IS NOT NULL OR next_attempt_at > search_deadline_at);
"@) -eq '2'
} 120 | Out-Null
Assert-Condition ((Wait-SearchDeadline $one) -eq $deadline) 'Restart changed the deadline.'
Assert-Condition ((Read-Database $fleetDb "SELECT count(*) FROM assignments WHERE order_id IN ('$one','$two');") -eq '1') 'Expected exactly one winner.'
Assert-Condition ((Read-Database $fleetDb "SELECT count(*) FROM assignments WHERE order_id='$cancelled';") -eq '0') 'Cancelled search claimed a driver.'
$invalid = Read-Database $fleetDb @"
SELECT count(*) FROM order_assignment_requests r LEFT JOIN assignments a ON a.id=r.assignment_id
WHERE search_deadline_at IS NULL OR extract(epoch FROM search_deadline_at-received_at) NOT BETWEEN 5 AND 15
OR a.assigned_at < search_deadline_at;
"@
Assert-Condition ($invalid -eq '0') 'Invalid deadline or early assignment.'
Read-Database $fleetDb @"
SELECT round(extract(epoch FROM search_deadline_at-received_at), 2) AS window_seconds,
round(extract(epoch FROM a.assigned_at-received_at), 2) AS claim_seconds
FROM order_assignment_requests r LEFT JOIN assignments a ON a.id=r.assignment_id ORDER BY received_at;
"@ | Write-Host
Write-Host 'PASS: search visibility, cancellation, eligibility change, deadline, restart and competing orders.'
