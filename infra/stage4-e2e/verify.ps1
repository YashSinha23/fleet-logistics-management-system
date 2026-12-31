param([string] $JavaExe, [switch] $Stage5, [switch] $CheckRoaming, [switch] $CheckBehaviour, [switch] $CheckGps, [switch] $CheckCandidates, [switch] $CheckSearch, [switch] $CheckRestart, [switch] $CheckBurst, [switch] $CheckAdmin)
if ($CheckBurst) {
    if ($CheckRestart -or $CheckGps -or $CheckRoaming -or $CheckBehaviour) { throw 'Run -CheckBurst separately.' }
    $Stage5 = $true
}
if ($CheckRestart) {
    if ($CheckGps -or $CheckRoaming -or $CheckBehaviour) { throw 'Run -CheckRestart separately.' }
    $Stage5 = $true
}
if ($CheckGps -and ($CheckRoaming -or $CheckBehaviour)) { throw 'Run the GPS outage scenario separately.' }
if ($CheckGps) { $Stage5 = $true }
if ($CheckBehaviour) { $CheckRoaming = $true }
if ($CheckRoaming) { $Stage5 = $true }

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$runId = [guid]::NewGuid().ToString('N').Substring(0, 10)
if ($CheckAdmin -and ($Stage5 -or $CheckCandidates -or $CheckSearch)) { throw 'Run -CheckAdmin separately.' }
$stage = if ($CheckAdmin) { "stage6a" } elseif ($Stage5) { "stage5" } else { "stage4" }
$project = "fleet-$stage-$runId"
$logDir = Join-Path $root "target/$stage-e2e/$runId"
$services = @{}
$gateway = 'http://127.0.0.1:18090'
$fleetDb = 'fleet_assignment_db'
$orderDb = 'order_db'
$ordersTopic = 'orders.events.v1'
$fleetTopic = 'fleet.events.v1'
$fleetDlt = "$ordersTopic.fleet-assignment.dlt"
$orderDlt = "$fleetTopic.order-assignment.dlt"
$fleetProfiles = 'fleet-order-consumer,fleet-pending-order-retry'
$pickup = @{ address = 'Grand Central Terminal'; latitude = 40.7527; longitude = -73.9842 }
$delivery = @{ address = 'Empire State Building'; latitude = 40.7484; longitude = -73.9857 }
if (-not $JavaExe) {
    $JavaExe = (Get-Command java -CommandType Application -TotalCount 1).Source
}
$JavaExe = (Resolve-Path -LiteralPath $JavaExe).Path

$version = ([xml](Get-Content (Join-Path $root 'pom.xml') -Raw)).project.version
$mainClasses = @{
    'auth-service' = 'com/logisticfleet/authservice/AuthServiceApplication'
    'order-service' = 'com/logisticfleet/orderservice/OrderServiceApplication'
    'fleet-assignment-service' = 'com/logisticfleet/fleetassignmentservice/FleetAssignmentServiceApplication'
    'api-gateway' = 'com/logisticfleet/gateway/ApiGatewayApplication'
}
if ($Stage5) {
    $mainClasses['tracking-service'] = 'com/logisticfleet/trackingservice/TrackingServiceApplication'
    $mainClasses['simulation-service'] = 'com/logisticfleet/simulationservice/SimulationServiceApplication'
}
if ($PSVersionTable.PSEdition -eq 'Desktop') {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
}
if ($CheckAdmin) { $mainClasses.Remove('order-service') }
foreach ($name in $mainClasses.Keys) {
    $jar = Join-Path $root "services/$name/target/$name-$version.jar"
    if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) {
        throw "Missing $jar. Run Maven clean verify first."
    }
    $archive = [System.IO.Compression.ZipFile]::OpenRead($jar)
    try {
        if (-not $archive.GetEntry("BOOT-INF/classes/$($mainClasses[$name]).class")) {
            throw "$jar is missing its Spring Boot application class. Run Maven clean verify from the project root."
        }
    } finally {
        $archive.Dispose()
    }
}
$privateKey = Join-Path $root 'infra/keys/auth-private.pem'
$publicKey = Join-Path $root 'infra/keys/auth-public.pem'
if (-not (Test-Path -LiteralPath $privateKey -PathType Leaf) -or
    -not (Test-Path -LiteralPath $publicKey -PathType Leaf)) {
    throw 'Place the local Auth key pair under infra/keys before running the Kafka flow.'
}
New-Item -ItemType Directory -Path $logDir -Force | Out-Null
$emptyEnv = Join-Path $logDir 'compose.env'
New-Item -ItemType File -Path $emptyEnv | Out-Null
$compose = @('compose', '-p', $project, '--env-file', $emptyEnv,
    '-f', (Join-Path $root 'compose.yaml'), '-f', (Join-Path $PSScriptRoot 'compose.yaml'), '--profile', 'kafka')

function Assert-Condition([bool] $Passed, [string] $Message) {
    if (-not $Passed) { throw $Message }
}

function Invoke-Compose([string[]] $Arguments, [string[]] $InputLines) {
    # Docker uses stderr for progress even when a command succeeds.
    $ErrorActionPreference = 'Continue'
    if ($InputLines) {
        $output = @($InputLines | & docker @compose @Arguments 2>&1)
    } else {
        $output = @(& docker @compose @Arguments 2>&1)
    }
    $exitCode = $LASTEXITCODE
    $lines = @($output | ForEach-Object { $_.ToString() })
    if ($exitCode -ne 0) {
        throw "Docker Compose $($Arguments[0]) failed ($exitCode). $($lines -join ' ')"
    }
    return $lines
}

function Read-Database([string] $Database, [string] $Sql) {
    Invoke-Compose -Arguments @('exec', '-T', 'postgres', 'psql', '-qXAt',
        '-v', 'ON_ERROR_STOP=1', '-U', 'fleet_admin', '-d', $Database, '-c', $Sql)
}

function Start-App([string] $Name, [int] $Port, [string] $Profiles = 'e2e', [string[]] $Options = @()) {
    $jar = Join-Path $root "services/$Name/target/$Name-$version.jar"
    $processOptions = @{
        FilePath = $JavaExe
        ArgumentList = @('-Duser.timezone=UTC', '-jar', ('"' + $jar + '"'),
            '--server.address=127.0.0.1', "--server.port=$Port", "--spring.profiles.active=$Profiles",
            '--spring.config.location=classpath:/') + $Options
        WorkingDirectory = $root
        RedirectStandardOutput = Join-Path $logDir "$Name.log"
        RedirectStandardError = Join-Path $logDir "$Name-stderr.log"
        PassThru = $true
    }
    if ($Stage5) {
        $processOptions.ArgumentList = @('-Xmx320m', '-XX:ActiveProcessorCount=3') + $processOptions.ArgumentList
    }
    if ($env:OS -eq 'Windows_NT') { $processOptions.WindowStyle = 'Hidden' }
    $services[$Name] = Start-Process @processOptions
}

function Stop-App([string] $Name) {
    $app = $services[$Name]
    if (-not $app.HasExited) {
        Stop-Process -InputObject $app -ErrorAction SilentlyContinue
        if (-not $app.WaitForExit(10000)) { throw "Could not stop $Name." }
    }
    $app.Dispose()
    $services.Remove($Name)
}

function Wait-For([string] $Description, [scriptblock] $Check, [int] $Seconds = 60) {
    $timeout = [System.Diagnostics.Stopwatch]::StartNew()
    do {
        foreach ($appName in $services.Keys) {
            if ($services[$appName].HasExited) { throw "$appName exited. See $logDir." }
        }
        $result = & $Check
        if ($result) { return $result }
        Start-Sleep -Milliseconds 800
    } while ($timeout.Elapsed.TotalSeconds -lt $Seconds)
    throw "Timed out waiting for $Description. See $logDir."
}

function Invoke-Api([string] $Method, [string] $Path, [int] $ExpectedStatus, $Body) {
    $request = @{
        Method = $Method
        Uri = "$gateway$Path"
        UseBasicParsing = $true
        TimeoutSec = 10
    }
    if ($token) { $request.Headers = @{ Authorization = "Bearer $token" } }
    if ($null -ne $Body) {
        $request.ContentType = 'application/json'
        $request.Body = ConvertTo-Json -InputObject $Body -Depth 6 -Compress
    }
    $response = Invoke-WebRequest @request
    Assert-Condition ($response.StatusCode -eq $ExpectedStatus) "$Method $Path did not return $ExpectedStatus."
    $response.Content | ConvertFrom-Json
}

function Test-Http([string] $Uri) {
    try {
        $response = Invoke-WebRequest -Uri $Uri -UseBasicParsing -TimeoutSec 3
        return $response.StatusCode -eq 200
    } catch {
        return $false
    }
}

function New-PendingOrder {
    $order = Invoke-Api 'POST' '/api/v1/orders' 201 @{ pickup = $pickup; delivery = $delivery }
    Assert-Condition ($order.status -eq 'PENDING') 'A new order did not return PENDING.'
    $id = ([guid]$order.id).ToString()
    $saved = Read-Database $orderDb "SELECT count(*) FROM order_eta_history WHERE order_id='$id' AND drive_seconds > 0 AND observed_elapsed_seconds IS NULL"
    Assert-Condition ($saved -eq '1') 'Missing initial estimate or premature outcome.'
    return $id
}

function Enable-Driver([ValidateSet('SIM-NYC-001', 'SIM-NYC-002')] [string] $Registration) {
    $enabled = Read-Database $fleetDb @"
WITH refreshed AS (
    UPDATE driver_locations
    SET h3_cell=NULL, latitude=40.7527, longitude=-73.9842, recorded_at=clock_timestamp()
    WHERE driver_id=(SELECT driver_id FROM vehicles WHERE registration_code='$Registration')
    RETURNING driver_id
)
UPDATE drivers SET available=TRUE WHERE id IN (SELECT driver_id FROM refreshed) RETURNING id;
"@
    Assert-Condition ([bool]$enabled) "Could not refresh demo driver $Registration."
}

function Publish-Events([string] $Topic, [string] $Key, [string[]] $Payloads) {
    $arguments = @('exec', '-T', 'kafka', '/opt/kafka/bin/kafka-console-producer.sh',
        '--bootstrap-server', 'kafka:19092', '--topic', $Topic,
        '--property', 'parse.key=true', '--property', 'key.separator=|',
        '--producer-property', 'max.in.flight.requests.per.connection=1')
    Invoke-Compose -Arguments $arguments -InputLines @($Payloads | ForEach-Object { "$Key|$_" }) | Out-Null
}

function Assert-DeadLetter([string] $Topic, [string] $Source, [string] $Key, [string] $Payload, [int] $RecordCount) {
    $separator = "===stage4-$runId==="
    $output = Invoke-Compose -Arguments @('exec', '-T', 'kafka', '/opt/kafka/bin/kafka-console-consumer.sh',
        '--bootstrap-server', 'kafka:19092', '--topic', $Topic, '--from-beginning',
        '--max-messages', "$RecordCount", '--timeout-ms', '25000', '--property', 'print.key=true',
        '--property', 'print.headers=true', '--property', "line.separator=$separator")
    $suffix = @('', $Key, $Payload) -join [char]9
    $records = @(($output -join [Environment]::NewLine) -split [regex]::Escape($separator) |
        Where-Object { $_.EndsWith($suffix) })
    Assert-Condition ($records.Count -eq 1) "Expected one matching record in $Topic."
    $hasHeaders = $records[0].Contains("kafka_dlt-original-topic:$Source") -and
        $records[0].Contains('kafka_dlt-exception-cause-fqcn:tools.jackson.core.exc.StreamReadException')
    Assert-Condition $hasHeaders "Missing source or malformed JSON exception header in $Topic."
}

function Read-Outbox([string] $Database, [string] $Table, [string] $OrderId, [string] $EventType, [bool] $Published) {
    $publishedCheck = if ($Published) { 'IS NOT NULL' } else { 'IS NULL' }
    $rows = @(Read-Database $Database "SELECT payload::text FROM $Table WHERE order_id='$OrderId' AND payload->>'eventType'='$EventType' AND published_at $publishedCheck;")
    Assert-Condition ($rows.Count -le 1) "Found multiple $EventType records for $OrderId."
    if ($rows.Count -eq 1) { return $rows[0] }
}

function Assert-Assignment([string] $OrderId, [string] $FleetPayload, [string] $Status = 'ACTIVE') {
    $event = $FleetPayload | ConvertFrom-Json
    $assignment = Read-Database $fleetDb "SELECT id || '|' || status FROM assignments WHERE order_id='$OrderId';"
    $singleClaim = ($assignment -is [string]) -and ($assignment -eq "$($event.assignmentId)|$Status")
    Assert-Condition $singleClaim "Expected exactly one $Status Fleet claim for $OrderId."
    $received = Read-Database $orderDb "SELECT event_id FROM processed_driver_assigned_events WHERE order_id='$OrderId';"
    $singleReceipt = ($received -is [string]) -and ($received -eq $event.eventId)
    Assert-Condition $singleReceipt "Expected exactly one matching Order receipt for $OrderId."
}

$testEnv = @{
    POSTGRES_ADMIN_PASSWORD = "stage4-admin-$runId"
    AUTH_DB_PASSWORD = "stage4-auth-$runId"
    ORDER_DB_PASSWORD = "stage4-order-$runId"
    FLEET_DB_PASSWORD = "stage4-fleet-$runId"
    TRACKING_DB_PASSWORD = "stage4-tracking-$runId"
    AUTH_DB_URL = 'jdbc:postgresql://127.0.0.1:15433/auth_db'
    ORDER_DB_URL = 'jdbc:postgresql://127.0.0.1:15433/order_db'
    FLEET_DB_URL = 'jdbc:postgresql://127.0.0.1:15433/fleet_assignment_db'
    AUTH_DB_USER = 'auth_app'
    ORDER_DB_USER = 'order_app'
    FLEET_DB_USER = 'fleet_app'
    AUTH_JWT_PRIVATE_KEY_PATH = $privateKey
    AUTH_JWT_PUBLIC_KEY_PATH = $publicKey
    AUTH_JWT_ISSUER = 'http://localhost:18081'
    AUTH_SERVICE_URL = 'http://127.0.0.1:18081'
    ORDER_SERVICE_URL = 'http://127.0.0.1:18080'
    KAFKA_BOOTSTRAP_SERVERS = if ($env:FLEET_E2E_KAFKA_PORT) { "localhost:$env:FLEET_E2E_KAFKA_PORT" } else { 'localhost:19093' }
}
if ($Stage5) {
    $testEnv += @{
        TRACKING_DB_URL = 'jdbc:postgresql://127.0.0.1:15433/tracking_db'
        TRACKING_DB_USER = 'tracking_app'
        TRACKING_SERVICE_KEY = [guid]::NewGuid().ToString('N')
        SIMULATION_STATE_DIR = Join-Path $logDir 'simulation-state'
        SIMULATION_CATALOG_KEY = [guid]::NewGuid().ToString('N')
        FLEET_SERVICE_URL = 'http://127.0.0.1:18082'
        TRACKING_SERVICE_URL = 'http://127.0.0.1:18084'
        SIMULATION_SERVICE_URL = 'http://127.0.0.1:18085'
    }
    $fleetProfiles += ',fleet-demo,fleet-outbox-publisher,trip-workers'
}
if ($CheckSearch) {
    if ($Stage5 -or $CheckCandidates) { throw 'Run -CheckSearch separately.' }
    $fleetProfiles += ',fleet-outbox-publisher'
    $testEnv.FLEET_SERVICE_URL = 'http://127.0.0.1:18082'
}
if ($CheckCandidates) {
    if ($Stage5) { throw 'Run -CheckCandidates separately.' }
    $fleetProfiles = 'e2e'
    $testEnv.FLEET_SERVICE_URL = 'http://127.0.0.1:18082'
}
$orderProfiles = 'order-outbox-publisher,order-assignment-consumer,kafka-topics'
if ($Stage5) { $orderProfiles += ',trip-workers' }
if ($CheckBehaviour) { $testEnv.SIMULATION_ROAMINGSPEED = "20" }
# Keep unrelated regression scenarios independent of random GPS interruptions.
if ($Stage5) { $testEnv.SIMULATION_GPS_PERCENT = '0' }
if ($CheckBurst) {
    $testEnv.SIMULATION_GPS_PERCENT = '10'
    $testEnv.SIMULATION_GPS_WARMUPSECONDS = '0'
    $testEnv.SIMULATION_GPS_MINSECONDS = '600'
    $testEnv.SIMULATION_GPS_MAXSECONDS = '600'
}
if ($CheckRestart -or $CheckBurst) {
    $testEnv.SIMULATION_TICKSECONDS = '2'
    $testEnv.SIMULATION_DELIVERYSPEED = '20'
    $testEnv.SIMULATION_MINWAITSECONDS = '500'
    $testEnv.SIMULATION_MAXWAITSECONDS = '500'
}
if ($CheckGps) {
    $testEnv.SIMULATION_GPS_PERCENT = '100'
    $testEnv.SIMULATION_GPS_WARMUPSECONDS = '40'
    $testEnv.SIMULATION_GPS_MINSECONDS = '120'
    $testEnv.SIMULATION_GPS_MAXSECONDS = '120'
    $testEnv.SIMULATION_DELIVERYSPEED = '6'
    $testEnv.SIMULATION_MINWAITSECONDS = '240'
    $testEnv.SIMULATION_MAXWAITSECONDS = '240'
    $testEnv.SIMULATION_MAXPICKUPDELAYSECONDS = '0'
    $testEnv.SIMULATION_MAXDELIVERYDELAYSECONDS = '0'
}
if ($CheckAdmin) { $testEnv.FLEET_SERVICE_URL = 'http://127.0.0.1:18082' }
$savedEnv = @{}
foreach ($name in $testEnv.Keys) {
    $savedEnv[$name] = [Environment]::GetEnvironmentVariable($name)
    [Environment]::SetEnvironmentVariable($name, $testEnv[$name])
}

try {
    Write-Host "Starting disposable Compose project $project. App logs are in $logDir."
    if ($CheckAdmin) {
        . (Join-Path $root 'infra/stage6-e2e/admin-access.ps1')
        return
    }
    Invoke-Compose -Arguments @('up', '-d', '--wait', '--wait-timeout', '120', 'postgres', 'kafka') | Out-Null
    if (-not $Stage5) {
        $fixture = @{
            FilePath = $JavaExe
            ArgumentList = @('infra/stage4-e2e/RouteFixture.java')
            WorkingDirectory = $root
            PassThru = $true
        }
        if ($env:OS -eq 'Windows_NT') { $fixture.WindowStyle = 'Hidden' }
        $services['route-fixture'] = Start-Process @fixture
        Wait-For 'local routing fixture' { Test-Http 'http://127.0.0.1:18085/route/v1/driving/' } 30 | Out-Null
    }
    Start-App 'auth-service' 18081 'e2e' @('--auth.jwt.issuer=http://localhost:18081')
    $orderOptions = @('--spring.kafka.admin.fail-fast=true')
    if (-not $Stage5) { $orderOptions += '--osrm.base-url=http://127.0.0.1:18085' }
    Start-App 'order-service' 18080 $orderProfiles $orderOptions
    Start-App 'fleet-assignment-service' 18082 $fleetProfiles
    Start-App 'api-gateway' 18090
    Wait-For 'Gateway and Fleet to become healthy' {
        (Test-Http "$gateway/.well-known/jwks.json") -and (Test-Http 'http://127.0.0.1:18082/actuator/health')
    } 120 | Out-Null
    Wait-For 'the Order API to start' { Test-Http 'http://127.0.0.1:18080/api/v1/orders/health' } 90 | Out-Null
    if (-not $Stage5) {
        # Assignment-only scenarios use the route fixture. Enable-Driver refreshes each claim.
        Read-Database $fleetDb @"
WITH fixture AS (
    SELECT gen_random_uuid() id, lpad(n::text, 3, '0') suffix FROM generate_series(1,100) n
), drivers_added AS (
    INSERT INTO drivers (id, display_name, simulated)
    SELECT id, 'Test Driver ' || suffix, true FROM fixture RETURNING id
), vehicles_added AS (
    INSERT INTO vehicles (id, driver_id, registration_code, vehicle_type)
    SELECT gen_random_uuid(), id, 'SIM-NYC-' || suffix, 'CAR' FROM fixture JOIN drivers_added USING (id)
)
INSERT INTO driver_locations (driver_id, latitude, longitude, recorded_at)
SELECT id, 40.7527, -73.9842, clock_timestamp() FROM drivers_added;
"@ | Out-Null
    }
    Wait-For 'Fleet demo locations' { (Read-Database $fleetDb 'SELECT count(*) FROM driver_locations;') -eq '100' } | Out-Null

    $token = $null
    $credentials = @{ email = "stage4-$runId@example.test"; password = "Test-order-$(New-Guid)!" }
    Invoke-Api 'POST' '/api/v1/auth/register' 201 ($credentials + @{ fullName = "Fleet Test Customer" }) | Out-Null
    $token = (Invoke-Api 'POST' '/api/v1/auth/login' 200 $credentials).accessToken
    Assert-Condition ([bool]$token) 'Auth did not issue a customer token.'
    if ($CheckSearch) {
        . (Join-Path $root 'infra/stage6-e2e/search.ps1')
        return
    }
    if ($CheckCandidates) {
        . (Join-Path $root 'infra/stage6-e2e/candidates.ps1')
        return
    }

    if ($Stage5) {
        . (Join-Path $root 'infra/stage5-e2e/trip.ps1')
        return
    }

    Write-Host 'Checking cancellation while Fleet has a claim and its outcome is delayed.'
    Read-Database $fleetDb 'UPDATE drivers SET available=FALSE;' | Out-Null
    Enable-Driver 'SIM-NYC-001'
    $cancelled = New-PendingOrder
    $lateAssignment = Wait-For 'the unpublished Fleet assignment' {
        Read-Outbox $fleetDb 'fleet_outbox' $cancelled 'DriverAssigned' $false
    }
    $lateEvent = $lateAssignment | ConvertFrom-Json
    $claim = Read-Database $fleetDb "SELECT a.status || '|' || d.available::text FROM assignments a JOIN drivers d ON d.id=a.driver_id WHERE a.id='$($lateEvent.assignmentId)';"
    Assert-Condition ($claim -eq 'ACTIVE|false') 'Fleet did not hold an active claim before cancellation.'
    $orderBeforeCancel = Invoke-Api 'GET' "/api/v1/orders/$cancelled" 200
    Assert-Condition ($orderBeforeCancel.status -eq 'PENDING') 'The delayed assignment reached Order early.'
    $cancellation = Invoke-Api 'POST' "/api/v1/orders/$cancelled/cancel" 200
    Assert-Condition ($cancellation.status -eq 'CANCELLED') 'Order did not accept the cancellation.'
    Wait-For 'Fleet to release the claimed driver' {
        (Read-Database $fleetDb "SELECT a.status || '|' || d.available::text FROM assignments a JOIN drivers d ON d.id=a.driver_id WHERE a.id='$($lateEvent.assignmentId)';") -eq 'RELEASED|true'
    } | Out-Null
    $createdPayload = Wait-For 'published creation for the cancelled order' {
        Read-Outbox $orderDb 'order_outbox' $cancelled 'OrderCreated' $true
    }
    $cancelPayload = Wait-For 'the published cancellation' {
        Read-Outbox $orderDb 'order_outbox' $cancelled 'OrderCancelled' $true
    }
    $cancelEvent = $cancelPayload | ConvertFrom-Json
    $marker = Read-Database $fleetDb "SELECT event_id FROM cancelled_orders WHERE order_id='$cancelled';"
    Assert-Condition ($marker -eq $cancelEvent.eventId) 'Fleet did not record the real cancellation event.'

    Write-Host 'Checking cancellation delivered before creation on the same Kafka key.'
    $outOfOrder = (New-Guid).ToString()
    $earlyCancel = $cancelPayload | ConvertFrom-Json
    $delayedCreate = $createdPayload | ConvertFrom-Json
    foreach ($event in @($earlyCancel, $delayedCreate)) {
        $event.eventId = (New-Guid).ToString()
        $event.orderId = $outOfOrder
    }
    $earlyMarker = '{out-of-order-' + $runId
    $earlyCancelJson = ConvertTo-Json $earlyCancel -Depth 5 -Compress
    $delayedCreateJson = ConvertTo-Json $delayedCreate -Depth 5 -Compress
    Publish-Events $ordersTopic $outOfOrder @($earlyCancelJson, $earlyCancelJson, $delayedCreateJson, $earlyMarker)
    # Seeing the marker in the DLT confirms the preceding records were handled on this partition.
    Assert-DeadLetter $fleetDlt $ordersTopic $outOfOrder $earlyMarker 1
    $marker = Read-Database $fleetDb "SELECT event_id FROM cancelled_orders WHERE order_id='$outOfOrder';"
    Assert-Condition ($marker -eq $earlyCancel.eventId) 'Fleet did not retain the early cancellation marker.'
    $lateRequestCount = Read-Database $fleetDb "SELECT count(*) FROM order_assignment_requests WHERE order_id='$outOfOrder';"
    $lateClaimCount = Read-Database $fleetDb "SELECT count(*) FROM assignments WHERE order_id='$outOfOrder';"
    Assert-Condition ($lateRequestCount -eq '0' -and $lateClaimCount -eq '0') 'A delayed creation survived the cancellation marker.'

    Stop-App 'fleet-assignment-service'
    Move-Item -LiteralPath (Join-Path $logDir 'fleet-assignment-service.log') -Destination (Join-Path $logDir 'fleet-before-publisher.log')
    Start-App 'fleet-assignment-service' 18082 "$fleetProfiles,fleet-outbox-publisher"
    Wait-For 'the restarted Fleet publisher' { Test-Http 'http://127.0.0.1:18082/actuator/health' } 120 | Out-Null
    Wait-For 'Order to receive the late assignment' {
        (Read-Database $orderDb "SELECT event_id FROM processed_driver_assigned_events WHERE order_id='$cancelled';") -eq $lateEvent.eventId
    } | Out-Null
    $publishedLateAssignment = Wait-For 'Fleet to mark the late assignment published' {
        Read-Outbox $fleetDb 'fleet_outbox' $cancelled 'DriverAssigned' $true
    }
    Assert-Condition ($publishedLateAssignment -eq $lateAssignment) 'Fleet published a different assignment event after restart.'
    Assert-Assignment $cancelled $lateAssignment 'RELEASED'
    Assert-Condition ((Invoke-Api 'GET' "/api/v1/orders/$cancelled" 200).status -eq 'CANCELLED') 'The late assignment overwrote CANCELLED.'
    Write-Host 'PASS: cancellation released the driver and survived both event arrival orders.'

    Write-Host 'Checking automatic assignment, replay and both dead-letter destinations.'
    Enable-Driver 'SIM-NYC-001'
    $assigned = New-PendingOrder
    Wait-For 'automatic assignment through the Gateway' {
        (Invoke-Api 'GET' "/api/v1/orders/$assigned" 200).status -eq 'ASSIGNED'
    } | Out-Null
    $publishedCreate = Wait-For 'the published creation' {
        Read-Outbox $orderDb 'order_outbox' $assigned 'OrderCreated' $true
    }
    $publishedAssignment = Wait-For 'the published Fleet assignment' {
        Read-Outbox $fleetDb 'fleet_outbox' $assigned 'DriverAssigned' $true
    }
    Assert-Assignment $assigned $publishedAssignment
    $beforeReplay = Invoke-Api 'GET' "/api/v1/orders/$assigned" 200
    $fleetMarker = '{fleet-duplicate-' + $runId
    $orderMarker = '{order-duplicate-' + $runId
    Publish-Events $ordersTopic $assigned @($publishedCreate, $fleetMarker)
    Publish-Events $fleetTopic $assigned @($publishedAssignment, $orderMarker)
    Assert-DeadLetter $fleetDlt $ordersTopic $assigned $fleetMarker 2
    Assert-DeadLetter $orderDlt $fleetTopic $assigned $orderMarker 1
    Assert-Assignment $assigned $publishedAssignment
    $outboxAfterReplay = @(Read-Database $fleetDb "SELECT payload::text FROM fleet_outbox WHERE order_id='$assigned';")
    Assert-Condition ($outboxAfterReplay.Count -eq 1 -and $outboxAfterReplay[0] -eq $publishedAssignment) 'Replaying creation changed the Fleet outbox result.'
    $afterReplay = Invoke-Api 'GET' "/api/v1/orders/$assigned" 200
    Assert-Condition ($afterReplay.status -eq 'ASSIGNED' -and $afterReplay.updatedAt -eq $beforeReplay.updatedAt) 'Replaying DriverAssigned changed the assigned order.'
    Write-Host 'PASS: automatic assignment, single effects after replay, and malformed records in both dead-letter topics.'

    Write-Host 'Checking broker outage, outbox recovery, and a pending order retry.'
    Read-Database $fleetDb 'UPDATE drivers SET available=FALSE;' | Out-Null
    $pendingBeforeOutage = Read-Database $orderDb 'SELECT count(*) FROM order_outbox WHERE published_at IS NULL;'
    Assert-Condition ($pendingBeforeOutage -eq '0') 'An earlier Order outbox record is still waiting to publish.'
    $orderLog = Join-Path $logDir 'order-service.log'
    $priorFailures = @(Select-String -LiteralPath $orderLog -SimpleMatch 'Order outbox poll failed').Count
    Invoke-Compose -Arguments @('stop', 'kafka') | Out-Null
    $waiting = New-PendingOrder
    Wait-For 'the Order publisher to report a failed Kafka send' {
        @(Select-String -LiteralPath $orderLog -SimpleMatch 'Order outbox poll failed').Count -gt $priorFailures
    } | Out-Null
    $retained = Read-Outbox $orderDb 'order_outbox' $waiting 'OrderCreated' $false
    Assert-Condition ([bool]$retained) 'Order did not retain its unpublished event while Kafka was stopped.'
    Invoke-Compose -Arguments @('up', '-d', '--wait', '--wait-timeout', '120', 'kafka') | Out-Null
    $recovered = Wait-For 'publication of the retained event' {
        Read-Outbox $orderDb 'order_outbox' $waiting 'OrderCreated' $true
    } 90
    Assert-Condition ($retained -eq $recovered) 'Order published a different event after Kafka returned.'
    Wait-For 'Fleet to queue the unassigned request for retry' {
        (Read-Database $fleetDb "SELECT (assignment_id IS NULL AND next_attempt_at > search_deadline_at AND next_attempt_at > clock_timestamp())::text FROM order_assignment_requests WHERE order_id='$waiting';") -eq 'true'
    } | Out-Null
    Assert-Condition ((Invoke-Api 'GET' "/api/v1/orders/$waiting" 200).status -eq 'PENDING') 'The order assigned with no driver available.'

    Enable-Driver 'SIM-NYC-002'
    Wait-For 'the retried order to become ASSIGNED' {
        (Invoke-Api 'GET' "/api/v1/orders/$waiting" 200).status -eq 'ASSIGNED'
    } 90 | Out-Null
    $retriedAssignment = Wait-For 'the retried Fleet outcome to be published' {
        Read-Outbox $fleetDb 'fleet_outbox' $waiting 'DriverAssigned' $true
    }
    Assert-Assignment $waiting $retriedAssignment
    Write-Host 'PASS: the original outbox event survived Kafka downtime and Fleet later assigned the pending order.'
} catch {
    foreach ($log in Get-ChildItem -LiteralPath $logDir -Filter '*.log') {
        Write-Host "Last lines from $($log.Name)"
        Get-Content -LiteralPath $log.FullName -Tail 18 | Write-Host
    }
    throw
} finally {
    try {
        foreach ($name in @($services.Keys)) { Stop-App $name }
    } finally {
        try {
            Invoke-Compose -Arguments @('down', '-v') | Out-Null
        } finally {
            foreach ($name in $savedEnv.Keys) {
                [Environment]::SetEnvironmentVariable($name, $savedEnv[$name])
            }
        }
    }
}
Write-Host 'Stage 4 Kafka end-to-end checks passed.'
