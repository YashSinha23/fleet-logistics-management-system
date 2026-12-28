# Called only inside verify.ps1's isolated project and cleanup scope.
Invoke-Compose -Arguments @('up', '-d', '--wait', '--wait-timeout', '120', 'postgres') | Out-Null
$admin = @{ email = "admin-$runId@example.test"; password = [guid]::NewGuid().ToString('N') }
$issuer = '--auth.jwt.issuer=http://localhost:18081'
$oldEmail = $env:LOCAL_ADMIN_EMAIL
$oldPassword = $env:LOCAL_ADMIN_PASSWORD
try {
    $env:LOCAL_ADMIN_EMAIL = $admin.email
    $env:LOCAL_ADMIN_PASSWORD = $admin.password
    Start-App 'auth-service' 18081 'e2e,local-admin' @($issuer)
} finally {
    $env:LOCAL_ADMIN_EMAIL = $oldEmail
    $env:LOCAL_ADMIN_PASSWORD = $oldPassword
}
Start-App 'fleet-assignment-service' 18082
Start-App 'api-gateway' 18090
Wait-For 'local admin creation and service readiness' {
    (Test-Http "$gateway/.well-known/jwks.json") -and (Test-Http 'http://127.0.0.1:18082/actuator/health') -and
        (Read-Database auth_db "SELECT count(*) FROM users WHERE role='ADMIN'") -eq '1'
} 120 | Out-Null

function Assert-AdminAccess([string]$Bearer, [int]$Expected, [string]$Method = 'GET') {
    foreach ($base in @($gateway, 'http://127.0.0.1:18082')) {
        foreach ($path in @('/api/v1/admin/fleet/access', '/api/v1/admin/fleet')) {
            Assert-AdminResponse "$base$path" $Bearer $Expected $Method
        }
        $unknown = "$base/api/v1/admin/fleet/drivers/00000000-0000-0000-0000-000000000001"
        $status = if ($Expected -eq 200) { 404 } else { $Expected }
        Assert-AdminResponse $unknown $Bearer $status $Method
        Assert-AdminResponse "$unknown/trip" $Bearer $status $Method
    }
}

function Assert-AdminResponse([string]$Uri, [string]$Bearer, [int]$Expected, [string]$Method = 'GET') {
    $headers = @{}
    if ($Bearer) { $headers.Authorization = "Bearer $Bearer" }
    try {
        $response = Invoke-WebRequest $Uri -UseBasicParsing -Method $Method -Headers $headers
        $code = $response.StatusCode
    } catch {
        if ($null -eq $_.Exception.Response) { throw }
        $code = [int]$_.Exception.Response.StatusCode
    }
    Assert-Condition ($code -eq $Expected) "$Uri expected $Expected, got $code"
    if ($Expected -eq 200 -and $Uri.EndsWith('/access')) {
        Assert-Condition (($response.Content | ConvertFrom-Json).allowed -eq $true) 'Missing admin access confirmation.'
    }
    if ($Expected -eq 200 -and $Uri.EndsWith('/fleet')) {
        Assert-Condition (($response.Headers['Cache-Control'] -join ',') -match 'no-store') 'Snapshot must not be cached.'
        Assert-Condition (($response.Content | ConvertFrom-Json).totalDrivers -eq 0) 'Expected empty fleet.'
    }
}

$token = $null
Assert-AdminAccess '' 401
Assert-AdminAccess 'invalid-token' 401
$user = @{ email = "customer-$runId@example.test"; password = [guid]::NewGuid().ToString('N') }
$registration = Invoke-Api POST '/api/v1/auth/register' 201 ($user + @{ fullName = "Fleet Test Customer" })
Assert-Condition ($registration.role -eq 'CUSTOMER') 'Public registration must create a customer.'
Assert-AdminAccess (Invoke-Api POST '/api/v1/auth/login' 200 $user).accessToken 403
Read-Database auth_db "UPDATE users SET role='DISPATCHER' WHERE email='$($user.email)'" | Out-Null
Assert-AdminAccess (Invoke-Api POST '/api/v1/auth/login' 200 $user).accessToken 403
$adminToken = (Invoke-Api POST '/api/v1/auth/login' 200 $admin).accessToken
Assert-AdminAccess $adminToken 200
Assert-AdminAccess $adminToken 403 POST
Write-Host 'PASS: Gateway and Fleet denied anonymous, invalid, customer, dispatcher and admin write requests. Admin GET succeeded.'

Stop-App 'auth-service'
Start-App 'auth-service' 18081 'e2e' @($issuer)
Wait-For 'normal Auth restart' { Test-Http "$gateway/.well-known/jwks.json" } 90 | Out-Null
Assert-AdminAccess (Invoke-Api POST '/api/v1/auth/login' 200 $admin).accessToken 200
Write-Host 'PASS: provisioned admin can sign in after removing the bootstrap profile.'


# Fixed cases in the disposable Fleet database keep GPS assertions independent of OSRM timing.
Read-Database $fleetDb @"
INSERT INTO drivers(id, display_name, simulated, available, break_until)
SELECT gen_random_uuid(), 'Driver ' || n, true, true,
       CASE WHEN n=5 THEN now()+interval '10 minutes' ELSE '-infinity'::timestamptz END
FROM generate_series(1,100) n;
INSERT INTO driver_locations(driver_id, latitude, longitude, recorded_at, idle_activity)
SELECT id, CASE WHEN display_name='Driver 1' THEN 40.75 ELSE 40.71 + (n % 20) * 0.007 END,
       -74.01 + (n % 5) * 0.006 + (n / 5) * 0.003, now() + CASE display_name
    WHEN 'Driver 1' THEN interval '-45 seconds'
    WHEN 'Driver 3' THEN interval '10 minutes'
    WHEN 'Driver 6' THEN interval '-5 minutes'
    ELSE interval '0 seconds' END,
    CASE WHEN display_name='Driver 4' THEN NULL ELSE 'WAITING' END
FROM (SELECT id, display_name, split_part(display_name, ' ', 2)::integer AS n FROM drivers) fixture
WHERE display_name <> 'Driver 2';
INSERT INTO assignments(id, order_id, driver_id, distance_km, driver_start_latitude, driver_start_longitude,
                        assigned_at, pickup_accepted_at)
SELECT gen_random_uuid(), gen_random_uuid(), id, 1, 40.75, -73.98,
       now()-interval '2 minutes', now()-interval '1 minute'
FROM drivers WHERE display_name='Driver 1';
"@ | Out-Null
$token = (Invoke-Api POST '/api/v1/auth/login' 200 $admin).accessToken
$snapshot = Invoke-Api GET '/api/v1/admin/fleet' 200
Assert-Condition ($snapshot.totalDrivers -eq 100 -and ($snapshot.drivers.driverId | Sort-Object -Unique).Count -eq 100) 'Missing drivers.'
Assert-Condition ($snapshot.byGpsHealth.FRESH -eq 96 -and $snapshot.byGpsHealth.STALE -eq 2 -and
    $snapshot.byGpsHealth.NO_POSITION -eq 2) 'Incorrect GPS counts.'
Assert-Condition ($snapshot.byActivity.WAITING -eq 96 -and $snapshot.byActivity.DELIVERING -eq 1 -and
    $snapshot.byActivity.UNKNOWN -eq 2 -and $snapshot.byActivity.ON_BREAK -eq 1) 'Incorrect activity totals.'
$delivery = $snapshot.drivers | Where-Object displayName -eq 'Driver 1'
$unknown = $snapshot.drivers | Where-Object displayName -eq 'Driver 4'
Assert-Condition ($delivery.activity -eq 'DELIVERING' -and $delivery.gpsHealth -eq 'STALE' -and
    $delivery.position.latitude -eq 40.75) 'Lost last-known delivery position.'
Assert-Condition ($unknown.activity -eq 'UNKNOWN' -and $unknown.gpsHealth -eq 'FRESH') 'Unknown activity hid valid GPS.'
Assert-Condition (@($snapshot.drivers | Where-Object { $null -eq $_.position }).Count -eq 2) 'Missing or future GPS exposed.'
$idlePath = "/api/v1/admin/fleet/drivers/$($unknown.driverId)"
$details = Invoke-Api GET $idlePath 200
Assert-Condition ($details.driver.driverId -eq $unknown.driverId -and $details.available -and
    $null -eq $details.assignment -and $null -eq $details.registrationCode) 'Idle driver details missing.'
Assert-AdminResponse "$gateway$idlePath/trip" $token 204
Write-Host 'PASS: missing drivers returned 404. Idle driver returned details and 204 for active trip.'
Write-Host 'PASS: 100 drivers, 96 fresh, 2 stale, 2 without usable positions. Activity and GPS remain independent.'

# Opt in after building the frontend. Keep generated test credentials off the command line.
if ($env:FLEET_E2E_ADMIN_UI -eq '1') {
    $admin | ConvertTo-Json -Compress | node (Join-Path $root 'frontend/scripts/admin-live.mjs')
    Assert-Condition ($LASTEXITCODE -eq 0) 'Live admin UI check failed.'
}
