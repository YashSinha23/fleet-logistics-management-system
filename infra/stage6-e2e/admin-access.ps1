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
        $headers = @{}
        if ($Bearer) { $headers.Authorization = "Bearer $Bearer" }
        try {
            $response = Invoke-WebRequest "$base/api/v1/admin/fleet/access" -UseBasicParsing -Method $Method -Headers $headers
            $code = $response.StatusCode
        } catch {
            $code = [int]$_.Exception.Response.StatusCode
        }
        Assert-Condition ($code -eq $Expected) "$base expected $Expected, got $code"
        if ($Expected -eq 200) {
            Assert-Condition (($response.Content | ConvertFrom-Json).allowed -eq $true) 'Missing admin access confirmation.'
        }
    }
}

$token = $null
Assert-AdminAccess '' 401
Assert-AdminAccess 'invalid-token' 401
$user = @{ email = "customer-$runId@example.test"; password = [guid]::NewGuid().ToString('N') }
$registration = Invoke-Api POST '/api/v1/auth/register' 201 $user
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
