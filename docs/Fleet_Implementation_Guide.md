# Fleet delivery system — how it works

This guide covers the working implementation through Stage 5 Part 8. This guide is self-contained. The separate Logistics_Fleet_Management_System_Handoff.md tracks the roadmap, run configurations and verification steps.

## The short explanation

Fleet handles parcel deliveries in Manhattan. A customer creates an order. Fleet reserves one eligible driver. Simulation acts as that driver's device, follows a road route and sends positions. Tracking checks pickup and delivery against the live order and assignment. It then tells Order and Fleet what it accepted. A successful delivery also produces a labelled example for future ETA experiments.

The HTTP requests, database transactions, Kafka messages and OSRM road calculations are real. Drivers, movement, waits and delays are simulated. Customers can now watch their own simulated orders on a local React map. Tracking stores customer notifications and operational alerts in an API inbox. A trained ML model is future work.

## Where the work happens

Java 21 and Spring Boot 4.2.0 services live under `services/`. The Maven reactor also contains `libs/event-contracts`. Docker Compose runs one PostgreSQL server on 5433 with separate logical databases, Kafka on 9092 and OSRM on 5000. Each persistent service applies its own Flyway migrations. Only the owning service reads or writes its database.

| Service directory | Local port | Owns | Main entry points to inspect |
|---|---:|---|---|
| api-gateway | 8090 | Public routing and access checks | GatewaySecurityConfig, application.yml |
| auth-service | 8081 | auth_db, accounts and token issuance | AuthSecurityConfig, JwtTokenService, TrackingTokenController |
| order-service | 8080 | order_db, customer orders and statuses | OrderController, OrderRepository, DriverAssignedListener, TripProjection |
| fleet-assignment-service | 8082 | fleet_assignment_db, drivers, vehicles, latest positions and reservations | FleetDemoSeeder, OrderCreatedHandler, AssignmentService, DriverRankingService, TripProjection |
| simulation-service | 8085 | In-memory driver positions and active trips | FleetCatalog, OsrmClient, RoadPath, TripWorker, TripTiming, TripMapController |
| tracking-service | 8084 | tracking_db, GPS history, validated arrivals and summaries | ArrivalValidator, TrackingListener, TrackingPublisher, TripSummary |

## Follow one parcel

```text
Customer → Gateway → Auth → signed customer token
Customer → Gateway → Order → OrderCreated → Fleet
Fleet → DriverAssigned ┬→ Order records ASSIGNED
                       └→ Simulation asks OSRM for a road route
Simulation → DriverLocationReported → Tracking → DriverLocationUpdated → Fleet
Simulation → PickupReached   → Tracking checks Order + Fleet → DeliveryStarted   → Order
Simulation → DeliveryReached → Tracking checks Order + Fleet → DeliveryCompleted → Order + Fleet
                                      └→ saves synthetic summary in tracking_db
```

An HTTP response confirms what that service has done so far. Kafka consumers finish the remaining work asynchronously. It is normal to see PENDING after creating an order or a brief interval between delivery and driver release.

### 1. Identity and order creation

A customer registers with email and password at `POST /api/v1/auth/register`. Registration creates a CUSTOMER. Auth hashes passwords. Login at `POST /api/v1/auth/login` returns an RS256 access token valid for 30 minutes. Gateway and protected services verify tokens using Auth's public keys at `/.well-known/jwks.json`. The subject identifies the user and the role controls permission.

A customer submits a bearer token and this JSON to `POST /api/v1/orders` on the Gateway.

```json
{
  "pickup": {"address": "Midtown pickup", "latitude": 40.7580, "longitude": -73.9800},
  "delivery": {"address": "Midtown delivery", "latitude": 40.7484, "longitude": -73.9857}
}
```

Order derives the customer ID from the token. It stores the original coordinates and a PENDING order together with an OrderCreated outbox row. HTTP 201 returns the order ID. The customer polls `GET /api/v1/orders/{id}` with the same token. Customers see their own orders. Dispatchers can read all orders. An inaccessible order returns 404.

### 2. Choosing a driver

Fleet's demo profile seeds 100 reproducible driver IDs and vehicles. Simulated drivers have no login. Fleet ranks available drivers using straight-line Haversine distance to pickup, with a 5 km maximum, a 90-second position freshness limit and UUID tie-breaking. The nearest eligible driver may have a longer road journey than another driver. OSRM routing happens later.

Fleet serializes competing work for the same order with a PostgreSQL transaction advisory lock. It checks cancellation and existing claims, skips locked candidate rows, locks the selected driver and position, then rechecks eligibility. Partial unique indexes prevent two active assignments for one driver or one order. The transaction records the claim and marks the driver unavailable. For a Kafka order, it also records the assignment on the stored request and queues DriverAssigned.

With no eligible driver, the order stays PENDING. A worker scans up to 20 due requests every five seconds. A failed business attempt schedules another opportunity about 30 seconds later. A customer can cancel a pending order at `POST /api/v1/orders/{id}/cancel`. Fleet records a cancellation marker, ignores late creation and releases a competing claim. Order ignores a late assignment after cancellation. Cancellation after assignment currently returns 409.

### 3. Turning an assignment into motion

Order consumes DriverAssigned and binds the new assignment ID and driver ID while switching PENDING to ASSIGNED. Simulation independently consumes the same event. It retrieves simulated drivers from Fleet via `GET /internal/v1/simulated-drivers` with X-Simulation-Key, snaps their starting positions to roads and checks active reservations at `/internal/v1/simulated-drivers/active`. Idle drivers send heartbeats about every 30 seconds. This keeps their positions fresh enough for selection.

OsrmClient calls local OSRM using longitude first. It checks snap distance (100 m by default), validates GeoJSON geometry and splits the road route into driver-to-pickup and pickup-to-delivery legs. A stationary leg can take zero seconds. The New York road graph uses OpenStreetMap data © OpenStreetMap contributors, ODbL, via BBBike. See https://www.openstreetmap.org/copyright.

RoadPath precomputes cumulative segment lengths. On each five-second tick, TripWorker multiplies elapsed monotonic time by 10, finds the target distance along the current leg and interpolates between its surrounding road points. This prevents dense groups of geometry points from slowing the driver. The driver waits at pickup before starting the second leg. Simulation drops released claims on its next active-assignment check.

### 4. Who decides the parcel has arrived?

Simulation reports positions and arrival claims. Tracking checks the event envelope, message key, coordinate bounds, timestamps and duplicate IDs. Accepted positions enter driver_location_reports. Fleet consumes DriverLocationUpdated and replaces its latest driver position only when the new timestamp is later.

For each new milestone, Tracking exchanges its dedicated X-Tracking-Key with Auth at `POST /internal/v1/tracking-token`. The resulting two-minute TRACKING_SERVICE JWT authorizes internal Order and Fleet lookups. Tracking reads `/internal/v1/orders/{id}` and `/internal/v1/assignments/{id}`. The driver and assignment must match the order. The assignment must be active. The reported stop must be within 101 metres of the requested point, allowing for road snapping and rounding. A delivery needs a previously accepted pickup.

| Report | Order state required | Tracking publishes | Downstream effect |
|---|---|---|---|
| PickupReached | ASSIGNED | DeliveryStarted | Order becomes IN_TRANSIT |
| DeliveryReached | IN_TRANSIT | DeliveryCompleted | Order becomes DELIVERED. Fleet completes the assignment and releases the driver. |

Tracking saves the accepted milestone and queues the outgoing event in one transaction. On measured deliveries it also writes the summary in that transaction. A customer can see DELIVERED once Order has processed the event. Fleet may already have assigned the released driver again.

### 5. What becomes training data

Tracking migration V2 creates one table, synthetic_trip_summaries, and two SQL views over it. Views select different columns from the same rows. No separate copying job is needed. The summary is independent of the seven-day raw GPS cleanup. Its retention period is undecided.

| Identifier | What it connects |
|---|---|
| order_id | The customer's request across services |
| assignment_id | One reservation of a driver for that order. Unique in the summary table |
| driver_id | The simulated driver and their position stream |
| trip_id | The simulation run. Primary key and join key for the views |
| delivery_event_id | The delivery report that Tracking accepted. Unique reference to trip_milestones.event_id |

Simulation captures OSRM distances and expected seconds for both legs before adding delays. TripTiming draws three values from a pseudorandom sequence seeded from the assignment UUID. Pickup wait is 30–90 seconds. Extra time to pickup is 0–60 seconds. Extra time to delivery is 0–90 seconds. A stationary leg gets no extra travel time. These draws do not depend on OSRM's estimate. Repeating the seed repeats the draws, although scheduler timing can differ.

DeliveryReached carries optional simulatedTrip measurements. Tracking gets raw customer-requested stop coordinates and order creation time from Order, plus assignment time from Fleet. It saves a summary only after delivery passes validation. A replay of the same event is ignored. A new event ID for an already accepted milestone also has no second effect. Legacy messages without measurements still complete deliveries and do not invent a summary.

**Inputs at the first route calculation** come from synthetic_trip_features. They include original stop coordinates, total road metres, unmodified OSRM seconds, assignment timestamp, local hour in America/New_York and seconds from creation to assignment. Use trip_id to join and data_source to check provenance. Neither is a predictive variable.

**Observed results** come from synthetic_trip_outcomes. The main target is actual_seconds. Other columns are the pickup wait, additional travel delays on each leg, seconds over estimate and reported completion timestamp. Feeding these outcomes into an initial ETA model would reveal information from the future.

**Two clocks matter.** assignment_seconds uses real database timestamps. actual_seconds starts at simulation departure and measures monotonic elapsed time through the delivery tick multiplied by 10. It excludes the time spent finding a driver. completed_at is the wall-clock time on the arrival report. Subtracting assigned_at from completed_at will not reproduce the simulated duration.

### Worked example from the live Part 5 run

Three orders used the JSON coordinates above and three different drivers. The first leg varied with the starting point. Times below are in seconds and rounded for reading.

| Order prefix | Road m | OSRM | Wait | Delay to pickup | Delay to delivery | Actual | Above OSRM |
|---|---:|---:|---:|---:|---:|---:|---:|
| 744c0aba | 2157.1 | 267.8 | 56 | 41 | 88 | 501.27 | 233.47 |
| f876e299 | 2216.1 | 267.3 | 54 | 43 | 74 | 491.39 | 224.09 |
| 8c640d7c | 2221.6 | 267.9 | 63 | 5 | 46 | 431.02 | 163.12 |

For 744c0aba, the estimate plus the three generated additions is 452.8 simulated seconds. The measured duration was 501.27 simulated seconds, about 50.13 real seconds of simulation. The remaining 48.47 simulated seconds reflect timing beyond the configured values. The worker checks for arrival only at scheduled ticks, with roughly 50 simulated seconds between checks. The residual is not a measurement of real Manhattan traffic.

Generated delays are nonnegative. A rule that marks every trip longer than OSRM as late would produce little useful class variation. An SLA or lateness threshold has not been chosen. The dataset can demonstrate an ML workflow. It cannot establish accuracy on real deliveries.

### Inspect a future delivery

In tracking_db, replace the placeholder with a fresh delivered order UUID. The example records above were removed with the disposable test database.

```sql
SELECT s.order_id, s.assignment_id, f.trip_id, f.data_source,
       f.assignment_hour_nyc, f.assignment_seconds, f.road_meters, f.estimated_seconds,
       o.actual_seconds, o.wait_seconds, o.pickup_delay_seconds,
       o.delivery_delay_seconds, o.over_estimate_seconds, o.completed_at
FROM synthetic_trip_summaries s
JOIN synthetic_trip_features f ON f.trip_id = s.trip_id
JOIN synthetic_trip_outcomes o ON o.trip_id = s.trip_id
WHERE s.order_id = 'REPLACE_WITH_ORDER_UUID';
```

## Messaging and failure handling

FleetEvents defines the Java event records. TripMessage reads the shared fields from location and milestone messages. The common envelope includes eventId, eventType, schemaVersion and occurredAt. Keys control partitioning. Two different keys can advance at different speeds.

| Topic | Events | Key |
|---|---|---|
| orders.events.v1 | OrderCreated, OrderCancelled | order ID |
| fleet.events.v1 | DriverAssigned | order ID |
| simulation.events.v1 | DriverLocationReported / PickupReached, DeliveryReached | driver ID / order ID |
| tracking.events.v1 | DriverLocationUpdated / DeliveryStarted, DeliveryCompleted | driver ID / order ID |

Order, Fleet and Tracking each commit outgoing events to their own outbox alongside business changes. A polling worker publishes to Kafka and marks acknowledged records published. Crashing after a send but before marking it can lead to redelivery. Receipts, uniqueness constraints, newer-only position updates and conditional state transitions protect consumers from repeated effects. Simulation has no database and publishes directly. A Simulation restart loses active progress. Replaying an active assignment can restart the drive.

| Symptom | Evidence to inspect |
|---|---|
| Order remains PENDING | Order outbox, Fleet request queue, availability, pickup radius, heartbeat freshness |
| Order remains ASSIGNED | Fleet outbox, Simulation route logs, OSRM reachability, accepted pickup, Tracking credentials |
| Order remains IN_TRANSIT | Delivery report, trip_milestones, Tracking outbox and Order consumer |
| Driver remains unavailable | Fleet assignment status, newer assignment, Fleet consumer of DeliveryCompleted |
| Delivered order has no summary | Check for legacy data or a delivery report missing simulatedTrip. Compare the delivery event ID to the accepted milestone. |

Temporary consumer failures have bounded retries. Dead-letter topics end in .dlt and include the consumer in the name. For example, simulation.events.v1.tracking.dlt holds reports Tracking could not process. Diagnose the failure before replaying the original key and payload. Preserve event IDs.

## Running the implemented flow

Start PostgreSQL, Kafka and prepared OSRM with `docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm`. Use Java 21, UTC, local environment credentials and Auth's local RSA key pair. Never paste the private keys, passwords, tokens or .env into a chatbot. Start each application once in this order.

| Service | Active Spring profiles |
|---|---|
| Auth | default |
| Order | order-outbox-publisher,order-assignment-consumer,kafka-topics,trip-workers |
| Fleet | fleet-demo,fleet-order-consumer,fleet-pending-order-retry,fleet-outbox-publisher,trip-workers |
| Tracking | trip-workers |
| Simulation | trip-workers (includes simulation-catalog) |
| Gateway | default |

The Stage 4 profile set alone ends at assignment. The trip-workers profiles activate movement, validation and delivery updates. Order provisions local topics. Use a new order after starting the workers.

## Evidence and limits of the Part 5 check

The assistant compiled the current source with Java 21 and ran JUnit directly. All 22 selected tests passed (8 Simulation, 5 Tracking, 4 Order, 1 Fleet, 4 shared event contracts). They covered routing, repeatable delays, duplicate handling, arrival ordering, feature isolation, schema creation, assignment binding, driver release and JSON contracts.

The live run used all six services, local OSRM and disposable Kafka and PostgreSQL instances. All 100 drivers reported. All three orders progressed through PENDING, ASSIGNED, IN_TRANSIT and DELIVERED. The database showed three pickups, three deliveries and three distinct summaries joining to both views. Fleet showed three completed assignments with available drivers. At inspection, Tracking had zero unpublished outbox rows and all dead-letter partitions were empty. This check did not exercise mid-trip restarts, long-term retention, load or predictive accuracy. Root Maven verification and CI are separate checks.

## 6. What the customer sees on the React map

Start the backend with the profiles in “Running the implemented flow”. From the Fleet root run `cd frontend`, `npm ci` and `npm run dev`. Open the loopback URL printed by Vite (usually http://127.0.0.1:5173). Sign in or create a customer account, then select a delivery or click **Create sample order**. This creates a real order in the local database for a simulated Manhattan delivery. The client keeps the bearer token in React state. Reloading requires another sign-in.

```text
Browser → Vite → Gateway 8090 → Simulation 8085 → Order 8080
          │                       │                  │
          │                       │                  └─ check JWT, ownership and order status
          │                       └─ attach this order's road geometry and position
          └─ local street tiles from OSRM 5000
```

- **What authorizes a read?** Gateway accepts CUSTOMER or DISPATCHER for GET /api/v1/tracking/{id}. TripMapController forwards the bearer token to Order's existing GET /api/v1/orders/{id}. Order checks permissions before Simulation looks up the map. Another customer's UUID returns 404. Anonymous requests through the Gateway return 401. Internal service keys stay on the backend.
- **Which data is live?** TripWorker records the route at assignment and updates its in-memory snapshot after the position report is acknowledged by Kafka. The browser shows the simulator's last observation. It is not a GPS measurement from a physical driver or confirmation that Tracking has already stored that position. Status comes from Order, which advances from accepted Tracking milestones.
- **How does the marker move?** Each response contains the order plus an optional trip with toPickup, toDelivery, roadMeters, position, progress and observedAt. Progress 0 is departure, 1 is pickup and 2 is arrival. Within each leg, progress is a fraction of the road geometry. frontend/src/route.js computes cumulative distances so Map.jsx can follow turns instead of cutting across blocks. Polls start roughly five seconds apart. The animation interpolates between received observations over 4.9 seconds and can trail the latest one. Reduced motion or delivery snaps directly to the observation.
- **What draws the streets?** frontend/src/streets.js decodes the speeds layer from local OSRM vector tiles on Leaflet canvases. It draws road lines and selected names. This is a road-only view of the prepared New York graph, without building or park polygons. Vite proxies only the tile URL pattern and API paths. FLEET_GATEWAY and FLEET_OSRM override proxy targets. SIMULATION_SERVICE_URL configures Gateway and ORDER_SERVICE_URL configures Simulation.
- **What happens after delivery?** Polling ends on DELIVERED or CANCELLED. TripMap keeps active trips and the last 100 completed route snapshots per Simulation process, keyed by order. It never follows a driver's later job for a completed order. History can show the stops and status without a route after restart or eviction. PostgreSQL summaries are independent of this cache. Pending and cancelled orders do not expose driver positions.
- **What is outside this screen?** It is an order tracker for the Manhattan demo. The full operations dashboard, all-driver management and displaying the inbox in React are future work.

Run `npm test` and `npm run build` from frontend for the geometry tests and production bundle. The local preview also uses Vite proxy settings. A separate production host would need equivalent API and tile routing.

### Part 6 browser evidence

In an isolated live Chrome run, order 14f1a702 progressed from PENDING to ASSIGNED, reached progress 1 at pickup, waited there, then advanced to DELIVERED at progress 2. Signing in again displayed the final position. Anonymous and unrelated customer requests returned 401 and 404 respectively. The resized phone view kept the three markers above the legend. The database showed one synthetic summary and one completed assignment with the driver available. Test data was disposable. Six focused Java tests, two frontend geometry tests and the Vite production build passed.

## 7. Notification inbox and dispatcher alerts

Tracking owns both inbox tables in tracking_db. Gateway forwards GET /api/v1/inbox/notifications and GET /api/v1/inbox/alerts to Tracking on 8084. Both services verify the bearer token. Notifications require CUSTOMER and filter by the token subject. Alerts require DISPATCHER. The default alerts view shows open incidents. includeResolved=true adds history. Both lists are paged newest first. This part exposes an API inbox. The React tracker has no inbox screen.

### Customer notifications

TrackingListener validates an arrival and gets the customer ID from Order. It inserts PARCEL_PICKED_UP or PARCEL_DELIVERED alongside the milestone and its DeliveryStarted or DeliveryCompleted outbox event in one database transaction. The notice links to the accepted milestone by event ID. A unique assignment and type constraint plus existing event receipts prevents replay duplicates. The notice can appear before Order processes the outgoing event and updates its status. Earlier deliveries were not backfilled.

### Dispatcher alerts

StalePositionMonitor runs under trip-workers. It uses the Tracking service JWT to fetch Fleet's active simulated assignments. A position must have been accepted and recorded on or after assignment. After 30 seconds without a fresh position, the next scan opens a STALE_POSITION alert. A fresh position, an accepted delivery or an inactive assignment resolves it. The partial unique index allows one open row per assignment. Another outage after recovery can open a new row. An Auth or Fleet read failure skips reconciliation so an outage cannot be mistaken for all assignments ending.

The monitor detects missing updates, which can also be caused by Kafka lag. It runs five seconds after the preceding scan finishes, so it can detect a change later than the threshold. Alert histories and notifications are independent of raw GPS cleanup.

### Part 7 local evidence

Six focused Tracking tests passed, covering schema startup, milestone ordering, duplicate notices and repeated stale-position episodes. In an isolated Gateway run, order da841c9f was assigned before Simulation started. After the stale threshold, the dispatcher inbox showed one alert. Starting Simulation brought in fresh reports and resolved the original alert. It disappeared from the default list and remained with a resolution timestamp in history. After delivery, the owning customer saw exactly PARCEL_DELIVERED and PARCEL_PICKED_UP. A different customer saw neither. Anonymous access returned 401, both cross-role checks returned 403 and invalid page size returned 400. The run used the existing OSRM graph and disposable Kafka and PostgreSQL. Root Maven verification and CI are separate. The handoff contains the complete testing guide.

## 8. What recovers when Tracking stops

Run `./infra/stage4-e2e/verify.ps1 -Stage5` from PowerShell after packaging with Java 21, with Docker, local Auth keys and Manhattan OSRM on port 5000. The launcher uses isolated databases and a fresh broker. The trip scenario lives in infra/stage5-e2e/trip.ps1.

1. After all 100 simulated drivers report, the script stops Tracking and creates a customer order. Fleet still assigns it. Simulation obtains the route and keeps moving. The map reads Simulation's position alongside Order's status, so a driver at pickup can still appear as heading to pickup until Tracking catches up.
2. Kafka retains the arrival during the outage. Tracking rejoins tracking-reports-v1 and processes the backlog. The accepted milestones produce notices and outbox events. Order advances to delivery and Fleet frees the driver. Simulation remains alive throughout. Restarting Simulation mid-trip still loses its in-memory route.
3. The script reconstructs pickup and delivery envelopes from stored milestones. It sends both with their original IDs, then repeats them with fresh IDs on the same order key. Tracking rejects known IDs using tracking_processed_events. For new IDs it recognizes the existing assignment and milestone before validating the now-closed assignment. The last fresh ID must appear in the processed table before the script checks counts. This prevents an early pass while the replay is still queued.
4. The script checks the authenticated map and inbox APIs, then joins the summary to features and outcomes by trip_id. The browser inspection is a separate manual check. Simulated duration includes generated delays and differs from wall-clock test time. The durable summary remains independent of the short-lived map snapshot.

**Part 8 local evidence.** Order 76b54a09 reached pickup while Tracking was stopped and Order remained ASSIGNED. After restart the order reached DELIVERED, the assignment was COMPLETED and its driver was available. Four replayed reports left two milestones, two order-keyed outbox entries, two customer notices and one SIMULATED summary. The joined feature and outcome views showed 2,157.1 m, 267.8 estimated seconds and 484.39 simulated seconds. In a separate Chrome check during the run, the existing map showed Delivered, 2.16 km, both route legs and three markers. At arrival the truck covers the destination pin. No frontend files changed.

## How to continue this guide

After each part, update the affected flow, schema, source files, configuration, measured evidence and limitations. Keep planned work separate from tested behavior. Preserve a worked example when a new subsystem changes what users see.

Suggested question for another chatbot: “Using this guide, explain one order from login through delivery and the resulting ML record. Identify each service, database write, event, retry and customer-visible state. Explain which timings were measured and which were generated. Flag anything the guide does not establish.”
