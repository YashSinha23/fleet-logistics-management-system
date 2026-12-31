# Fleet delivery system — how it works

This guide covers the application through Stage 9.10A and S14P0.7 evaluation preparation. See the [approved implementation plan](#approved-implementation-plan) for planned work and the [handoff](Logistics_Fleet_Management_System_Handoff.md) for verification procedures.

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

A customer registers with fullName, email and password at `POST /api/v1/auth/register`. Registration creates a CUSTOMER and returns a signed session immediately. Auth hashes passwords. Login at `POST /api/v1/auth/login` returns an RS256 access token valid for 30 minutes. Gateway and protected services verify tokens using Auth's public keys at `/.well-known/jwks.json`. The subject identifies the user and the role controls permission.

A customer submits a bearer token and this JSON to `POST /api/v1/orders` on the Gateway.

```json
{
  "pickup": {"address": "Midtown pickup", "latitude": 40.7580, "longitude": -73.9800},
  "delivery": {"address": "Midtown delivery", "latitude": 40.7484, "longitude": -73.9857}
}
```

Order derives the customer ID from the token. It stores the original coordinates and a PENDING order together with an OrderCreated outbox row. HTTP 201 returns the order ID. The customer polls `GET /api/v1/orders/{id}` with the same token. Customers see their own orders. Dispatchers can read all orders. An inaccessible order returns 404.

### 2. Choosing a driver

When Fleet receives OrderCreated, it saves one random 5–15 second search deadline. The order remains PENDING and no driver is reserved during the window. The worker evaluates current candidates at expiry.

Fleet's demo profile seeds 100 reproducible driver IDs and vehicles. Simulated drivers have no login. Fleet ranks available drivers using straight-line Haversine distance to pickup, with a 5 km maximum, a 90-second position freshness limit and UUID tie-breaking. The nearest eligible driver may have a longer road journey than another driver. OSRM routing happens later.

Fleet serializes competing work for the same order with a PostgreSQL transaction advisory lock. It checks cancellation and existing claims, skips locked candidate rows, locks the selected driver and position, then rechecks eligibility. Partial unique indexes prevent two active assignments for one driver or one order. The transaction records the claim and marks the driver unavailable. For a Kafka order, it also records the assignment on the stored request and queues DriverAssigned.

With no eligible driver, the order stays PENDING. A worker checks up to 20 due requests 250 ms after each batch. A failed business attempt schedules another opportunity about 30 seconds later. A customer can cancel a pending order at `POST /api/v1/orders/{id}/cancel`. Fleet records a cancellation marker, ignores late creation and releases a competing claim. Order ignores a late assignment after cancellation. Cancellation after assignment currently returns 409.

### 3. Turning an assignment into motion

Order consumes DriverAssigned and binds the new assignment ID and driver ID while switching PENDING to ASSIGNED. Simulation independently consumes the same event. It retrieves simulated drivers from Fleet via `GET /internal/v1/simulated-drivers` with X-Simulation-Key, snaps their starting positions to roads and checks active reservations at `/internal/v1/simulated-drivers/active`. Available drivers now roam between orders, with heartbeats about every 30 seconds when stationary. This keeps their positions fresh enough for selection.

OsrmClient calls local OSRM using longitude first. It checks snap distance (100 m by default), validates GeoJSON geometry and splits the road route into driver-to-pickup and pickup-to-delivery legs. A stationary leg can take zero seconds. The New York road graph uses OpenStreetMap data © OpenStreetMap contributors, ODbL, via BBBike. See https://www.openstreetmap.org/copyright.

RoadPath precomputes cumulative segment lengths. On each tick (default five seconds), TripWorker multiplies elapsed monotonic time by the configured delivery speed (default 10), finds the target distance along the current leg and interpolates between its surrounding road points. This prevents dense groups of geometry points from slowing the driver. The driver waits at pickup before starting the second leg. Simulation drops released claims on its next active-assignment check.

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

Order, Fleet and Tracking each commit outgoing events to their own outbox alongside business changes. A polling worker publishes to Kafka and marks acknowledged records published. Crashing after a send but before marking it can lead to redelivery. Receipts, uniqueness constraints, newer-only position updates and conditional state transitions protect consumers from repeated effects. Simulation has no database and publishes directly. Stage 6 Part 9 adds durable local checkpoints before assignment acknowledgement and arrival publication.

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
- **Which data is live?** TripWorker plans the route at assignment. The first and subsequent visible snapshots require Kafka acknowledgement of a position report. The browser shows the simulator's last observation. It is not a GPS measurement from a physical driver or confirmation that Tracking has already stored that position. Status comes from Order, which advances from accepted Tracking milestones.
- **How does the marker move?** Each response contains the order plus an optional trip with toPickup, toDelivery, roadMeters, position, progress and observedAt. Progress 0 is departure, 1 is pickup and 2 is arrival. Within each leg, progress is a fraction of the road geometry. frontend/src/utils/map/route.js computes cumulative distances so FleetMap.jsx can follow turns instead of cutting across blocks. Polls start roughly five seconds apart. The animation interpolates between received observations over 4.9 seconds and can trail the latest one. Reduced motion or delivery snaps directly to the observation.
- **What draws the streets?** frontend/src/streets.js decodes the speeds layer from local OSRM vector tiles on Leaflet canvases. It draws road lines and selected names. This is a road-only view of the prepared New York graph, without building or park polygons. Vite proxies only the tile URL pattern and API paths. FLEET_GATEWAY and FLEET_OSRM override proxy targets. SIMULATION_SERVICE_URL configures Gateway and ORDER_SERVICE_URL configures Simulation.
- **What happens after delivery?** Polling ends on DELIVERED or CANCELLED. TripMap keeps active trips and the last 100 completed route snapshots per Simulation state directory, keyed by order. It never follows a driver's later job for a completed order. History can show the stops and status without a route after eviction or loss of the state directory. PostgreSQL summaries are independent of this cache. Pending and cancelled orders do not expose driver positions.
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
2. Kafka retains the arrival during the outage. Tracking rejoins tracking-reports-v1 and processes the backlog. The accepted milestones produce notices and outbox events. Order advances to delivery and Fleet frees the driver. Simulation remains alive throughout. Part 9 separately tests restarting Simulation itself.
3. The script reconstructs pickup and delivery envelopes from stored milestones. It sends both with their original IDs, then repeats them with fresh IDs on the same order key. Tracking rejects known IDs using tracking_processed_events. For new IDs it recognizes the existing assignment and milestone before validating the now-closed assignment. The last fresh ID must appear in the processed table before the script checks counts. This prevents an early pass while the replay is still queued.
4. The script checks the authenticated map and inbox APIs, then joins the summary to features and outcomes by trip_id. The browser inspection is a separate manual check. Simulated duration includes generated delays and differs from wall-clock test time. The durable summary remains independent of the short-lived map snapshot.

**Part 8 local evidence.** Order 76b54a09 reached pickup while Tracking was stopped and Order remained ASSIGNED. After restart the order reached DELIVERED, the assignment was COMPLETED and its driver was available. Four replayed reports left two milestones, two order-keyed outbox entries, two customer notices and one SIMULATED summary. The joined feature and outcome views showed 2,157.1 m, 267.8 estimated seconds and 484.39 simulated seconds. In a separate Chrome check during the run, the existing map showed Delivered, 2.16 km, both route legs and three markers. At arrival the truck covers the destination pin. No frontend files changed.

## Realistic fleet simulation and live discovery

### Stage 6 Part 1 — Two clocks and service ownership

Simulation owns motion. Fleet owns availability, the latest accepted location and assignment deadlines. Tracking owns accepted GPS history and milestones. Order owns customer status. No new topic, migration, endpoint or frontend change is required for Part 1.

The trip-workers profile binds SimulationRules from services/simulation-service/src/main/resources/application-trip-workers.properties through TripKafkaConfiguration. Restart Simulation to apply overrides. Each property below has the prefix `simulation.`.

| Key | Default | Meaning |
|---|---:|---|
| tick-seconds | 5 | Real seconds between scheduled movement updates, 1–29 to stay below the 30 s alert threshold |
| idle-heartbeat-seconds | 30 | Real seconds between idle reports, checked on ticks. The nominal rounded interval must stay below Fleet's 90 s cutoff. |
| delivery-speed | 10 | Simulated seconds per real second, finite 1–100. This guardrail limits extreme multipliers. |
| seed | 0 | Mixed with the assignment UUID. Zero preserves the previous random sequence. |
| min-wait-seconds / max-wait-seconds | 30 / 90 | Inclusive simulated pickup wait range. Equal bounds fix the wait. |
| max-pickup-delay-seconds / max-delivery-delay-seconds | 60 / 90 | Inclusive extra simulated travel delay limits. Zero disables the corresponding delay. |

TripTiming draws once per assignment using the seed and assignment ID. Draws are repeatable for those inputs, independent of route estimates. Stationary legs receive no travel delay. TripWorker uses monotonic elapsed time for movement and measured trip duration. At 10×, five real seconds advance travel by 50 simulated seconds. A 30 simulated second wait is converted back to three real seconds, rounded up to nanoseconds. The next tick observes progress, so the total can exceed the sum of estimates and delays. Report timestamps, alerts and eligibility use real time. Slow network calls can still delay a tick.

Driver count, freshness, alert thresholds and assignment radius remain with the existing services. Part 3 adds an independent roaming speed. GPS interruptions are implemented in Part 5 and Part 7 adds a persistent search deadline before assignment.

**Local evidence for 6.1.** Java 21 offline packaging of Simulation and its dependencies passed with 24 Simulation tests, zero skipped. In the isolated Stage 5 regression, order 853f3662 reached pickup while Tracking was stopped. After restart the order reached DELIVERED and Fleet released the driver. A direct read of the disposable summary confirmed the override values of 36 s wait and zero extra delays on both legs. The 2,157.1 m route had a 267.8 s OSRM estimate and 362.74 simulated seconds including tick rounding. Replaying both arrivals with old and new IDs left two notices and one summary. The launcher exited successfully and removed its stack. Root clean verify and push remain with the user.

### Stage 6 Part 2 — Manhattan driver placement

**Verified by the user (32173d3).** Fleet owns placement because it owns driver identity and the latest location. The fleet-demo profile still creates SIM-NYC-001 through SIM-NYC-100 with the original deterministic UUIDs. Normal startup fills missing positions only. Existing positions, timestamps and reservations survive ordinary restarts. A new seed by itself will not change the current fleet.

1. FleetDemoSeeder reads a snapshot of the 100 known demo IDs through FleetCatalogRepository. ManhattanLayout samples a separate pseudorandom stream per numbered slot using `fleet.demo.seed` (default 0) plus its number. This setting is independent of Simulation's trip timing seed.
2. The twelve interior sampling rectangles allocate 3 Inwood, 4 Washington Heights, 5 Harlem, 10 Upper West Side, 10 Upper East Side, 8 Hell's Kitchen, 18 Midtown, 8 Chelsea, 8 Greenwich Village, 8 East Village, 8 SoHo/Tribeca and 10 Financial District. These are approximations for demo coverage. They do not model exact borough polygons or real demand.
3. DemoRoads asks local OSRM at `osrm.base-url` (default http://127.0.0.1:5000) for a driving route from each candidate to the sample Midtown pickup. The first returned waypoint is the road start. Both snaps must be within 100 m. A missing route or segment, a start outside its window or a start within 150 m of a retained or newly planned demo point causes a redraw. The spacing check reuses DriverRankingService's Haversine calculation. It applies at placement only. Retained positions can already overlap.
4. Planning finishes before writes. A routing failure or exhausting 80 attempts for one driver aborts placement. The same seed, retained positions, target set and OSRM graph reproduce the layout. Ordinary restarts with all positions present make no Fleet placement requests. Simulation continues to load and snap the catalog on its own startup.
5. Standalone `--redistribute-idle` targets only existing simulated demo drivers with a position, available=true and no ACTIVE assignment. Fleet locks each candidate via AssignmentRepository, checks its timestamp and writes a newer point in one transaction. A conflict aborts the batch. This changes latest locations and freshness without deleting orders, history or assignments. Stop Fleet and Simulation before use so old in-memory positions cannot overwrite the new layout.

Nearby drivers can still share streets and the sample order always uses the same two stops. Part 2 changes initial placement only. Part 3 adds roaming. Part 6 adds H3 discovery. Part 7 adds search delays. The candidate map remains future work.

### Stage 6 Part 3 — Continuous road roaming

**User confirmed CI passed (8e038cf).** With trip-workers enabled, available simulated drivers move even with no browser session or orders. The customer still sees only their own assigned trip. No new endpoint, schema, Kafka topic or frontend change was added.

1. RoamingFleet loads the startup positions through FleetCatalog, snaps them to roads and creates one RoamingDriver per usable driver. Each driver uses the simulation seed and its UUID for an independent sequence. A separate task refreshes Fleet availability every tick. Unavailable or missing drivers stop roaming. A failed refresh pauses roaming until Fleet responds again. The roster of IDs is established at startup.
2. Route requests start at staggered offsets within the first 15 seconds, rounded to ticks. RoamingRoute samples a nearby destination inside an approximate Manhattan outline. OsrmClient requests a single driving leg. Accepted geometry stays inside the demo outline at its vertices. The snapped endpoint must be roughly 500–2,000 m away in straight-line distance, the road journey at most 4.5 km, and the start within 10 m of the latest position. This is a simulation boundary, not an authoritative geographic polygon. A driver outside it can remain stationary.
3. Four background workers request routes. The movement loop never waits for an unfinished route. When a route becomes ready the driver caches its RoadPath and advances along its geometry using elapsed monotonic time. Each arrival queues a new destination. Failed or unsuitable routes cause a retry after ten seconds, rounded to ticks. Available drivers awaiting roads send periodic heartbeats. No straight-line fallback crosses buildings or water.
4. The trip-workers setting `simulation.roaming-speed=1` means real-time OSRM movement. Valid values are finite, above zero and at most 100. Delivery speed stays independently configurable at 10× by default. Moving drivers publish DriverLocationReported every tick (default 5 s). Available stationary drivers use idle-heartbeat-seconds (default 30 s). DriverReports shares the event contract with deliveries. The separate bounded roaming publisher can drop samples under prolonged backpressure. Tracking retains accepted history and Fleet keeps the newest location.
5. On a valid active DriverAssigned, TripWorker claims the driver under the movement lock, discards pending and cached roaming routes and routes from the last simulated point. Fleet's assignment start remains the location it used when reserving the driver. Those two positions can differ by reporting lag. While claimed, even a stale available snapshot cannot resume roaming. Delivery or release returns the last trip point to roaming. A fresh Fleet availability observation is required before movement resumes. TripMap retains the customer's completed position separately.
6. Part 4 implements waiting, repositioning and breaks. Part 5 introduces GPS outages. Part 8 adds nearby candidates and Part 9 saves route progress.

**Isolated verification.** With the packaged jars, Auth keys, Docker Desktop and local New York OSRM running, execute from the Fleet root in PowerShell with JDK 21.

```powershell
.\infra\stage4-e2e\verify.ps1 -CheckRoaming -JavaExe "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
```

The switch includes the Stage 5 delivery and recovery scenario. Expect at least 80 of 100 drivers to report three or more distinct positions before any booking, successful delivery after Tracking recovery, two notices and one summary after replay, then at least three distinct positions from the released driver after delivery while the completed map stays fixed. These are acceptance criteria, not measured results.

### Stage 6 Part 4 — Driver activity and breaks

A simulated driver makes a seeded choice on reaching a roaming or repositioning destination. Percentages describe decisions at arrival, not the share of drivers in each state at any instant. The activity draw is separate from route sampling.

| Draw | What happens | Can Fleet assign? |
|---|---|---|
| 55% roam | Pick another road destination 0.5–2 km away | Yes |
| 25% wait | Stay at the current point for 15–45 real seconds, observed on ticks | Yes |
| 15% reposition | Pick a more distant destination 2–4 km away with at most 7.5 km by road | Yes |
| 5% request a break | Fleet grants 60 real seconds if the simulated driver is still free | No during the granted interval |

These durations and distances are demo defaults. Repositioning is random rather than demand prediction. After a completed delivery the driver first tries to reposition from the last trip point once Fleet releases the claim. Cancellation or failed routing returns to ordinary roaming. A valid assignment can interrupt waiting or repositioning. GPS heartbeats continue while waiting or on break when connected. Deliberate GPS loss is Part 5.

**Ownership and race handling.** RoamingDriver chooses the activity. RoamingFleet sends break requests asynchronously via FleetCatalog. The protected internal POST /internal/v1/simulated-drivers/{id}/break uses X-Simulation-Key and no body. A true response means Fleet accepted the request. False means no eligible row changed. A request alone does not reserve the driver. Simulation waits for a fresh roster after the response. The catalog returns onBreak and effective available. An unknown or unavailable roster never grants permission to move.

Fleet V9 adds drivers.break_until with an initially expired value. Fleet updates the same driver row locked during assignment and excludes active assignments, existing breaks, non-simulated drivers and unavailable drivers. Candidate ranking, final locked eligibility and demo redistribution all check the deadline. A duplicate request during a break cannot extend it. Expiration is evaluated using database time. It does not toggle the underlying availability flag, release an active assignment or bypass GPS freshness. Querying drivers.available alone does not establish eligibility.

The break deadline survives a restart. Part 9 also checkpoints waiting and road progress. There is no frontend change in this part.

**Part 4 local evidence, 2026-12-26.** Targeted Java 21 packaging passed 80 tests (4 event contracts, 42 Fleet, 34 Simulation), zero failures, errors or skips. Tests used a separate PostgreSQL 17 instance. The six-service CheckBehaviour run 1becec97bc reached 100 reporting drivers and at least 80 moving before any order. It observed waiting, repositioning and break activity. Fleet excluded driver 0241375a during a break. Tracking recorded the same coordinates at 15:30:23 and 15:30:53 UTC, confirming a stationary heartbeat. The driver returned to eligibility automatically. Order 15ff7ff7 reached pickup during a Tracking outage, recovered to DELIVERED and released its driver. Duplicate replay left two notices and one SIMULATED summary (3,078.3 m, 362.6 s estimate, 534.49 simulated seconds). The released driver moved again while the completed tracking API snapshot stayed fixed. The isolated stack was removed. This was a backend/API check, with no browser or frontend changes. The user handles root clean verify and GitHub.

### Stage 6 Part 5 — Simulated GPS interruptions

**Customer view.** The truck can keep travelling while its marker stays at the last reported position. Progress and observedAt also stay unchanged. If a driver is already offline at assignment, the first visible trip snapshot waits for the first acknowledged report. Upon recovery the map catches up to the current position. A separate stale badge would require frontend approval. The existing UI was left unchanged.

**Settings.** Simulation's trip-workers profile reads these startup properties from application-trip-workers.properties. Time is measured with a monotonic clock in real seconds, independently of both movement multipliers. Decisions take effect on the next movement tick.

| Property | Default | Behaviour |
|---|---:|---|
| simulation.gps.percent | 5 | Target share of loaded simulated drivers offline, rounded to a driver count. 0 disables interruptions. |
| simulation.gps.min-seconds | 120 | Shortest interruption |
| simulation.gps.max-seconds | 300 | Longest interruption, inclusive |
| simulation.gps.warmup-seconds | 30 | Initial time for drivers to send positions before interruptions begin |

GpsOutages uses simulation.seed and sorted driver IDs to choose drivers without replacement. With 100 loaded drivers the target is five offline. A recovered driver gets 60 real seconds of protection before another interruption. If there are too few eligible replacements, the target can temporarily fall short. A break and a GPS outage can overlap.

**Data flow.** RoamingFleet rotates the outage set across both free and assigned drivers. RoamingDriver still moves or waits, while the publisher suppresses offline GPS samples and heartbeats. Returning eligible drivers can report immediately on the next tick. TripWorker separately advances the physical journey. It publishes a map snapshot only after Kafka acknowledges the location report. No hidden coordinates are exposed through the trip API while offline.

If a stop is reached offline, TripWorker retains at most two milestones in order with their original event IDs, arrival times, coordinates and delivery measurements. Recovery sends the current GPS position and drains the milestones in order. It does not replay missed GPS points or add the reconnect wait to the measured journey. Order and Fleet still wait for Tracking to accept the events. A physically completed journey can therefore remain assigned until communication recovers. Part 9 persists offline timers and unsent milestones.

Tracking's existing monitor opens one dispatcher alert after 30 seconds without a fresh report on an active assignment, checked every five seconds. Recovery, accepted delivery or assignment end resolves it. Fleet excludes a location older than 90 seconds from new assignments. A driver can still be assigned during the earlier part of an outage. No new database migration, endpoint or event type was needed.

**Local evidence, 2026-12-26.** The targeted Java 21 run passed 38 Simulation tests and four event-contract tests with zero skips. GpsOutagesTest checked the default count, repeatability, duration bounds, recovery protection, disabled mode and invalid settings. TripGpsTest covered assignment while offline and ordered publication of both delayed stops. In isolated run 07fda798fe all 100 drivers reported before a forced 120-second outage. For order 8096d00d, alert 1 opened and the customer map kept its 15:40:16 UTC observation through the 90-second threshold. Fleet deferred a second order, which the test cancelled. GPS returned, the map caught up, the original alert resolved, delivery retained its earlier physical arrival time and Fleet released the driver. Duplicate replay left two notices and one SIMULATED summary (2,392.5 m, 298.4 estimated seconds and 571.15 simulated seconds). Exit code 0. The customer view was verified through Gateway's API, and alert history through PostgreSQL. No browser test was performed.

To rerun after packaging, use PowerShell from the root with Docker and OSRM running. Execute `./infra/stage4-e2e/verify.ps1 -CheckGps` with Java 21 on PATH. The handoff includes setup, test-only overrides, access checks and cleanup.

### Stage 6 Part 6 — Nearby drivers for a pending order

A customer requests a trip from Grand Central to the Empire State Building. Two drivers are a block away on opposite sides of an H3 cell boundary. Both can appear in the search. A third driver who is on break or whose last GPS update is 91 seconds old drops out. Viewing candidates reserves nobody. Part 7 adds the 5–15 second search window and Part 8D shows candidate markers.

1. Fleet Flyway V10 adds an indexed nullable BIGINT h3_cell to driver_locations. DriverCells backfills legacy positions on startup with a coordinate guard. DriverStateRepository and TripProjection update the cell alongside accepted GPS writes. Late reports cannot rewind the index. Direct SQL fixtures that move a driver must clear or recompute the cell.
2. Uber H3 Java 4.6.0 maps each position to a resolution 8 cell. DriverCells covers the bounding rectangle of the 5 km circle with overlapping cells, including cells whose centers lie outside. DriverStateRepository includes unindexed rows during upgrades. Near the poles or across the date line Fleet falls back to a full scan. Order keeps the original coordinates.
3. DriverRankingService serves both assignment and discovery. Available, unassigned drivers off break with GPS from the last 90 seconds, including exactly 90 and excluding future reports, pass to the exact Haversine check. Keep distances up to 5 km and sort by distance then driver UUID. OSRM still handles road routes separately.
4. Gateway routes GET `/api/v1/orders/{orderId}/driver-candidates` to Fleet before the general Order route. Both services require CUSTOMER. DriverCandidateController sends the bearer token to Order's existing owner-only GET. Fleet uses the returned pickup and checks PENDING, cancellation and local active assignment. The local check closes the gap before Order receives DriverAssigned.
5. HTTP 200 returns SEARCHING, searchRadiusKm, candidateCount and candidates. Each marker has only markerId, latitude and longitude rounded to three decimals. Marker IDs repeat within one order on one Fleet instance, change across orders and reset on restart. Rounded points may overlap. Responses use no-store. These are approximate locations, so consecutive readings can still reveal movement.

**Local evidence.** The targeted build passed 44 Fleet, 4 event-contract and 1 Gateway tests. A subsequent repository run passed both tests including the added legacy backfill and late GPS check. At Grand Central all 360 bearings on the 5 km boundary were covered at each resolution. On 100 seeded positions all four queries returned the same 10 ranked drivers. Eleven local runs per variant included cover generation, SQL and ranking.

| Lookup | Cells | Median ms |
| --- | ---: | ---: |
| Full scan | — | 2.440 |
| H3 7 | 30 | 3.809 |
| H3 8 | 164 | 3.784 |
| H3 9 | 1025 | 6.996 |

The full scan won at this size. Resolution 8 remains the planned middle setting. Repeat with larger fleets and inspect PostgreSQL query plans before claiming a speedup.

**Reproduce in IntelliJ and PowerShell**

1. Start Docker Desktop. Reload Maven projects in IntelliJ with JDK 21. From the root run Maven `clean verify` with the usual local database configuration. This builds the four executable jars and runs the ranking tests. Keep the existing Auth PEM files in infra/keys.
2. In the IntelliJ PowerShell terminal run the following from the repo root. The optional port override avoids an existing Kafka listener on 19093.

```powershell
$env:FLEET_E2E_KAFKA_PORT = '29093'
.\infra\stage4-e2e\verify.ps1 -CheckCandidates -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

3. The script uses isolated PostgreSQL (15433), Kafka and Auth, Order, Fleet and Gateway (18081, 18080, 18082 and 18090). It pauses assignment consumers to keep the test deterministic. Expect PASS and cleanup of its own stack. Logs remain in target/stage4-e2e. Fleet restarted and indexed 100 existing rows, returning two nearby drivers and excluding a distant third. The live checks cover missing credentials (401), dispatcher (403), another customer (404), empty and populated searches, marker precision and scope, GPS expiry, breaks, cancellation and assignment lag (409), and unavailable Order (503).

**Optional Postman check on the normal local stack**

1. Start the usual Map services including Auth, Order, Fleet and Gateway. Defaults are Gateway 8090, Fleet 8082 and Order 8080. To hold new orders pending in a local test, omit fleet-order-consumer and fleet-pending-order-retry from Fleet temporarily. Keep the demo and GPS workers running.
2. POST `http://localhost:8090/api/v1/auth/login` with your customer's email and password as JSON. Copy accessToken into Postman's Bearer Token field for the remaining requests.
3. POST `http://localhost:8090/api/v1/orders` as raw JSON and copy the 201 response id into the Postman variable orderId.

```json
{"pickup":{"address":"Grand Central Terminal","latitude":40.7527,"longitude":-73.9842},"delivery":{"address":"Empire State Building","latitude":40.7484,"longitude":-73.9857}}
```

4. GET `http://localhost:8090/api/v1/orders/{{orderId}}/driver-candidates` twice. Check count against the array length. A pending order can have zero matches. An already assigned order returns 409. For a pending order POST `http://localhost:8090/api/v1/orders/{{orderId}}/cancel` and repeat GET for 409. Restore the original Fleet profiles and restart it.

### Stage 6 Part 7 — Timed driver search

Suppose an order starts with a driver 200 m away. Fleet draws 9 seconds. That driver goes on break at second 4 and another moves within 500 m. When the window ends, Fleet considers the second driver. Two customers can see the same anonymous candidate while searching. Only one can claim that driver.

1. Order still returns HTTP 201 with PENDING. After the outbox publishes OrderCreated, Fleet's OrderCreatedHandler takes the order lock, checks cancellation and saves the request. It returns without claiming a driver or sleeping on the Kafka thread.
2. In OrderAssignmentRequestRepository PostgreSQL picks one whole number from 5 through 15 inclusive. The clock starts at the Fleet insert. Flyway V11 adds search_deadline_at. Initially next_attempt_at equals that deadline. Replayed events cannot reset either timestamp. Existing pre-V11 rows keep their old retry schedules with a null search deadline.
3. PendingOrderRetrySchedule runs under fleet-order-consumer or fleet-pending-order-retry. Enabling both still starts one schedule. It checks up to 20 due requests 250 ms after each batch ends. Each order is locked and checked again. A restart picks up overdue work from PostgreSQL. Simulation speed settings have no effect.
4. The Part 6 owner-only driver-candidates GET can show changing results during PENDING. Reading it neither reserves a driver nor influences timing. At expiry AssignmentService runs the shared H3 ranking again and rechecks the locked driver's availability, break, assignment, GPS freshness and distance. The direct demo claim path also checks the initial deadline on stored requests.
5. A successful claim, driver availability change, request update and DriverAssigned outbox insert commit together. If the transaction fails the request stays due. If nobody qualifies, Fleet moves only next_attempt_at forward 30 seconds. Cancellation markers exclude cancelled orders. The existing late-event handling releases a claim if cancellation won in Order.
6. Customer impact is a visible “Finding a driver” period. 5–15 seconds measures the initial Fleet search. Kafka, worker load, outages, retries and the existing roughly five-second browser polling interval can increase the time to “Heading to pickup”. No frontend change was made. Part 8D adds moving candidate markers.

**Repeat the test**

1. In IntelliJ use JDK 21, start Docker Desktop and run the usual root Maven clean verify with local database configuration and the existing Auth key pair. This packages the jars. The Fleet listener tests advance database timestamps to test expiry without waiting.
2. In the repository root PowerShell terminal run the following for a real-time check. The port override avoids the existing local test broker.

```powershell
$env:FLEET_E2E_KAFKA_PORT = '29093'
.\infra\stage4-e2e\verify.ps1 -CheckSearch -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

3. The launcher provisions disposable PostgreSQL and Kafka and runs Auth, Order, Fleet and Gateway. It checks search visibility, cancels one search, changes eligibility on another and restarts Fleet with two orders sharing one remaining driver. Expect four rows of window and claim seconds, followed by PASS. Empty claim times represent the cancelled and deferred orders. Logs remain in target/stage4-e2e.
4. For manual testing, use the Part 6 Postman login and create-order examples with the normal Map profiles, including fleet-order-consumer, fleet-pending-order-retry and fleet-outbox-publisher. Keep the demo and GPS workers running. Check Fleet starts at migration V11. Immediately GET /api/v1/orders/{{orderId}} and /api/v1/orders/{{orderId}}/driver-candidates via Gateway with your customer token. Repeat every 1–2 seconds. Expect PENDING and a 200 candidate list until a claim closes discovery (409). Order then shows ASSIGNED when the event arrives. Create a second order and POST /api/v1/orders/{{orderId}}/cancel while pending. Confirm CANCELLED after the deadline.
5. To inspect timing in IntelliJ's Fleet database console, run this read-only query. A claim must never predate its deadline. A later next_attempt_at indicates a retry.

```sql
SELECT r.order_id, r.search_deadline_at - r.received_at AS search_window,
       r.search_deadline_at, r.next_attempt_at, a.assigned_at
FROM order_assignment_requests r LEFT JOIN assignments a ON a.id = r.assignment_id
ORDER BY r.received_at DESC LIMIT 10;
```

**Local results.** 45 Fleet and 4 event-contract tests passed. The isolated live run passed with these PostgreSQL measurements in seconds from Fleet receipt.

| Scenario | Window | Claim | Result |
| --- | ---: | ---: | --- |
| Cancelled during search | 6 | — | Candidate visible, no claim |
| Eligible driver changed | 6 | 6.21 | Second driver selected |
| First competing order across restart | 6 | 12.94 | Original deadline preserved, one claim |
| Second competing order across restart | 9 | — | Deferred for retry |

The run used controlled driver positions. It exercised the backend through Gateway. The full delivery and GPS-outage suites were not rerun for this change.

### Stage 6 Part 8A — React pages and CSS Modules

The approved scope was a JavaScript/JSX refactor preserving the minimal design, desktop sidebar, map and mobile layout. No new URLs, routing library, frontend dependencies or backend changes. The same login form toggles registration and retains typed credentials. Customer-visible behaviour remains as in Part 7.

| Path under frontend/src | Responsibility |
| --- | --- |
| main.jsx → app/App.jsx | Mount React, load the base styles, hold the in-memory token and choose the page. |
| pages/Login/Login.jsx | Login and registration modes. Successful authentication hands the token to App. |
| pages/CustomerDashboard/CustomerDashboard.jsx | Order list, pagination, selection, sample creation, tracking polling and sign-out. |
| components/layout/Header and Sidebar | Shared header, sidebar, controls and link-style buttons. |
| components/map/FleetMap | Leaflet map, markers, legend and route animation. Pass order and trip from the dashboard. Login uses the same map without a selected order. |
| utils/map | Original streets.js, route.js and route.test.js, moved together. |
| services/apiClient.js | Existing shared fetch helper moved out of main.jsx so both pages can import it. Request paths, timeouts and errors are unchanged. |

Each styled page and component imports its colocated Name.module.css. The shared marker helper passes generated module class names into Leaflet's divIcon. Global application CSS is limited to box sizing, body defaults and shared colors in styles/global.css and styles/variables.css. Leaflet retains its vendor stylesheet. Keep new page-specific selectors inside the matching module.

**Local evidence.** Both route tests and the production Vite build passed. A temporary Playwright harness compared the old and new production builds in headless Chrome at 1440×900 and 390×844. All 12 screenshot pairs matched pixel for pixel across login, login error, registration, empty dashboard, pending order and assigned trip. Sign-out and repeat login also worked. This comparison used deterministic API fixtures, blank tile responses and reduced motion. It did not exercise live services, street rendering or animation timing.

**Repeat the checks**

1. In the IntelliJ terminal from the repository root run `cd frontend`, then `npm ci` on a fresh checkout, `npm test` and `npm run build`. Expect two passing route tests and a successful production bundle.
2. For a live manual check, start the usual local Map stack including OSRM and Gateway. Run `npm run dev` from frontend and open Vite's printed URL. Compare at desktop and mobile widths. The sidebar stays left on desktop and below the map at 750 px or narrower.
3. Toggle registration and back, check an incorrect password, then sign in. Verify order selection, pagination when available, sample creation, pending status, assigned driver, route colors and legend. Sign out and confirm the login form returns.
4. Stop Vite with Ctrl+C. Root Maven and GitHub push remain with the user.

8B extracts feature APIs and hooks. 8D adds candidate markers.

### Stage 6 Part 8B — Feature APIs and React hooks

The user confirmed 8A Maven passed (137e449) with CI processing. This step keeps the same JavaScript pages, map, CSS Modules and HTTP contract. It adds no dependency, route, token storage or new customer action.

**How the customer flow works**

1. App calls useAuth. Login collects the form values and calls submit. In registration mode authApi sends fullName, email and password and uses the registration token directly. The token stays in React memory. Signing out clears it and unmounts the dashboard.
2. CustomerDashboard calls useOrders to load 20 orders at a time. The hook selects the first result, manages pagination, creates the same Midtown sample and selects the new order. A page change aborts the previous list request.
3. useTracking receives the token and selected order ID. It requests the current snapshot immediately, then schedules the next poll about five seconds from the previous start, with a one-second minimum delay after completion. Results only apply to the selected order. Switching orders or signing out aborts the request and clears the timer.
4. A delivered or cancelled order stops polling. HTTP 401, 403 and 404 stop updates and report the error. Transient failures retain the previous snapshot and retry. The dashboard passes the matching order and trip to FleetMap as before.

| Files under frontend/src | Responsibility |
| --- | --- |
| features/auth/useAuth.js and authApi.js | Form mode, busy/error state, session, register and login |
| features/orders/hooks/useOrders.js and features/orders/orderApi.js | List, page, select and create |
| features/tracking/hooks/useTracking.js and features/tracking/trackingApi.js | Tracking request, polling lifecycle and snapshot state |
| services/apiClient.js | Existing shared Gateway URL prefix, bearer header, timeout and error handling |
| features/api.test.js | Request contract and cancellation tests using Node's built-in test runner |

**Verification and repeat steps**

1. In the IntelliJ terminal run `cd frontend`, then `npm ci` if dependencies are missing, `npm test` and `npm run build`. Six tests passed locally (four API tests and two route tests). Vite produced the same CSS bundle as 8A.
2. For manual verification start the usual Map services and OSRM, run `npm run dev`, then open the printed URL. At desktop and mobile widths check failed login, registration toggle, sign-in, sample order creation, pending and assigned states, and sign-out.
3. In browser Network tools filter for /api/v1/. If at least 21 orders exist, switch Older and Newer and check page=1 then page=0. Select another order during a slow response. Only the new selection should update the map. Confirm no further tracking requests for a cancelled order or after sign-out. Wait at least one polling interval.
4. A temporary Chrome harness compared the original and updated production builds using fixed API responses, blank map tiles and reduced motion. Login, login error, registration, empty dashboard, pending and assigned states matched pixel for pixel at 1440×900 and 390×844. Pagination, switching away from a delayed response, terminal cancellation and logout also passed. Live backend and OSRM integration were outside this check.

8C extracts the map layers. 8D adds candidate polling and moving markers, followed by transitions and errors in 8E and responsive regression testing in 8F.

### Stage 6 Part 8C — Reusable Leaflet map layers

The user confirmed Part 8B Maven passed (f1888c9) with CI processing. 8C preserves the layout, marker artwork, route colors, legend, zoom behaviour and existing tracking API. The map still uses the order and trip supplied by CustomerDashboard. There are no new dependencies or backend changes.

**From an order to the map**

1. FleetMap creates the Leaflet map, local street layer, zoom control and resize observer. On login it shows Manhattan without a selected delivery. Selecting an order creates one removable group for its overlays.
2. Under frontend/src/components/map/layers, locationLayer.js builds the A pickup and B delivery markers. markers.js creates the icons and tooltips using markers.module.css. The map canvas, legend and tile warning remain in FleetMap.module.css.
3. When a trip arrives, routeLayer.js draws the two route legs with white outlines. The same coordinates feed utils/map/route.js for interpolation. FleetMap fits the stops and both legs into view. Repeated GPS updates leave the camera and lines alone.
4. driverLayer.js owns the selected vehicle marker and its current progress. It follows the road geometry over 4.9 seconds between observations. Unchanged progress produces no new movement. Reduced motion and delivery use the reported position directly. Cleanup cancels unfinished animation. Switching orders removes the previous overlays and sign-out returns to the empty map.
5. At 8C the pending screen showed only the two stops. Part 8D adds nearby cars.

**Local test results.** All six existing Node tests and the production build passed. A temporary headless Chrome harness compared the 8B and 8C production builds at 1440×900 and 390×844. All 12 screenshot pairs matched exactly across login, login error, registration, empty dashboard, pending and assigned states. Pending had two markers. Assigned had three markers and four SVG paths (two legs with outlines). Pagination, late responses, cancellation and logout checks also passed.

A separate motion-enabled Chrome run used a route turning east then south. The same driver element moved along both segments and reached the delivery pin. Selecting a cancelled order removed the driver and all four paths, leaving the two stops. Logout cleared the stops. The checks used fixed API responses and blank tile responses. Live services and OSRM street rendering were not tested.

**Repeat checks**

1. From IntelliJ's terminal run `cd frontend`, then `npm ci` if dependencies are missing, `npm test` and `npm run build`. Expect six passing tests and a successful bundle.
2. For a live check start the usual Map services, Gateway and OSRM. Run `npm run dev` and open the URL Vite prints. Inspect both desktop and mobile layouts, including the empty login map and the legend.
3. Sign in and create a sample order. Check the A and B pins while pending. When the route arrives, check the truck, pickup and delivery lines and their outlines. Zoom and wait for another GPS report. The marker should move along the road without resetting zoom.
4. Switch to a different order during movement. Check that the old route and vehicle disappear. Reopen a delivered trip to check the final position. Sign out and verify the login map has no order overlays. Stop Vite with Ctrl+C.

### Stage 6 Part 8D — Nearby moving drivers

The user confirmed Part 8C Maven passed (4cca3ed) with CI processing. While “Finding a driver” is visible, small white cars with navy outlines show nearby eligible drivers. Pickup A and delivery B remain above them. The existing assigned truck, routes, sidebar, controls and legend are unchanged. No new dependency, backend endpoint or order action was introduced.

**How it works**

1. CustomerDashboard passes only the selected PENDING order ID without a trip to useDriverCandidates. The hook calls trackingApi.getDriverCandidates immediately through the authenticated API client, then schedules another GET /api/v1/orders/{orderId}/driver-candidates two seconds after each response. The existing tracking poll remains independent.
2. Fleet decides eligibility and returns anonymous per-order marker IDs and approximate coordinates. FleetMap fits the first nonempty set together with the stops unless the customer already dragged or zoomed. Subsequent results leave the camera alone. Markers may overlap if coordinates round to the same point.
3. components/map/layers/candidateLayer.js matches cars by markerId. It adds newcomers, removes absent cars and moves retained cars between reported positions. It uses a shared animation frame loop for 1.5 seconds per short move. Reduced motion or a jump over 250 m places a marker directly at the new point. Unchanged positions stay still. This is straight-line interpolation between rounded observations. Fleet provides no candidate road geometry. Only the assigned trip follows the supplied OSRM route.
4. An empty list or failed request clears the nearby cars. Transient failures retry. HTTP 401, 403, 404 and 409 stop discovery for that selection. Fleet may close discovery before the next tracking response shows the claim. A short gap before the assigned truck appears is possible.
5. Switching orders, leaving PENDING or signing out tears down the layer, pending request, timer and animation. A late response cannot populate a different order. The assigned driver and trip continue using Part 8C.

**Local checks.** Seven Node tests and the Vite production build passed. Headless Chrome at 1440×900 and 390×844 exercised changing candidate sets, same-marker movement, reduced motion, removal on 503 and recovery, closure on 409, the assigned truck and delayed responses after switching orders. For screens without nearby cars, all 12 baseline screenshot pairs matched in a sequential software-rendered comparison after parallel captures showed inconsistent map rasterization. These browser checks used deterministic API fixtures and blank tiles. They did not exercise live Fleet, Kafka or OSRM.

**Repeat checks**

1. In the IntelliJ terminal run `cd frontend`, then `npm ci` if dependencies are missing, `npm test` and `npm run build`. Expect seven passing tests and a successful Vite build.
2. Start the usual Map stack with OSRM, Auth, Order, Fleet, Tracking, Simulation and Gateway. Keep Fleet demo, assignment and GPS workers enabled. Run `npm run dev` and open the printed URL. Sign in as a customer.
3. Open Network tools, filter for driver-candidates and create a sample order. During the 5–15 second Fleet window, expect GET responses for the selected order with markerId, latitude and longitude. A 200 with zero candidates is valid. Repeated positions can occur because GPS updates and rounding are independent of polling.
4. Check small cars on desktop and mobile. Zoom or drag and wait for a new response. The view should stay put. Enable reduced motion to check immediate position changes. Once assigned, nearby cars disappear and only the selected truck and route remain when trip data arrives. An HTTP 409 during handoff is normal.
5. Switch orders or sign out while pending. Verify the previous cars disappear and their requests stop. Stop Vite with Ctrl+C.

Parts 8E and 8F extend this flow with customer cancellation and responsive regression checks.

### Stage 6 Part 8E — Search feedback and customer cancellation

The user confirmed Part 8D Maven passed (232bbcc) and CI was processing. The existing sidebar and map stay in place. Only the pending order receives search feedback and cancellation controls.

1. CustomerDashboard uses useDriverCandidates and searchMessage to distinguish loading, zero candidates, one or more nearby drivers, a temporary outage and a closed search. Empty results keep polling. A failed response removes stale cars. Temporary errors retry. Access errors stop the affected requests and hide the cancel control. A tracking access failure displays “Tracking unavailable”.
2. Discovery HTTP 409 means Fleet closed the search. The dashboard clears the cars and asks useTracking for a fresh snapshot immediately. It can briefly show “Checking the latest order status…” while Order catches up. The actual tracking response determines whether to show the assigned truck, wait for the route or show cancellation.
3. CancelOrder uses the existing sidebar link style and a colocated CSS Module. “Cancel order” opens inline confirmation. “Keep searching” makes no request. “Confirm cancellation” calls orderApi.cancelOrder through the shared client with a bearer token and a bodyless POST /api/v1/orders/{id}/cancel. Selection and duplicate submissions are disabled while the request is in flight.
4. On success useOrders replaces the matching list record. A cancelled selection no longer uses its previous tracking snapshot. Requests and timers stop, the cars disappear and the stop pins remain. Order also returns success for an already cancelled order.
5. If assignment won, the cancellation POST returns 409. Further cancellation attempts are suppressed and tracking refreshes immediately. A timeout or service error leaves the outcome unconfirmed, refreshes tracking and allows another attempt while pending. The browser never declares cancellation based on a failed response.

### Stage 6 Part 8F — Responsive regression and repeatable checks

During search FleetMap allows zoom 11 to fit drivers on opposite sides of the 5 km search radius on narrow phones. It restores the usual minimum of 12 on the next live view. Testing caught a logout crash when zoom was restored after Leaflet teardown. The fix changes the zoom limit only on a mounted map. Confirmation links wrap on narrow screens.

**Run from IntelliJ's terminal** with Node, npm and installed Google Chrome. The new playwright-core dependency is development-only. The browser test intercepts requests to serve the built app, fixed responses and blank street tiles. It requires no backend, account or real order.

```powershell
cd frontend
npm ci
npm test
npm run test:search
```

The final command builds the production bundle and runs scripts/search-regression.mjs. Expect 10 Node tests and PASS for widths 320, 390, 768 and 1440. The script checks confirmation and dismissal, pending cancellation, late responses, an assignment conflict, retry after failure, zero drivers, handoff, unavailable services, access errors, marker visibility and logout. The normal npm test command remains separate from Chrome.

**Local evidence.** All 10 tests, production build and four browser sizes passed. Additional temporary Chrome checks verified normal and reduced-motion candidate updates, movement through a turn and cleanup. Ten screenshot pairs matched the 8D baseline across desktop and mobile for login, login error, registration, empty dashboard and assigned views. The changed pending screen was tested separately. Live Kafka, OSRM and backend integration were not rerun.

**Optional manual live check**

1. Start the normal Map stack with Docker, Kafka, PostgreSQL and OSRM, then Auth, Order, Fleet, Tracking, Simulation and Gateway using the existing profiles. Run `npm run dev` from frontend and open the Vite URL.
2. Sign in and create a sample order. Check the current nearby count. Select “Cancel order” then “Keep searching”. The search should continue. Confirm cancellation on a pending order and check for “Cancelled”, no nearby cars and no further polling for that order.
3. Let another search complete. In Network tools inspect driver-candidates, tracking and cancel requests. A discovery 409 is a normal handoff. If a cancellation loses to assignment, check that the actual assigned status appears. Verify the assigned truck and route when available.
4. Repeat at mobile width. Check that confirmation wraps without horizontal scrolling, zoom out while searching and sign out. The login map should return without a browser error.

Part 9 adds restart recovery. Part 10 verifies concurrent orders through delivery. Ask before further frontend changes.

### Stage 6 Part 9 — Simulation restart recovery

If Simulation stops halfway to a pickup, the next process checks that Fleet still owns the same assignment and continues the saved route. A customer seeing an offline driver still sees only the last reported fix. Restarting cannot turn a private simulated position into a public GPS update. No frontend files changed.

**Where the state lives.** The trip-workers profile uses one Simulation process and a local directory, defaulting to `${user.home}/.fleet/simulation`. Set SIMULATION_STATE_DIR to choose a stable writable directory outside the repository. Do not put these files in Git. They contain coordinates, routes and internal IDs. SimulationStore holds a worker.lock file lock, writes each snapshot to a temporary file, forces its contents to disk and atomically replaces the corresponding JSON file. A second process cannot use the same directory. A corrupt committed snapshot fails startup instead of silently discarding trips.

| File | Contents and timing |
| --- | --- |
| roaming-v1.json | Vehicle positions, activity, cached road legs, elapsed travel, wait and route retry time, claim flags, GPS warmup, offline and recovery timers. RoamingFleet saves after each movement cycle and on normal shutdown. |
| trips-v1.json | DriverAssigned payloads, OSRM geometry, trip timing draws, stable trip and arrival IDs, simulated elapsed time, current leg and wait, private progress, visible snapshot, queued arrivals, finished claims and the latest 100 completed maps. TripWorker saves before returning from assignment consumption, before milestone sends and after active ticks. |

**Recovery flow**

1. Start Fleet first. RoamingFleet reads Fleet's current catalog and restores known drivers. Fleet controls break expiry and availability. An in-flight break request is checked through the new roster. Unfinished routing requests can be requested again. No network futures or process-specific clock epochs are saved.
2. TripWorker compares saved driver/assignment pairs with Fleet's protected active assignment list. It drops inactive claims and reclaims current drivers before starting the roaming clock. Kafka redelivery of the same assignment does not create a second journey.
3. Delivery movement and the simulated pickup wait pause at the saved tick. The new process reconstructs its monotonic clock from elapsed simulated seconds, including a negative leg time for a remaining pickup wait. Roaming road motion also pauses. Real-time idle waits, GPS outages and recovery grace account for time spent stopped. Fleet's break deadline continues independently.
4. For restored active assignments Simulation requests GET /internal/v1/simulation-receipts/{assignmentId} directly from Tracking. The endpoint checks X-Simulation-Key against SIMULATION_CATALOG_KEY and returns accepted milestone event IDs only. It is not exposed through Gateway. The worker skips already accepted pending events. If receipt lookup fails, the same event IDs and original payloads are retried through Kafka. Tracking's processed-event and assignment/milestone uniqueness checks prevent duplicate business effects. Kafka delivery itself may repeat.
5. An offline simulated driver can pass both stops. The saved customer map remains frozen until an acknowledged fresh GPS report. On reconnect, pending arrivals drain pickup first with their original timestamps and measurements. Completed snapshots stay keyed by order even as the driver roams again.

**IntelliJ and local setup**

1. Before the first upgrade, let trips created by the old in-memory worker finish. New checkpoints cannot reconstruct a drive that was never saved. Start Docker Desktop and run `docker compose --profile kafka --profile routing up -d` from the repository root. Use the existing Auth keys, local database settings and JDK 21 configurations.
2. In Run → Edit Configurations, set the same existing SIMULATION_CATALOG_KEY on Map - Tracking, Map - FleetAssignment and Map - Simulation. Tracking still uses its separate TRACKING_SERVICE_KEY for Auth. Keep keys out of the browser. Tracking defaults to http://127.0.0.1:8084 for Simulation calls. Override TRACKING_SERVICE_URL on Simulation if necessary. Use the same SIMULATION_STATE_DIR on every restart of this environment.
3. Build the services, start Auth, Order, Fleet, Tracking, Simulation and Gateway using the existing Map profiles. Keep trip-workers enabled. On a clean database reset or intentional idle redistribution, use a fresh directory only after all active work finishes. Never share state across independent fleets.
4. In Postman use the customer's bearer token on Gateway port 8090. POST /api/v1/orders with the Part 6 sample JSON. Poll GET /api/v1/tracking/{orderId}. Record trip.progress, trip.position, trip.observedAt and the two leg lengths when a route appears. Stop only Simulation and restart the same configuration. Requests may fail while it is down. After startup look for “Resumed assignment” and check that the same route continues. During an outage the public fix remains unchanged until GPS recovers.
5. Check the final status DELIVERED, progress 2, one pickup and one delivery notice in GET /api/v1/inbox/notifications. Restart Simulation again and check that the completed map remains at delivery.

**Repeatable isolated test.** After packaging the executable jars, run this from the repository root with Docker Desktop and local OSRM running. Adjust the Java path as needed.

```powershell
$env:FLEET_E2E_KAFKA_PORT = '29093'
.\infra\stage4-e2e\verify.ps1 -CheckRestart -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

The launcher isolates PostgreSQL, Kafka, six Java services and SIMULATION_STATE_DIR under the test run. It sets a 500 simulated-second pickup wait at 20× to give the restart a 25-second test window. It stops Simulation at accepted pickup, checks protected receipt access, verifies the resumed wait and geometry, waits for delivery, replays arrivals and restarts again. Logs and test snapshots are in target/stage5-e2e/<run-id>. The harness removes its disposable Compose services and volumes.

**Local evidence.** All 53 focused tests passed (43 Simulation, 6 Tracking, 4 event contracts), with zero skipped. Tests included an interrupted replacement, a second writer, rebased route progress, real-time wait and GPS expiry, offline map privacy, deduplication and released assignments. The isolated run for order e01c9e07-2a5f-4795-8f20-b4fd55da4bb8 restored assignment cd435702-dd13-4ff6-906b-3747ac87e70b at progress 1 with one accepted receipt. The driver was released after delivery. Replay left two milestones, two Tracking outbox outcomes, two customer notices and one synthetic summary for 2,392.5 m. A second restart restored the final map. The live run used GPS interruptions disabled. Offline recovery was exercised in automated tests.

**Limits.** This is local single-instance restart recovery. Use persistent storage on the same machine. Loss of the directory, rolling back to an unrelated snapshot or running replicas with independent state is outside this design. A crash can lose movement since the last checkpoint. The two files are independently atomic. Future random roaming choices can differ after a restart.

### Stage 6 Part 10 — Ten simultaneous orders and restart verification

**What the customer gets.** Ten submissions with identical stops create ten distinct orders. Each search can show the same nearby cars. A car is a candidate until Fleet claims it. Once claimed, that driver cannot serve another simultaneous order. With enough eligible drivers, each customer order gets its own trip, pickup notice and delivery notice. With too few drivers, pending orders can keep retrying beyond the initial search deadline. This change adds a repeatable integration test. Production settings and the frontend stay unchanged.

**How to run from IntelliJ**

1. Open the repository root, select JDK 21 and start Docker Desktop. Use the normal local Auth keys in `infra/keys` and the prepared New York graph. Run Maven **clean verify** at the root to package the six Spring Boot jars. If the jars are already current, reuse them. Maven clean removes previous reports under target.
2. In the IntelliJ PowerShell terminal run the commands below. Adjust JavaExe for your JDK. OSRM supplies real road geometry. The Kafka port override avoids conflicts with the default test broker. Keep 15433, 29093, 18080–18085 and 18090 free. Leave other E2E runs stopped.

```powershell
docker compose --profile routing up -d --wait osrm
$env:FLEET_E2E_KAFKA_PORT = '29093'
.\infra\stage4-e2e\verify.ps1 -CheckBurst -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

3. Allow several minutes. The launcher creates disposable PostgreSQL and Kafka instances, runs Auth, Order, Fleet, Gateway, Tracking and Simulation, then registers and logs in a test customer. It uses a private checkpoint directory. No IntelliJ service runs, Vite session or manual Postman calls are needed.
4. Look for both PASS lines, a JSON report and a successful exit. The launcher removes its private services and volumes even on failure. It leaves OSRM running. Inspect the printed run directory under `target/stage5-e2e` before the next clean. Keep logs and snapshots local because they include IDs and coordinates.

**What the test proves**

| Step | Evidence |
| --- | --- |
| GPS outage | Ten of 100 drivers lose GPS for 600 real seconds. The test waits for 90 reporting drivers and ten Fleet fixes older than 90 seconds. It records those IDs before dispatch. |
| Order creation | Ten concurrent authenticated POSTs to `/api/v1/orders` from Grand Central Terminal to the Empire State Building return ten distinct pending IDs. Both dispatch time and the spread of database creation timestamps must be at most two seconds. Response time is reported separately. |
| Discovery and claims | One candidate response must show at least ten options. Ten assignments must be active together, all for different drivers and none in the stale set. Each stored deadline must be 5–15 seconds after Fleet received its request. Equal random draws are valid. Scheduler delay can put a claim slightly past its deadline. Early claims fail. |
| Recovery | The test uses two-second ticks, 20× delivery speed and a 500 simulated-second pickup wait. Once ten trips are saved, it stops only the test Simulation process. On restart it checks each resumed assignment, trip ID, pickup and delivery event IDs and nondecreasing progress. |
| Delivery | Order reaches DELIVERED ten times and Fleet completes ten assignments. The test reads every customer tracking view at progress 2 and verifies one pickup and one delivery notice per order. Tracking must contain 20 milestones and ten distinct simulated order summaries joined to features and outcomes. |

**Reading the reports.** `claims.txt` contains order, driver, assignment, planned seconds, actual seconds from Fleet receipt to claim and a deadline check. `lag.txt` contains Kafka consumer group offsets by partition. `burst-results.json` reports timings, the candidate sample, combined Java working sets before restart, OSRM route requests and summed numeric Kafka lag. Lag is sampled once while roaming continues and can fluctuate. OSRM logs include roaming and other clients using the same server. Memory is sampled once before restart. These local measurements do not establish production capacity.

**Troubleshooting.** For missing reports check Simulation and Tracking logs, then Fleet GPS timestamps. For a claim timeout inspect Fleet and Order logs and the candidate sample. For recovery compare `simulation-before.log`, `simulation-service.log` and the saved trips. For missing route counts check the root Compose OSRM service and request logging. To isolate a failure use the same launcher with one of `-CheckGps`, `-CheckSearch` or `-CheckRestart` in place of `-CheckBurst`.

**First local run (de671e050b).** All ten responses arrived within 715 ms. The sampled search showed 73 candidates. Planned delays ranged from 5 to 14 seconds, with actual Fleet claim times of 5.108–14.235 seconds. All ten trips resumed and completed. The delivery and data checks finished 83.7 seconds after dispatch started. Combined JVM working sets measured 1,364.7 MiB. OSRM logged 39 route requests and all 18 Kafka partition readings across six groups showed zero lag.

**Final script rerun (94837c5c57).** All checks passed again. Dispatch took 15 ms, the creation span was 4 ms and all responses arrived within 811 ms. The sample showed 73 candidates. Fleet claimed drivers after 6.058–15.121 seconds. The latest claim followed its 15-second deadline by 121 ms. Delivery and data checks finished in 86.0 seconds. The report recorded 1,448.6 MiB across six JVMs and 43 OSRM requests over 89.3 seconds. With roaming still active, the final 18 Kafka readings summed to 77 records behind (66 in tracking-reports-v1 and 11 in order-trip-projection-v1). All customer outcomes were verified. This single sample cannot establish whether lag persisted.

**Interview notes.** [Fleet interview problem log](Fleet_Interview_Problem_Log.md) contains the approved Part 8F Leaflet logout case. For every future interview-worthy problem, explain why it belongs and wait for explicit user approval before adding it.

### Stage 6 — Realistic fleet simulation and live driver discovery

The user confirmed Part 1 Maven and GitHub CI passed (1cebebf). The user confirmed Part 2 testing and CI passed (32173d3). The user confirmed Part 3 CI passed (8e038cf). Part 4 passed root Maven and [Backend CI](https://github.com/YashSinha23/fleet-logistics-management-system/actions/runs/51969109989) (2863e41). The user confirmed Part 5 Maven and CI passed (8869f98). Part 6 passed Maven (eeeee78). The user reported CI in progress. The user confirmed Part 7 Maven passed (5e9d962) with CI processing. The user confirmed 8A Maven passed (137e449) with CI processing. Part 8B passed Maven (f1888c9) with CI processing. Part 8C passed Maven (4cca3ed) with CI processing. Part 8D passed Maven (232bbcc) with CI processing. Parts 8E and 8F passed local frontend checks (82021dc), with root verification unconfirmed. Part 9 passed root Maven (3c4fda6) and CI was processing at the last update. Part 10 passed the isolated burst test and root Maven (cc4d78f). GitHub CI was processing at the last update. Ask before further frontend edits.

| Part | Deliverable and acceptance check |
|---|---|
| 1 | Simulation architecture, rules and validated timing configuration. Preserve Stage 5 defaults and separate real time from simulated travel. |
| 2 | Seed 100 drivers across Manhattan zones with reproducible randomness, OSRM checks and initial separation. Provide deliberate redistribution for existing idle demo drivers. Preserve active assignments and order history across restarts. |
| 3 | Continuously roam along cached road geometry. Choose reachable destinations roughly 0.5–2 km away, stagger routing, keep slow calls off the movement loop and interrupt roaming at the current position on assignment. |
| 4 | Independent roaming, waiting, repositioning and break decisions. Start with 55/25/15/5 percent at destination. Breaks and active trips exclude drivers from new jobs. Use a separate roaming speed. |
| 5 | Interrupt GPS independently of motion. Target about 5% interrupted for 2–5 real minutes. Retain last reported map position during loss, preserve 30 s active-trip alerts, 90 s Fleet cutoff and automatic recovery. |
| 6 | Fleet owns H3 indexing and authenticated candidate discovery. Resolution 8 verified locally against 7, 9 and the full scan including boundaries. Keep exact 5 km, freshness, availability and distance ranking. Return anonymous markers only for the owner's pending order. |
| 7 | Locally verified. Persist one random 5–15 real-second deadline per order. Keep PENDING, allow cancellation, recheck the shared candidate query at expiry and atomically reserve the closest eligible driver. Retry if none qualify. No consumer sleeps or early reservation. |
| 8 | 8A pages and CSS Modules, 8B feature APIs and hooks, and 8C map layers verified locally. 8D refreshes nearby cars two seconds after each search response. 8E cancellation and 8F responsive checks passed locally. On assignment show only the selected vehicle and route. Respect GPS loss. |
| 9 | Locally verified. Simulation checkpoints movement, waits, GPS and pending arrivals. Restart reconciles Fleet claims and Tracking receipts. |
| 10 | Locally verified with `-CheckBurst`. Ten orders within two seconds, ten concurrent claims, stale GPS exclusion, restart, 20 notices and ten summaries. Recorded memory, OSRM traffic, Kafka lag and search latency. |

### Stage 6A — Admin-only live fleet map

The approved plan (1A–5A) keeps the existing sidebar and map layout, uses coloured directional vehicle icons, replaces the sidebar with selected driver details, polls every two seconds and provides read-only monitoring with search, filters, routes and follow mode. Keep GPS health separate from driver activity. Use CSS Modules. Ask and wait for explicit approval before editing any frontend file.

| Part | Work | Status |
| --- | --- | --- |
| 1 | Local admin provisioning, authentication and access checks | Maven passed (fd82d7f). GitHub CI was processing at the last update. |
| 2 | Report waiting and repositioning activity and integrate Fleet state | Maven passed (2ab8964). CI was processing at the last update. |
| 3 | Snapshot, statistics and GPS health | Maven passed (b05188a). CI was processing at the last update. |
| 4 | Selected driver and active trip APIs | Maven passed (bea9ad6). CI was processing at the last update. |
| 5 | Role-based navigation and dashboard layout | Locally verified (89f2fd4). Root Maven and CI results unconfirmed. |
| 6 | Vehicle movement and colours | Maven passed. CI was processing at the last update. |
| 7 | Search, filters, selection, routes and follow mode | Maven passed. CI was processing at the last update. |
| 8 | Responsive layout, failure recovery, security and performance checks | Verified locally. Root Maven and CI pending. |

#### Stage 6A Part 1 — Admin access

Auth already stores ADMIN and signs the role into login tokens. Public registration still creates CUSTOMER accounts. The opt-in Auth profile `local-admin` runs LocalAdminProvisioning against the configured Auth database. It normalizes the email, validates registration constraints and hashes the password with the existing encoder. Matching enabled admin credentials are safe to reuse. A different password, disabled account or conflicting role stops setup without overwriting the account. No migration, default password or public promotion API was added.

The browser will eventually send a bearer token to Gateway. Gateway and Fleet independently validate the JWT and require ADMIN for exactly `GET /api/v1/admin/fleet/access`. AdminFleetController returns `{"allowed":true}` with no-store caching. This endpoint exposes no fleet data. Future fleet endpoints must enforce their own permissions at both layers. The login page and customer APIs are unchanged.

**Local verification.** Three LocalAdminProvisioningTests and two GatewaySecurityTests passed with no skips. Isolated run de5826f72a used PostgreSQL, Auth, Gateway and Fleet with signed login tokens. Both access paths returned 401 for missing or invalid credentials, 403 for CUSTOMER, DISPATCHER and an ADMIN POST, and 200 for an ADMIN GET. The same admin logged in again after restarting Auth without the setup profile. Disposable test data was removed. No admin was added to the developer's normal database.

**Repeat the isolated test.** In IntelliJ use JDK 21 and package the services with root Maven clean verify. Start Docker Desktop, keep the existing Auth key pair under infra/keys and leave ports 15433, 18081, 18082 and 18090 free. From the root PowerShell terminal run

```powershell
.\infra\stage4-e2e\verify.ps1 -CheckAdmin -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

Adjust JavaExe for your installation. Expect four PASS lines and exit code 0. The launcher runs [admin-access.ps1](../infra/stage6-e2e/admin-access.ps1) in a temporary Compose project. Only the test fixture changes a customer to DISPATCHER, then logs in again for a new token. Logs remain under `target/stage6a-e2e/<run-id>`. Kafka, OSRM, Order, Tracking, Simulation and Vite are unnecessary for this check.

**Optional persistent local admin in IntelliJ**

1. Start local PostgreSQL with `docker compose up -d --wait postgres`. Open Run → Edit Configurations → AuthServiceApplication. Keep the existing database password and signing key paths. Confirm the target is the local auth_db. The profile writes to whichever database Auth uses.
2. Add `local-admin` to Active profiles for this run only. Under Environment variables set `LOCAL_ADMIN_EMAIL` to an unused local address such as `admin@example.test` and `LOCAL_ADMIN_PASSWORD` to a unique secret of at least 12 characters and at most 72 UTF-8 bytes. Use an unshared configuration. Never commit credentials.
3. Start Auth. Wait for startup to finish and verify login below. If an existing account conflicts, use a fresh address. Stop Auth, remove the profile and both variables, then restart normally. The account remains in PostgreSQL. Removing the profile does not revoke access.
4. Start FleetAssignmentServiceApplication and ApiGatewayApplication using their normal database and JWT settings with no worker profiles. Auth, Fleet and Gateway default to ports 8081, 8082 and 8090.

**Postman checks**

1. POST `http://localhost:8090/api/v1/auth/login` with No Auth and Body → raw → JSON. Use local variables for the credentials.

```json
{"email":"{{adminEmail}}","password":"{{adminPassword}}"}
```

2. Expect 200 and copy `accessToken` into Authorization → Bearer Token for GET `http://localhost:8090/api/v1/admin/fleet/access`. Expect 200 and `{"allowed":true}`. Repeat on port 8082 to check Fleet directly. Use a fresh login if the token expires.
3. Repeat both GETs with No Auth and an invalid token for 401, then with customer and dispatcher tokens for 403. Use the isolated test if no dispatcher exists locally. POST to the same path as admin should return 403. A valid admin GET confirms access only. Use the separate Part 3 endpoint for vehicle data.

#### Stage 6A Part 2 — Driver activity reporting and Fleet state

A stationary driver might be waiting, taking a break or already assigned. Fleet now combines the last reported idle activity with current work and break records. Part 3 reads this view for the admin snapshot. No frontend or customer discovery changes.

1. Simulation's RoamingFleet captures the point, timestamp and idle activity together before handing the report to its asynchronous publisher. DriverReports adds optional `idleActivity` to the existing v1 DriverLocationReported message on `simulation.events.v1`. ROAMING means ordinary idle travel, REPOSITIONING is a deliberate repositioning leg and WAITING is a planned stop. These describe intent, not instantaneous speed. A requested break is not proof of an approved break. Breaks and active trips send no idle label. Offline drivers send no new GPS activity.
2. TrackingListener saves the activity alongside the raw position in `tracking_db.driver_location_reports` (Flyway V4). Its transactional outbox carries the same field on DriverLocationUpdated through `tracking.events.v1`. Missing activity on legacy v1 messages is accepted. There is no second activity stream or extra polling.
3. Fleet's TripProjection stores the activity, timestamp, coordinates and H3 cell together only for a newer simulated fix. A newer unlabelled fix clears the previous idle label. Replayed event IDs and older fixes cannot roll activity back. Fleet V12 adds `driver_locations.idle_activity`, `assignments.pickup_accepted_at` and the `fleet_driver_activity` SQL view.
4. The view includes drivers without locations. An active claim is ASSIGNED until Tracking accepts pickup and Fleet receives DeliveryStarted for that exact active order, assignment and driver. It then reads DELIVERING. DeliveryCompleted releases the driver. With no active assignment, an unexpired Fleet break wins, followed by UNAVAILABLE, the last idle label or UNKNOWN. GPS age remains separate. A driver can be delivering with a stale position.
5. On upgrade, let existing trips finish before switching builds. Previously consumed pickup events are not backfilled. Old positions can have UNKNOWN activity until a new report arrives. Rebuild the shared event contracts and restart all map services together. No database reset is needed.

**Local evidence.** All 24 focused tests passed with zero skips (5 contracts, 11 roaming, 2 trip GPS, 4 Tracking, 2 Fleet). The database tests applied Fleet V12 and Tracking V4 to the local development databases. Isolated run fd32fe776a verified movement, break recovery and all three idle activities across a 100-driver fleet. Order 8d69d7bf-0401-4fd7-a762-ee5057269e63 remained ASSIGNED at physical pickup while Tracking was stopped. After restart a live Fleet query showed 48 ROAMING, 21 REPOSITIONING, 17 WAITING, 9 ON_BREAK, 1 DELIVERING and 4 UNKNOWN. UNKNOWN means no usable idle label, including transitions between a break and the next report. Part 3 should keep these drivers visible and calculate GPS health separately. The driver was released and resumed roaming after delivery. Replay left two notices and one summary, and the completed map stayed at delivery. One unrelated idle route request logged an invalid OSRM response. The scenario completed successfully.

**Repeatable isolated test in IntelliJ**

1. Use JDK 21, Docker Desktop, the existing local Auth keys and the prepared New York graph. Package current jars using root Maven clean verify. In the repository root PowerShell terminal, run

```powershell
docker compose --profile routing up -d --wait osrm
$env:FLEET_E2E_KAFKA_PORT = '29093'
.\infra\stage4-e2e\verify.ps1 -CheckBehaviour -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

2. Adjust the Java path if needed. Keep test ports 15433, 29093, 18080–18085 and 18090 free. The launcher starts six services, disposable PostgreSQL and Kafka, disables GPS interruptions and speeds up idle travel. Allow several minutes for movement, a natural break and a complete delivery. No admin account or frontend is required.
3. Expect all three idle states, 100 drivers, break recovery, a pickup while Tracking is stopped, then recovery, accepted pickup, driver release and resumed roaming. Check for the final Stage 5 trip checks passed message from the shared harness. On failure inspect the printed directory under `target/stage5-e2e`.

**Optional local inspection with Postman and SQL**

1. Start Docker with `docker compose --profile kafka --profile routing up -d`. Use the existing IntelliJ Map configurations for Auth, Order, Fleet, Tracking, Simulation and Gateway with the usual worker profiles and shared keys. Wait for GPS reports.
2. In Postman log in as a CUSTOMER through Gateway and send POST `http://localhost:8090/api/v1/orders` with that bearer token, Body → raw → JSON.

```json
{"pickup":{"address":"Grand Central Terminal","latitude":40.7527,"longitude":-73.9842},"delivery":{"address":"Empire State Building","latitude":40.7484,"longitude":-73.9857}}
```

3. Copy the returned id. Poll GET `http://localhost:8090/api/v1/tracking/{orderId}` with the customer token. In another terminal run `docker compose exec postgres psql -U fleet_admin -d fleet_assignment_db`. Inspect the distribution and the same order, replacing the placeholder.

```sql
SELECT activity, count(*) FROM fleet_driver_activity GROUP BY activity ORDER BY activity;
SELECT a.driver_id, a.status, a.pickup_accepted_at, v.activity, v.recorded_at
FROM assignments a JOIN fleet_driver_activity v USING (driver_id)
WHERE a.order_id = '<order-id>';
```

4. Repeat the last query with `\watch 2`. The row appears after assignment, progresses to DELIVERING after pickup acceptance and shows a completed assignment with the driver's current activity after release. Short transitions can occur between samples. Stop with Ctrl+C and exit psql with `\q`. The existing admin access probe still returns only permission confirmation.

#### Stage 6A Part 3 — Admin fleet snapshot

GET `/api/v1/admin/fleet` requires ADMIN at both Gateway and Fleet. The existing `/access` probe still works. AdminFleetController returns a read-only response with Cache-Control set to no-store. FleetSnapshotReader uses one PostgreSQL statement against fleet_driver_activity, drivers and vehicles. The database statement timestamp provides a common `asOf` even for an empty fleet. No new migration, Kafka topic or frontend code.

The response contains `totalDrivers`, `byActivity`, `byGpsHealth` and `drivers` ordered by driver UUID. Each row has driverId, displayName, optional vehicleType, activity, gpsHealth and a nullable position (latitude, longitude, recordedAt). Each set of counts independently sums to the fleet size, including zero buckets. Missing vehicles or positions do not remove drivers. No customer details or route geometry are returned.

| GPS health | Rule and intended map behaviour |
| --- | --- |
| FRESH | ASSIGNED and DELIVERING require a fix younger than 30 seconds. Other activities use Fleet's inclusive 90-second window. |
| STALE | Older fixes, including exactly 30 seconds on active trips, retain their last coordinates and timestamp. Freeze the marker and keep the work status. |
| NO_POSITION | Missing or future-dated fix. Keep the list entry with null position and omit the marker. |

Health measures the age of the latest Fleet fix. Tracking's dispatcher alert also considers assignment start, a grace period and accepted delivery. A stale reading does not guarantee an open alert. Activity UNKNOWN can coexist with fresh GPS.

**Local evidence.** All six focused tests passed (three snapshot tests and three Gateway cases). Isolated run 41f0ae79bc checked signed tokens through Gateway and directly at Fleet. Both returned 401 for absent or invalid credentials, 403 for CUSTOMER, DISPATCHER and admin POST, and 200 for admin GET on an empty fleet. A controlled 100-driver database fixture returned 96 FRESH, 2 STALE and 2 NO_POSITION. Activity counts were 96 WAITING, 2 UNKNOWN, 1 ON_BREAK and 1 DELIVERING. A stale delivery retained its point and a fresh unknown driver remained visible. See the approved [interview case](Fleet_Interview_Problem_Log.md#stage-6a-part-3--counting-work-and-gps-health-separately).

**Repeat the isolated test.** Package the affected services with JDK 21 using root Maven clean verify. With Docker Desktop running, the existing Auth keys and ports 15433, 18081, 18082 and 18090 free, run from the IntelliJ PowerShell terminal

```powershell
.\infra\stage4-e2e\verify.ps1 -CheckAdmin -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
```

Adjust JavaExe for your JDK. Expect four PASS messages and exit code 0. This test creates temporary credentials and a private PostgreSQL database, starts Auth, Fleet and Gateway, repeats login after restarting Auth, then tests snapshot data. It cleans up its own containers and volumes. Logs are under `target/stage6a-e2e`. The snapshot fixture does not require live movement or routing.

**IntelliJ and Postman with your normal fleet**

1. Start Docker with `docker compose --profile kafka --profile routing up -d`. Run the existing Map configurations for Auth, Order, Fleet, Tracking, Simulation and Gateway. Keep the normal worker profiles and existing keys. You only need the setup profile when initially creating an admin.
2. POST `http://localhost:8090/api/v1/auth/login` with No Auth and raw JSON `{"email":"{{adminEmail}}","password":"{{adminPassword}}"}`. Keep the Postman variables private. Copy accessToken.
3. GET `http://localhost:8090/api/v1/admin/fleet` using Bearer Token. Expect 200. Check totalDrivers against the array length and each breakdown separately. Send again after a few seconds. Compare recordedAt and position for a moving driver using the same driverId. The actual fleet size and distribution depend on your database.
4. Repeat on Fleet port 8082. Try No Auth (401) and a customer or dispatcher token (403). If a valid admin sees zero drivers, check Fleet's demo profile and database. If positions stop updating, inspect Simulation, Kafka and Tracking before treating every vehicle as offline. The endpoint reads the latest stored state on each request. Two-second UI polling is planned for a later frontend part.

#### Stage 6A Part 4 — Selected driver and active trip

Both endpoints require ADMIN at Gateway and Fleet. Responses use Cache-Control no-store. No schema, event, customer API or frontend change. The fleet overview still runs independently of Order and Simulation.

| GET path under `/api/v1/admin/fleet` | Response |
| --- | --- |
| `/drivers/{driverId}` | One driver's snapshot fields under driver, asOf, optional registrationCode, available, breakUntil and optional assignment (assignmentId, orderId, assignedAt, pickupAcceptedAt). Availability checks the operator flag, break and active work. GPS freshness and pickup distance can still prevent dispatch. |
| `/drivers/{driverId}/trip` | driverId, assignment, stops (pickup and delivery address and coordinates), routeStatus and optional route (toPickup, toDelivery, roadMeters, position, progress, observedAt). Progress 0–1 covers pickup and 1–2 covers delivery. |

AdminTripReader reads the active assignment from Fleet. Order's internal stops endpoint verifies the forwarded admin token and matches driver, assignment and order against an ASSIGNED or IN_TRANSIT row. It returns no customer identity. Simulation's internal route endpoint requires X-Simulation-Key and checks the same three identifiers against TripWorker. It reads only TripMap's active, published snapshot. During GPS loss this preserves the last visible position. Neither internal path is routed through Gateway. Fleet rechecks assignment ownership after the HTTP calls without holding a database transaction open.

| Result | Meaning and future UI handling |
| --- | --- |
| 200 READY | Show both route legs. GPS freshness still comes from driver details. |
| 200 PENDING | The order projection or first visible route has not caught up. Keep the selection and refresh. Stops may be null. |
| 200 UNAVAILABLE | Stops are available but Simulation failed or its key is missing. Clear route geometry. |
| 204 | Known driver with no current assignment. Clear all trip details. |
| 404 | Unknown driver UUID. Refresh the fleet list. |
| 409 | Assignment changed during lookup. Discard the response and request current details again. |
| 503 | Fleet could not read Order. Keep driver details available separately. |

**Local evidence.** Isolated admin run b1251bd1cd verified 401/403 restrictions at Gateway and Fleet, missing driver 404, idle details, 204 and the 100-driver snapshot. Run 3234eaa671 used real Kafka, PostgreSQL, six Java services and OSRM. At pickup for order 790e8bd2-1df5-4864-ba04-fdf6073ec8cb both addresses matched and both leg point counts agreed with customer tracking. Anonymous internal route access was denied. Route status changed from READY to UNAVAILABLE and back to READY across a Simulation restart. After the 2,392.5 m trip, the driver's assignment cleared, the admin trip returned 204 and the customer's completed map survived a second restart. Replay left two notices and one summary. All 13 focused tests passed (5 Gateway, 3 snapshot, 3 trip reader, 2 Simulation GPS), including a simulated assignment change during the request.

**IntelliJ and Postman verification**

1. Build current jars with JDK 21 and root Maven clean verify. Start Docker Desktop and run `docker compose --profile kafka --profile routing up -d`. Start Auth, Order, Fleet, Tracking, Simulation and Gateway with the existing Map profiles. Use the normal Auth profile. Fleet and Simulation need the same SIMULATION_CATALOG_KEY. Fleet defaults to ORDER_SERVICE_URL http://127.0.0.1:8080 and SIMULATION_SERVICE_URL http://127.0.0.1:8085. Keep service keys out of Postman.
2. In Postman log in via POST `http://localhost:8090/api/v1/auth/login` with raw JSON `{"email":"{{adminEmail}}","password":"{{adminPassword}}"}`. Set Bearer Token to the returned accessToken. GET `http://localhost:8090/api/v1/admin/fleet` and save a driver's UUID as driverId.
3. GET `http://localhost:8090/api/v1/admin/fleet/drivers/{{driverId}}` and compare GPS and activity with the snapshot. For an idle driver expect null assignment. GET the same URL with `/trip` appended. Expect 204 with no JSON body.
4. With a separate customer token create the sample order in Part 2. Refresh the admin snapshot and select an ASSIGNED or DELIVERING driver. Check assignment.orderId matches your order. Refresh both detail requests. Check the addresses, pickup and delivery geometry and observedAt. After release expect 204 unless the driver already has another order. A customer token on the admin paths must get 403.
5. To reproduce the automated checks use the following commands sequentially from the root PowerShell terminal. Adjust the JDK path. Keep local Auth keys available, the prepared OSRM graph running and ports 15433, 29093, 18080–18085 and 18090 free.

```powershell
$java = "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
.\infra\stage4-e2e\verify.ps1 -CheckAdmin -JavaExe $java
$env:FLEET_E2E_KAFKA_PORT = '29093'
.\infra\stage4-e2e\verify.ps1 -CheckRestart -JavaExe $java
```

The first command scenario checks security and idle drivers. The second uses a temporary admin in the isolated database and stops only its own Simulation process twice. Expect both to exit successfully. Logs are under target/stage6a-e2e and target/stage5-e2e respectively.

#### Stage 6A Part 5 — Role-based navigation and admin layout

The owner approved Part 5 and subsequently Part 6. The existing login and customer designs remain unchanged. App renders AdminFleetDashboard for ADMIN and CustomerDashboard for CUSTOMER. useAuth stores the token and screen role in memory. dashboardRole reads the JWT role solely to choose the screen. Gateway and Fleet still verify signed tokens and enforce permissions. Unsupported roles including DISPATCHER and unreadable tokens stay at sign-in with an explanation and no dashboard requests. Reloading the page requires signing in again.

The admin page reuses Header, Sidebar and FleetMap in overview mode with a wider Manhattan street view and no customer delivery legend. AdminFleetDashboard.module.css styles the activity breakdown, GPS totals and scrollable driver list. Drivers without a usable position remain listed. Part 6 adds vehicle markers. Part 7 adds the approved selection controls.

useAdminFleet requests GET /api/v1/admin/fleet immediately, then waits two seconds after each response before the next request. The sidebar displays the server snapshot time. A temporary failure retains the previous snapshot with a retry warning. A 401 or 403 clears fleet data and stops polling. Sign out aborts the current request, cancels the timer and returns to login. No driver detail or route polling starts in this part.

**Local evidence.** Production build and 12 Node tests passed. Customer search and admin browser regression suites passed in Chrome at 320, 390, 768 and 1440 px. Admin checks included unsupported login, 100 rows, temporary failure, recovery to an empty fleet, session expiry, denied access and polling cleanup. Isolated run 6f28797f6c used the production UI, real Auth, Gateway, Fleet and PostgreSQL with controlled data. Signed admin login, 100 rows, 96 fresh and two stale GPS labels, a second successful snapshot request and sign-out passed. Browser tests used blank tiles. Live OSRM rendering and roaming were outside this run.

**IntelliJ and browser verification**

1. Open the frontend directory in IntelliJ's terminal with Node, npm and installed Chrome. Run the following commands in order. The production browser tests intercept requests with fixed data and blank tiles. They require no personal account.

```powershell
cd frontend
npm ci
npm test
npm run test:search
npm run test:admin
```

2. For a signed login test, keep the production bundle from the previous step. Return to the repository root with Docker Desktop running, current JDK 21 jars, local Auth keys and free ports 15433, 18081, 18082 and 18090. Adjust JavaExe as needed.

```powershell
cd ..
$env:FLEET_E2E_ADMIN_UI = '1'
try {
    .\infra\stage4-e2e\verify.ps1 -CheckAdmin -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
} finally {
    Remove-Item Env:FLEET_E2E_ADMIN_UI -ErrorAction SilentlyContinue
}
```

The opt-in step passes a disposable admin account through standard input to admin-live.mjs. It serves the production files inside Chrome, uses the real local Gateway for API calls and supplies blank street tiles. Without the flag -CheckAdmin keeps its backend-only behavior.

3. For the normal moving fleet, run `docker compose --profile kafka --profile routing up -d` at the root. Start your existing IntelliJ Map configurations for Auth, Order, Fleet, Tracking, Simulation and Gateway. Use regular Auth if the admin already exists. Run `npm run dev` in frontend and open the Vite URL.
4. Sign in with your existing admin account. Check activity totals, GPS totals, timestamp, driver rows and the Manhattan street map. In Network tools verify only the fleet snapshot is polled and no customer orders are requested. Pan or zoom and wait for a refresh. The map should keep its view. Sign out and verify polling stops. Sign back in as a customer and verify the original delivery dashboard.

#### Stage 6A Part 6 — Moving vehicles on the admin map

The approved change reuses the Part 5 snapshot. AdminFleetDashboard passes drivers to FleetMap in overview mode. The adminVehicleLayer keeps one Leaflet marker per driver UUID, fits the first usable fleet once and respects manual panning and zooming. A fresh snapshot updates existing markers and removes missing drivers or unusable positions. Sign-out cancels animation and removes the layer. No per-driver HTTP requests or new backend endpoints.

Activity colours match the sidebar dots. Roaming is teal, waiting green, repositioning blue, assigned orange, delivering gold, on break purple, unavailable maroon and unknown slate. Stale GPS adds a grey badge without replacing the activity colour. Marker titles include name, activity and GPS health. Missing or invalid positions stay list-only.

The direction is inferred from successive nearby fresh fixes. The first icon has a neutral upright orientation. A shared animation frame interpolates for 1.5 seconds across a positive interval of at most 10 seconds and a distance of at most 250 metres. Reduced motion, GPS recovery and larger gaps use immediate updates. A stale driver remains at the reported last point. These short straight segments can cut corners between fixes. This overview does not predict positions or request road geometry. Overlapping markers can be separated by zooming when positions differ.

**Local evidence.** Production build and 15 Node tests passed. Chrome admin and customer checks passed at 320, 390, 768 and 1440 px. Controlled GPS updates exercised heading, activity change, normal and reduced motion, stale position, retry, empty fleet, access loss and sign-out. Isolated signed-login run 1fb2a1e8c7 verified 100 rows, 98 markers including two stale vehicles, and two list-only drivers using real Auth, Gateway, Fleet and PostgreSQL. The test fixture used fixed coordinates and blank tiles. Movement was tested separately with scripted updates.

**Repeat verification**

1. Follow the Part 5 commands above for `npm test`, `npm run test:admin`, `npm run test:search` and the optional signed `-CheckAdmin` run with FLEET_E2E_ADMIN_UI set to 1. The live browser script now checks marker counts in addition to sidebar counts.
2. For real movement, use the Part 5 IntelliJ Map configurations and Vite. If the services are already running, sign in as admin and refresh once. Zoom into a moving vehicle. New reports may arrive less often than the two-second dashboard refresh. The camera should stay put and cars should turn when a new direction is available.
3. Check a grey badge against its stale GPS label, confirm drivers without positions remain listed, then sign out. Sign in as a customer and check that the admin vehicles and counts are gone. See Part 7 for selection and follow controls.

#### Stage 6A Part 7 — Search, selection, routes and follow mode

The existing sidebar now searches by partial driver name or UUID, ignoring case. Activity and GPS filters apply together to the list and map. The headline counts remain fleet-wide. Fit fleet frames matching usable points. A list row or vehicle opens DriverDetails in place, centres the vehicle if located and dims other vehicles. Selection survives activity changes even when the driver stops matching. Back to fleet restores the filters and fits the current results.

useSelectedDriver reads only the selected driver's details and requests the trip only for an active assignment. It waits two seconds after the previous cycle completes. Selection changes and unmount cancel requests and timers. The UI checks the selected driver, assignment and order before rendering a route. An empty 204 or conflict 409 clears old work and triggers another read. The shared API client accepts 204 without parsing an empty JSON body. Missing or denied driver reads stop the detail loop.

Show route fits pickup A, delivery B and both coloured OSRM legs. Hide route removes them. Follow driver centres on fresh fleet fixes. Manual dragging, leaving the details view or losing fresh GPS stops follow. The map scrolls into view on phones when showing a route or following. Missing positions remain selectable from the list. Stops remain readable during a Simulation outage when Order is available. No backend endpoint or customer design changes.

**Local evidence.** All 18 Node tests, the production build and Chrome customer, admin and selection tests passed at 320, 390, 768 and 1440 px. Controlled cases covered filters, a selection leaving its filter, marker and list actions, route toggling, manual drag, follow, stale GPS, delivery and switching drivers during a delayed trip response. A phone-width drag check caught an offscreen map and passed after the scroll correction. Signed fixture bcce0c7c2c verified the 100-driver list, filtering and idle details without a position. Run 5e21552c27 used real Kafka, PostgreSQL, OSRM and six services. Chrome selected the assigned driver by UUID, displayed both addresses and road legs, and enabled follow after Simulation recovery. The API returned 204 after delivery and the customer's completed map survived a second restart. The signed browser tests used blank base tiles.

**IntelliJ and manual testing**

1. Start Docker Desktop. From the root run `docker compose --profile kafka --profile routing up -d`. Start the normal Auth, Order, Fleet, Tracking, Simulation and Gateway Map configurations from Part 4. If already running on current builds, leave them running. Run `npm run dev` in frontend. Sign in as admin on the Vite URL.
2. Search by name and then part of a driver ID. Combine activity and GPS filters, try an empty result and clear the filters. Fit fleet should frame the matching points. Select a marker or a list entry. Verify vehicle, registration, availability and GPS time. A driver without a position has no follow action enabled.
3. In a private window sign in as a customer and create the sample order. In the admin window select the assigned driver, confirm the order prefix, pickup and destination, then show and hide the route. Follow the driver, drag to stop, and switch to another driver. Return to the first driver after delivery to verify that the old route clears. Back to fleet should restore the filters. Sign out and confirm polling stops.
4. For automated checks run `npm ci`, `npm test`, `npm run test:search` and `npm run test:admin` in frontend with Chrome installed. The last script includes selection-regression.mjs. For signed checks use packaged JDK 21 jars, the local keys, Docker and prepared OSRM with the isolated test ports free. From the repository root run

```powershell
$java = "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
$env:FLEET_E2E_ADMIN_UI = '1'
$env:FLEET_E2E_KAFKA_PORT = '29093'
try {
    .\infra\stage4-e2e\verify.ps1 -CheckAdmin -JavaExe $java
    .\infra\stage4-e2e\verify.ps1 -CheckRestart -JavaExe $java
} finally {
    Remove-Item Env:FLEET_E2E_ADMIN_UI
}
```

The first scenario uses fixed fleet data. The second opens the admin UI during the simulated pickup wait after restart. Both use temporary accounts and stop only their own services.

#### Stage 6A Part 8 — Dashboard recovery and verification

The existing dashboard has two polling loops. A 401 or 403 from the snapshot, driver or trip now ends both. AdminFleetDashboard passes useAdminFleet's denyAccess callback to useSelectedDriver. It aborts the snapshot request and clears the fleet, which removes the selection, stops follow and removes the route. A queued refresh checks cancellation before fetching. The error and Sign out remain available. Sign out and sign back in to resume.

A temporary snapshot failure keeps the last successful snapshot with a warning. A trip 503 hides the route and stops until a matching trip returns. Both loops retry two seconds after a transient failure. A missing driver (404) stops only the detail loop.

**Local results.** All 18 Node tests and the Vite production build passed. Chrome checked the customer flow, overview and selection at widths of 320, 390, 768 and 1440 px. At 320 and 1440 px the selection fixture also recovered from a trip 503, then held a fleet response across a driver 401 or trip 403. Releasing it restored no markers, route, names or addresses and triggered no further requests over 2.5 seconds.

Signed run 963e28967a verified Gateway and Fleet role restrictions, read-only access and login after bootstrap removal. Five successive snapshots each returned 23,280 decoded bytes and took 48, 45, 32, 25 and 26 ms in Chrome (median 32 ms). Each updated timestamp had 100 rows and 98 markers, including two stale vehicles. Two drivers lacked positions. These local HTTP timings exclude rendering. The fixture used fixed positions and blank tiles. It measures neither animation speed nor production capacity.

**Repeat the checks**

1. With dependencies and Chrome installed, open PowerShell at the repository root. Run the following commands to test the helpers and both dashboards. The browser suites build the production bundle and simulate API responses.

```powershell
Set-Location frontend
npm test
npm run test:admin
npm run test:search
Set-Location ..
```

2. With Docker Desktop running and service jars built, run the signed check from the root. Adjust the Java 21 path if needed. This uses disposable accounts and PostgreSQL and prints the five samples. Expect anonymous and invalid credentials to fail, CUSTOMER and DISPATCHER reads to fail, ADMIN reads to succeed and admin writes to fail.

```powershell
$env:FLEET_E2E_ADMIN_UI = '1'
try {
    & .\infra\stage4-e2e\verify.ps1 -CheckAdmin -JavaExe "$HOME/.jdks/openjdk-21.0.2/bin/java.exe"
} finally {
    Remove-Item Env:FLEET_E2E_ADMIN_UI
}
```

3. For a manual check, run the usual local stack and Vite, sign in as ADMIN and select a vehicle. In Chrome DevTools Network, switch to Offline for a polling cycle. Expect a retry warning. Restore network access and watch the timestamp resume after returning to the overview. Sign out and log in as a customer. Confirm the delivery view opens without fleet controls. The automated selection fixture covers denial and delayed responses without changing account permissions.

#### Mobile admin map and stats card

At widths up to 750 px the admin dashboard divides the area below the brand header equally. A quick downward swipe on the map opens a full-screen map. Swipe up there to restore the card or tap a vehicle to open that driver's details in the lower half. Use slower or diagonal drags to pan. A vertical swipe can also move the underlying Leaflet map.

Swipe up from the handle or Fleet overview header, or tap the handle, for full-screen stats. Swiping the contents scrolls inside the card in either view without resizing it. Fleet overview and Sign out stay fixed above one scrolling area for counts, filters and drivers. Search keeps stats expanded. Swipe down on the header or tap the handle to return to split view. Fit fleet, Follow driver and Show route also reveal the map. The slide takes 280 ms unless reduced motion is enabled.

AdminFleetDashboard uses the shared useMapSheet for touch handling and CSS Modules for layout. The map stays mounted and Leaflet preserves the centre during admin resizing. To repeat the Chrome touch check, run `npm run test:admin` in frontend. The 390 × 650 emulation verified map expansion and restoration, full stats, pinned header during scrolling, filtering and tapping a driver to reopen details. The browser fixture uses simulated API responses. Physical phone and Safari behaviour remain unverified.

**Map requirements.** The user wants a signed-in ADMIN to see the entire fleet together on a live map, including assigned, waiting, repositioning, on-break and stale vehicles. Distinguish stale last-known points and list drivers without usable positions. Use the authenticated Gateway and backend ADMIN authorization. Never expose internal service keys to the browser. Verify anonymous access returns 401 and CUSTOMER and DISPATCHER return 403 even via direct API calls. Keep customer discovery limited to eligible nearby candidates for the customer's pending order. Request explicit frontend approval before editing the UI. Existing stage numbers stay unchanged.

## Stage 7 Part 1 — Customer profile storage

Auth owns the name in auth_db. Flyway applies V2__add_customer_full_name.sql after V1. The nullable users.full_name column stores up to 150 characters. NULL means no name supplied. The ck_users_full_name_nonblank constraint rejects empty strings and values consisting only of PostgreSQL whitespace. UserAccount.getFullName() reads the JPA mapping. No phone, completion flag, backfill, JWT or API changes.

An existing customer can still sign in without a name. As of 7.2, public registration requires a name. Existing customers must complete missing details before booking. Admin and dispatcher onboarding stays unchanged (R24–R27, R39).

**Local verification.** With Java 21, Compose PostgreSQL, local credentials and Auth keys, run `mvn -pl services/auth-service test` from the repository root. All 11 tests passed with zero failures, errors or skips. CustomerProfileTests creates a disposable schema, applies V1, inserts all three roles, upgrades to V2, compares every original field and checks that a repeat migration applies nothing. The test drops its schema afterward. Transactional cases cover NULL, a 150-character international name, 151 characters, empty strings, spaces and mixed whitespace. Existing Auth flow and admin tests passed. Local auth_db retains V2. Root verification passed at 5c78c06. CI was processing.

## Stage 7 Part 2 — Customer registration

RegisterRequest strips outer whitespace from fullName before @NotBlank and @Size(max = 150) validation. RegistrationService passes it to UserAccount for storage in auth_db.users.full_name. Existing accounts retain nullable names. LocalAdminProvisioning validates its own credentials without a customer name. No new migration or token changes. The four Stage 4 and 6 PowerShell registration calls add a name only to signup.

**Manual check.** Start Compose PostgreSQL, Auth with local keys and database credentials, then Gateway. In Postman use No Auth, raw JSON and Content-Type application/json. POST http://127.0.0.1:8090/api/v1/auth/register with a fresh test email.

```json
{"fullName":"  María Rivera  ","email":"s7p2@example.test","password":"ExamplePassphrase123!"}
```

Expect 201 with id, normalized email, CUSTOMER role and the session fields described in 7.3. Check the trimmed name with `SELECT full_name, role FROM users WHERE email = 's7p2@example.test';` in auth_db. Repeat for 409. Omit fullName or use null, blank or 151 letters with a fresh email for 400 and no row. POST /api/v1/auth/login with only email and password for 200 and a token. Manual registration persists a customer. Automated tests roll back.

The updated signup form is covered under 7.3.

**Evidence.** Owner confirmed 7.1 root Maven passed and pushed 5c78c06. CI was processing. For 7.2, Java 21 offline Auth module tests passed 17/17, including six CustomerRegistrationTests using MockMvc with Spring Security and PostgreSQL. These cover invalid names, trimmed international input at the limit, duplicate protection and attempted role selection. Four edited scripts passed syntax checks. Gateway and full end-to-end runs were not performed. Root Maven passed for 7.2. CI was processing.

## Stage 7 Part 3 — Automatic sign-in API

RegistrationService saves the customer and calls JwtTokenService.issue in one transaction. If signing fails, the insert rolls back so the email remains available. A lost response after commit is different. Use normal login if the account already exists. RegisterResponse retains id, email and role and adds accessToken, tokenType (Bearer) and expiresAt. The signed customer JWT has the same 30-minute lifetime as login. No second password submission is needed.

**Check through Gateway.** Start PostgreSQL and Kafka, Auth with local keys, Order and Gateway. Repeat the 7.2 Postman example with a new test email. From the 201 response use accessToken directly as the Bearer token on GET http://127.0.0.1:8090/api/v1/orders/health before any login. Expect 200, then 401 with No Auth. Duplicate and invalid signup requests return 409 and 400 respectively without a token. Clear the local token after testing. Manual registration persists an account.

**Verification.** Owner confirmed 7.2 root Maven passed and pushed 365d18a. CI was processing. For 7.3, Java 21 offline Auth tests passed 19/19 with PostgreSQL. CustomerRegistrationTests covers the response and error paths. AuthFlowTests verifies the signup JWT against the published key without logging in, including identity, role, expiry and signature tampering. RegistrationRollbackTests simulates an encoder failure and checks that the email is unused. Live Gateway verification, root Maven and CI are unconfirmed for 7.3.

**React signup (R34).** Login.jsx adds full name only during signup, trims it, limits it to 150 characters and checks password length (12 characters minimum, 72 UTF-8 bytes maximum). Both modes support Show/Hide. authApi.js uses the token returned by the selected endpoint. useAuth keeps it in memory and opens the existing tracker for customers. Home and Book Delivery navigation (R35, R76) is pending.

**Browser verification.** From frontend run `npm test`, `npm run build` and `node scripts/signup-regression.mjs` with Chrome installed. All 18 unit tests and the build passed. Intercepted browser tests at 360 and 1280 pixels covered invalid input, duplicate email, retry, bearer use on orders, no extra login and logout. Existing search, admin and selection scripts passed. No live browser-to-Gateway run was performed.

**Manual check.** With the updated Auth, Gateway, Order and local Compose services running, run `npm run dev` from frontend. Open the printed URL and choose Create a customer account. Use a fresh test email and valid name and password. In DevTools Network expect one registration POST (201), then authorized orders (200) without a login POST. Sign out and sign back in with email and password only. A duplicate signup should show the existing-email message. Sign out and stop Vite with Ctrl+C. The test account remains in auth_db.

## Stage 7 Part 4 — Customer profile API

Owner confirmed signup worked after restarting Auth. Restart both Auth and Gateway after 7.4. Old running instances can keep serving the prior contract even after recompilation.

GatewaySecurityConfig and AuthSecurityConfig restrict GET and PATCH /api/v1/auth/me to CUSTOMER. Auth uses the existing Spring OAuth2 resource server stack with its local RSA public key, issuer and audience (AuthJwtConfig). CustomerProfileController resolves the signed subject, checks current role and enabled status, and returns id, email, fullName and (from 7.5) profileComplete. A legacy customer may have a null name. UserAccount.rename updates the name and updated_at only when the trimmed value changes. Hibernate dynamic updates limit writes to changed fields. No schema change. Other supplied fields cannot change ownership, role, email or password. The React Account page uses this API from 7.8.

**Postman check.** Start local PostgreSQL, Auth with its existing credentials and keys, then Gateway. Use -Duser.timezone=UTC in the Java VM options if PostgreSQL rejects Asia/Calcutta. POST http://localhost:8090/api/v1/auth/login with No Auth and raw JSON containing an existing customer email and password. Copy accessToken from the 200 response. Use Bearer Token on GET http://localhost:8090/api/v1/auth/me and save the original name. Expect 200 and your own profile. PATCH the same URL with Content-Type application/json and `{"fullName":"  María Rivera  "}`. Expect 200 and the trimmed name. GET again to confirm persistence. Blank, missing, null and over-150 names return 400. No token returns 401 and admin or dispatcher tokens return 403. Restore the original nonblank name with PATCH or use a disposable account. Clear the local token.

**Evidence.** Java 21 offline package for Auth and Gateway passed 24 Auth and 7 Gateway tests, including ProfileApiTests and GatewaySecurityTests. With UTC, isolated HTTP checks on ports 18481 and 18490 passed registration, authenticated read, rename, read-back, anonymous 401 and blank-name 400. The disposable schema was dropped and temporary services stopped. Owner confirmed root clean verify passed through 7.4, committed and pushed 96b5a22. GitHub CI was processing.

## Stage 7 Part 5 — Existing customer onboarding (R26)

GET and PATCH /api/v1/auth/me now return profileComplete alongside id, email and fullName. CustomerProfileController derives it from a nonblank saved name. No column, backfill or JWT change. Older accounts can sign in, inspect orders and cancel eligible orders while incomplete. Only new booking requires completion.

OrderController calls BookingProfileCheck before the order and outbox transaction. It sends the caller's bearer token to Auth at AUTH_SERVICE_URL (default http://127.0.0.1:8081) on every creation attempt. Only the matching id and completion flag are used. A false flag returns 409 with code PROFILE_INCOMPLETE. Auth 401/403 are preserved. An unavailable Auth service, mismatched identity or missing flag returns 503. Connection and read timeouts are 1.5 and 2.5 seconds. Restart updated Auth before Order. Old Auth instances lack the new flag.

**Manual check.** Start PostgreSQL, Auth, Order and Gateway with existing settings. For a local isolated test leave the Order publisher off. In Postman use http://localhost:8090/api/v1 and raw application/json. POST /auth/login with No Auth and the email and password of a disposable legacy customer missing a name. Use its 200 accessToken as Bearer for every subsequent request. GET /auth/me should show false. GET /orders should return 200. POST /orders with this body.

```json
{"pickup":{"address":"Midtown","latitude":40.753,"longitude":-73.984},"delivery":{"address":"Chelsea","latitude":40.745,"longitude":-73.995}}
```

Expect 409 PROFILE_INCOMPLETE and an unchanged list. PATCH /auth/me with `{"fullName":"   "}` should return 400. With `{"fullName":"María Rivera"}` expect 200 and true. Repeat the POST without signing in again for 201. No bearer should return 401. Manual completion and a successful order persist. Cancel a pending test via POST /orders/{id}/cancel with no body. Clear the token and restore usual profiles.

**Evidence.** Offline Java 21 package passed 24 Auth, 17 Order and 5 event contract tests. ProfileApiTests and OrderApiIntegrationTests cover the flag, malformed or mismatched responses and retry. A live isolated Gateway, Auth and Order run used two disposable PostgreSQL schemas with UTC and publishing disabled. Verified legacy login and list, 409 with zero orders and outbox rows, PATCH then 201 with the same token and exactly one order and one outbox row. Stopping test Auth produced 503 without more writes. Test processes stopped and schemas removed. Commit 1953616 is on main. Owner Maven and CI results for 7.5 are unconfirmed.

**Integrated in 7.8.** The client handles PROFILE_INCOMPLETE separately and keeps existing orders accessible.

## Stage 7 Part 6 — Protected routes and Home redirect

App.jsx uses React Router BrowserRouter. Signed-out visitors see /login or /register. Opening a protected or unknown URL without a session replaces it with /login. Successful customer authentication goes through /home to /book (R76). Admins use /admin/fleet. Wrong-role and unknown paths go to the current role's landing page. These checks choose screens. Gateway and backend authorization still protect the data.

In 7.6, /book and /orders shared the existing dashboard. useOrders.js puts the selection in /orders/:orderId and preserves pagination in ?page=. Back and Forward restore selection. The 7.6 Account redirect was replaced with a read-only summary in 7.7. Future hosting must serve index.html for browser routes while preserving API and tile proxy paths.

useAuth.js retains the session only in memory. A full reload or a new tab requires login. JWT expiry or a 401 for the current bearer clears the session, unmounts the dashboard and stops polling. A 403 retains the session. FleetMap resets its empty view without animation to prevent an outstanding Leaflet zoom during route teardown.

**Local evidence.** From frontend run npm ci if dependencies are missing, then npm test and npm run test:routing. The 18 Node tests and Vite build passed. Vite ignored a React Router use-client directive. The first phone run exposed a Leaflet reset error. After the fix the routing script passed twice at 360 and 1280 pixels using real Chrome and Vite preview with intercepted API and map responses. It checks direct loads, history, protected routes, role separation, missing orders, sign-out, reload and expiry. Run node scripts/signup-regression.mjs, npm run test:search and npm run test:admin for the other suites. All four existing Chrome scripts passed on the final build. No live backend run was performed by the assistant for 7.6. The owner later confirmed root verification.

**Manual check.** Run the usual local stack with Auth, Gateway, Order and map services. Run npm run dev in frontend and use its printed origin. Open /orders while signed out and expect /login. Toggle registration and test Back and Forward. Sign in as a customer and expect /book. Open My Orders and select a delivery, choose a second delivery in the tracker and use Back to restore the first. Refresh and expect /login. Sign in as admin and expect /admin/fleet. Sign out and use Back. No private data should reappear. Stop Vite with Ctrl+C. No test order is required.

## Stage 7 Part 7 — Customer navigation and order list

App.jsx mounts CustomerArea.jsx for customers only. The existing login and admin header stays separate. A single navigation element shows Home, Book Delivery, My Orders and Account in the desktop header or in a fixed bottom bar at 750px and below. The active route is highlighted, including My Orders while tracking. Home and the Fleet logo redirect to /book. The initials link opens /account. GET /api/v1/auth/me supplies the display name. A missing name falls back to an email initial. The initial Account summary gained editing and profile completion in 7.8.

DeliveryPages.jsx shows sample stops and the existing map on /book. Create sample order posts the original Midtown to Empire State Building request and opens /orders/:orderId. No custom address inputs yet. A 409 on creation shows a profile reminder. My Orders uses the existing paginated order API. Choose a card to open CustomerDashboard with the existing map, cancellation and driver search. The return link preserves ?page=. Stops.jsx shares the two addresses and status labels. Active and History tabs remain planned for Stage 12.

**Manual verification.** Start the local Compose stack and usual application services with updated Auth and Order, Gateway on 8090 and OSRM on 5000. From frontend run npm run dev. Sign in as a customer, verify the four header links, active state, initials and Home redirect. With a complete disposable profile create a sample order or open an existing card in My Orders. Verify stops and tracking, return to the same list page and check Older and Newer when available. Use mobile emulation at 320 and 390 pixels. Confirm one fixed bottom bar, reachable map controls and booking button, then open Account and sign out. Admin sign-in should show only the original fleet dashboard. Cancel any eligible pending test order and stop Vite with Ctrl+C. Sample creation persists an order.

**Evidence.** Owner confirmed 7.6 root clean verify passed, committed and pushed 61e16b6. GitHub CI was processing. For 7.7, npm test passed 18/18. npm run test:routing built the app and checked 320, 390, 768 and 1280 pixels including pagination, same-page return, history, role isolation and mobile button clearance. The initial booking preview height was refined in 7.7 and replaced by the 7.7A split layout. Chrome scripts signup-regression, search-regression, admin-regression and selection-regression passed with simulated APIs and tiles. No live backend test for this part. Owner confirmed root Maven through 7.7A. CI was processing.

## Stage 7 Part 7A — Mobile customer map and delivery sheet

This refinement belongs to 7.7. It does not change the numbered roadmap totals. At 750px and below, DeliverySheet.jsx hosts the booking and tracking maps in three states. Split view divides the space between the header and bottom bar evenly. A quick downward map swipe hides the card and both bars. Swipe up, tap Show details or tap pickup, drop-off or the assigned driver to restore split view. Empty map taps and anonymous nearby drivers do not open a profile. A slow drag pans and two fingers zoom. Full map is also available as a button.

Swipe the handle or heading up to expand details above the bottom bar. Swipe the same area down to go back one state. Tapping the handle toggles expanded details. Only the body scrolls, including at its boundaries. The title stays fixed. My Orders, Account and authentication remain normal pages. The desktop sidebar stays alongside the map.

The admin gesture hook moved to src/components/map/useMapSheet.js with its original rules. The admin layout, fleet selection and data flow are unchanged. Customer.module.css controls customer transitions over 280ms and disables them for reduced motion. FleetMap.jsx listens only on customer stops and assigned vehicle markers for reopening. A full-map touch consumes the follow-up click so it cannot activate a control exposed by an instantaneous transition.

**Local checks.** In frontend run npm test, npm run build and node scripts/delivery-sheet-regression.mjs. The 18 Node tests and production build passed. Chrome touch emulation passed at 390×740 with motion and 320×640 with reduced motion. The script checks actual panel bounds, slow pan gestures, pinch zoom, empty-map taps, both stops, driver taps, native scrolling at both boundaries, fixed header, bottom navigation and alternative buttons. Existing routing, signup, search, admin and selection regression scripts passed, including the original admin touch test. Browser tests used simulated API data and map tiles. No physical phone or live backend run was performed for 7.7A.

**Manual verification.** Use the 7.7 startup steps. On mobile, open Book Delivery, check the split, full map and expanded card states and restore from each stop. In My Orders choose a delivery with an assigned driver. Repeat the swipes and tap the driver in full map. Scroll long content from inside the card, then drag the header separately. Check navigation remains available in expanded details and the page behind stays still. Enable reduced motion and repeat marker taps. At desktop width verify the side-by-side layout. Sign in as admin and repeat the fleet overview, sign-out header, list scroll, driver marker and selection checks. Sign out and stop Vite. No new order is needed.

## Stage 7 Part 8 — Account and profile completion

CustomerArea mounts one useProfile hook per customer session. GET /api/v1/auth/me supplies the Account page, header initials and booking check. Load failures offer retry. Profile.jsx and Profile.module.css provide a shared name form. Email is read-only. The form trims the name, limits input to 150 characters, disables empty, unchanged and pending submissions and preserves text on failure. PATCH /api/v1/auth/me sends only fullName. The returned profile updates both avatars without another login. Cancel discards edits.

An incomplete customer can still browse orders. Account offers Add your full name. On Book Delivery the first booking attempt opens a native dialog on desktop or bottom sheet at 750px and below. DeliveryPages keeps the current map, stops and sheet state mounted. Not now or Escape dismisses the prompt. Save and continue returns to review. Only another explicit Create sample order submits the booking. The API client distinguishes a 409 with code PROFILE_INCOMPLETE from other conflicts and reopens the same prompt if the tab had stale profile data. Custom address drafts remain Stage 8 work.

**Manual check.** Use the usual Compose stack, updated Auth, Gateway and Order services, then npm run dev from frontend. Sign in as a customer. In Account verify read-only email, Cancel, disabled unchanged and blank values, then save a different name and check the confirmation and initials. Reload and sign in to verify persistence. Restore the original name. With a disposable customer missing a name, browse My Orders first. Try booking, dismiss the prompt, verify no POST /orders and unchanged stops. Reopen, enter a name, save and confirm that no order exists until you click Create sample order again. Check one 201 and tracking navigation. In mobile emulation verify the bottom sheet, return to the same map state and sign out. Cancel eligible pending test orders and stop Vite. Manual changes persist.

**Evidence.** Owner confirmed root clean verify passed through 7.7A, committed and pushed 2c2a114. CI was processing. For 7.8, npm test passed 19/19. npm run test:profile built the app and ran Chrome fixtures at 320, 390 and 1280 pixels, including failed save recovery, dismissal, stale 409, draft retention, unchanged and blank inputs, initials, explicit booking and mobile navigation clearance. Routing, signup, search, delivery-sheet, admin and selection scripts passed. Vite still reports the ignored React Router use-client directive.

A separate 390px Chrome run used Vite preview with temporary Gateway, Auth and Order instances and disposable PostgreSQL schemas. A legacy customer logged in, completed a missing name, edited it, booked once and signed out. SQL confirmed the edited name, one order and one outbox row. Map tiles were stubbed and publishing disabled. Driver assignment and live tracking were outside that run. Temporary processes and schemas were cleaned up. No physical device test. Owner confirmed root Maven verification and green CI for 7.8 (9ae93b0).

## Stage 7 Part 9 — Frontend CI and responsive authentication

Frontend CI runs independently of Backend CI on pushes to main, pull requests and manual dispatch. The Ubuntu job uses Node 24, the frontend lockfile and installed Chrome. It builds once and stops at the first failing suite. No application code changed.

From frontend with Node 24 and Chrome installed, leave FLEET_TEST_EMAIL and FLEET_TEST_PASSWORD unset for fixtures. Run each command in order. No IntelliJ services or database are needed.

    npm ci --no-audit --no-fund
    npm test
    npm run build
    npm run test:browser

Clean Windows runs on Node 24 and 25 passed 19 unit tests, the build and all seven Chrome suites covering signup and login, routing, profiles, search, delivery sheet, admin and driver selection. The existing React Router directive warning remains. Authentication checks at 320, 390, 750, 751 and 1280px include layout, overflow, validation, sign-out, rejected credentials and successful retry. The map sits above the form through 750px and beside it from 751px. These checks use simulated API responses and browser viewports. No physical device test.

Workflow YAML parsed locally. Owner confirmed root clean verify passed and pushed 7330c21. Frontend and Backend CI were processing at the last update.

## Stage 8 Part 1 — Geoapify backend configuration

Order Service owns the internal GeoapifyClient. It uses Java 21 HttpClient with a fixed HTTPS provider, disabled redirects and encoded query values. There is no startup probe, customer API or frontend change. Autocomplete follows in 8.2. The client returns raw successful response bodies for later parsing. Empty bodies, provider errors and transport failures produce a generic unavailable error without attaching the provider URL or response. Avoid logging request URLs because they contain credentials and addresses.

For future live calls set GEOAPIFY_API_KEY only in the Order Service process environment (IntelliJ Map - Order) and restart it. Never commit the key or set a VITE variable. The example file documents settings and does not load them into IntelliJ automatically. GEOAPIFY_CONNECT_TIMEOUT_MS defaults to 1500 and GEOAPIFY_REQUEST_TIMEOUT_MS to 3000. Both accept whole milliseconds from 1 to 30000. Missing or blank keys and invalid timeouts disable lookups locally. A rejected key is detected only on a request.

Use only the [free plan](https://www.geoapify.com/pricing/). Check limits before live use, apply request controls in 8.2 and include provider and data attribution in the booking UI. No paid fallback. See [Geoapify request documentation](https://apidocs.geoapify.com/docs/geocoding/address-autocomplete/).

Run from the repository root with Java 21 and the existing test database for the full module suite. The focused test only needs a loopback port.

    mvn -pl services/order-service -am test -Dtest=GeoapifyClientTest -Dsurefire.failIfNoSpecifiedTests=false
    mvn -pl services/order-service -am test

Local offline Maven run with the key unset passed all 31 Order Service and 5 event-contract tests. The 14 Geoapify cases used a loopback server for request encoding, missing credentials, invalid timeouts, delayed or empty responses, redirect refusal, rejected keys, quota and provider failures. No live provider calls. Owner confirmed root clean verify passed and pushed 40bcf27. Frontend and Backend CI were processing at last report.

## Stage 8 Part 2 — Customer address autocomplete

GET /api/v1/orders/locations/autocomplete?text=350%20Fifth uses the existing orders route. Both Gateway and Order Service require CUSTOMER. The same lookup supports either stop. A successful response is an ordered JSON array of up to five unique suggestions with address, latitude and longitude. No matches returns []. Search creates no orders. The [Geoapify autocomplete](https://apidocs.geoapify.com/docs/geocoding/address-autocomplete/) rectangle narrows results around Manhattan but can include adjacent boroughs. Part 8.3 filters these results using the borough boundary.

Send 3–150 trimmed characters without embedded controls. Missing or invalid text returns 400, missing authentication 401 and other roles 403. Local throttling returns 429. Missing credentials, upstream quota or transport failures and malformed response envelopes return 503. Incomplete individual rows are skipped. Leave at least 350 ms between searches for one customer. The client UI should debounce typing and ignore stale results in 8.7. The process allows three attempts per rolling second and 2,000 per rolling 24 hours across customers. These in-memory counts reset on restart and do not cover other instances or other uses of the key. Check the free project quota before live tests.

For a live check create a free project at [MyProjects](https://myprojects.geoapify.com/), copy its API key privately and add GEOAPIFY_API_KEY to the existing Map - Order environment variables in IntelliJ. Preserve other settings. Restart Map - Order and ApiGatewayApplication with AuthServiceApplication and normal local infrastructure running. Do not run a second Order instance. In Postman POST http://localhost:8090/api/v1/auth/login with customer email and password in a JSON body. Use the returned accessToken as Bearer authorization on the GET above via localhost port 8090. Do not send the Geoapify key to Gateway. Verify 200 and inspect suggestions, then try text=ab for 400 and omit authorization for 401.

    mvn -pl services/order-service,services/api-gateway -am test

Java 21 offline module tests passed with 38 Order Service, 8 Gateway and 5 event-contract tests, zero skipped. Includes seven autocomplete tests and gateway access checks. Provider responses were simulated. Owner confirmed live Geoapify and root clean verify passed and pushed 7a04634. Both workflows were processing at last report.

## Stage 8 Part 3 — Manhattan validation

Order Service uses the [NYC Department of City Planning Borough Boundaries dataset, water excluded](https://data.cityofnewyork.us/d/gthc-hcne). The bundled manhattan.geojson comes from the [GeoJSON export](https://data.cityofnewyork.us/resource/gthc-hcne.geojson). To refresh, select borocode 1 (Manhattan), retain its MultiPolygon geometry with all rings in longitude/latitude order and round coordinates to six decimal places. The current snapshot contains 36 polygons and one interior hole. Review changes and run the boundary tests before replacing it.

Manhattan.covers uses Java Path2D with even-odd winding and includes shoreline points. Borough islands and Marble Hill count as Manhattan. This check uses coordinates, not the address label. Road reachability is separate. No runtime boundary download, additional Geoapify request or database change is required.

Autocomplete filters provider results before and after rounding to booking precision. It can return fewer than five suggestions. OrderCreationService checks pickup then delivery after the existing profile gate and before any order or outbox write. A rejected stop returns HTTP 400 with code OUTSIDE_MANHATTAN and stop pickup or delivery. Existing orders remain readable.

    mvn -pl services/order-service -am test

Java 21 offline verification passed 53 Order Service and 5 event-contract tests, zero skipped. Includes 15 boundary cases, mocked autocomplete and authenticated API checks for invalid pickup and delivery, zero orders after rejection and successful subsequent creation. Owner confirmed Maven verification and green CI for 8.3 (0ffdbca).

Manual check with Auth, Gateway and restarted Map - Order using a complete customer profile and Bearer token. POST /api/v1/orders via port 8090 with pickup (40.758, -73.98) and delivery (40.7447, -73.9485). Include address, latitude and longitude for each stop. Expect 400 for delivery. Swap the stops to verify pickup rejection. Replace the outside stop with (40.7484, -73.9857) for 201 only if creating a real demo order is intended.

## Stage 8 Part 4 — Reverse geocoding

GET /api/v1/orders/locations/reverse?latitude=40.7484&longitude=-73.9857 requires CUSTOMER at both Gateway and Order Service. It returns one JSON object with address, latitude and longitude for either booking stop. The [Geoapify reverse endpoint](https://apidocs.geoapify.com/docs/geocoding/reverse-geocoding/) supplies the nearest address. The response preserves the selected pin at six-decimal booking precision even if the provider returns different coordinates. No order is created. Part 8 connects this endpoint to booking pins.

Malformed or missing coordinates return 400. Both the original and rounded point must pass Manhattan validation before consuming a lookup, otherwise 400 OUTSIDE_MANHATTAN. A result without a usable Manhattan address returns 404. Autocomplete and reverse share the same per-customer and process limits (429). Provider failures and invalid envelopes return 503. Anonymous requests return 401 and other roles 403.

For manual testing keep GEOAPIFY_API_KEY blank in .env.example. Revoke any key ever committed and configure a fresh key only in Map - Order. With Auth running, restart Map - Order and Gateway. Use the 8.2 customer login instructions and send the GET above through http://localhost:8090 with Bearer authorization. Check the returned address and unchanged coordinates. Try latitude=40.7447&longitude=-73.9485 for a local rejection. Leave at least 350 ms between valid requests.

    mvn -pl services/order-service,services/api-gateway -am test

Java 21 offline module checks passed 57 Order Service, 9 Gateway and 5 event-contract tests with zero skipped. Mocked and loopback checks covered authorization, invalid and outside points, coordinate preservation, missing matches, provider errors and reverse request construction. Owner confirmed Maven passed for 8.4 (bdf6b17). CI was processing at last report.

## Stage 8 Part 5 — Local Shuffle dataset

GET /api/v1/orders/locations/shuffle requires CUSTOMER at Gateway and Order Service. It returns pickup and delivery objects with address, latitude and longitude. Each request picks a random pickup and then one of its eligible destinations. A pair may recur on later requests. No order, provider call, route request or database write occurs. Frontend integration follows in 8.7.

Order Service loads shuffle-addresses.json at startup and checks the addresses, Manhattan coverage and availability of destinations. The selection range is 800–4,000 metres of approximate straight-line separation using 111,200 m per degree latitude and 84,200 m per degree longitude. This is a demo selection rule only. Stage 8.6 provides actual route previews.

Data source is the [NYC DOHMH public address data on NYC Open Data](https://data.nyc.gov/Health/DOHMH-New-York-City-Restaurant-Inspection-Results/43nn-pn8j). Keep only building, street, ZIP and coordinates from distinct Manhattan records. Normalize street labels, round coordinates to six decimals, sample across latitude and keep at least 350 m between stops. Check each point and its nearest road against the borough and require a road snap within 35 m. Before replacing the dataset, verify all eligible directions with local OSRM table distances. The 100 stops had a maximum snap of 21.26 m and at least three destinations each. All 4,818 eligible directions returned positive distances on the local graph (827.7–11,623.5 m).

    mvn -pl services/order-service,services/api-gateway -am test

Java 21 offline checks passed all 60 Order Service, 10 Gateway and 5 event-contract tests with zero skipped. Checks include endpoint authorization, response structure, no Geoapify interaction, coordinate uniqueness, coverage and distance rules. Owner confirmed root clean verify passed and pushed fb00ce8. Both CI workflows were processing at last report.

Manual verification with Auth and normal infrastructure running requires restarting Map - Order and Gateway. Sign in as in 8.2 and send repeated GET requests to http://localhost:8090/api/v1/orders/locations/shuffle with a customer Bearer token. Expect 200 with distinct stops and no new order. Omit the token for 401 or use an admin token for 403. No Geoapify key or running OSRM instance is needed for Shuffle itself.

## Stage 8 Part 6 — OSRM route preview API

POST /api/v1/orders/locations/route-preview requires CUSTOMER at the gateway and Order Service. Request a fresh preview when either stop changes in the future booking UI. The endpoint only reads coordinates. It creates no order or outbox event, reserves no driver and starts no simulation. It returns distanceMeters, durationSeconds and GeoJSON geometry (LineString in longitude, latitude order). The estimate covers driving from pickup to delivery only, excluding driver approach, waiting and live traffic.

Use Auth, restarted Map - Order and Gateway with the local OSRM graph running. After customer login as in 8.2, send a Bearer-authenticated JSON POST through http://localhost:8090 to the path above. Example body

    {"pickup":{"latitude":40.758,"longitude":-73.98},"delivery":{"latitude":40.7484,"longitude":-73.9857}}

Expect 200 and positive metrics. Reverse the stops to check a fresh directional route. Try identical stops for 400 IDENTICAL_STOPS or delivery (40.7447, -73.9485) for 400 OUTSIDE_MANHATTAN with stop delivery. Missing or over-precision coordinates return 400. Omit authentication for 401 or use an admin for 403. A road snap outside Manhattan or over the configured limit returns 422 UNREACHABLE_STOP. No route, no segment or coincident snapped locations return 422 NO_ROUTE. Malformed or unavailable OSRM replies return 503 ROUTING_UNAVAILABLE.

Order Service uses OSRM_BASE_URL (default http://127.0.0.1:5000) and OSRM_MAX_SNAP_METERS (default 100), with 2 s connection and 5 s read timeouts. The local client requests full driving geometry and validates both road endpoints and metrics. Only stops are constrained to Manhattan. The driving path can cross the borough boundary.

    mvn -pl services/order-service,services/api-gateway -am test
    mvn -pl services/order-service,services/api-gateway -am test "-Dfleet.liveOsrm=true"

Java 21 offline verification passed 68 Order Service, 11 Gateway and 5 event-contract tests with zero skipped. The default suite uses a loopback OSRM fixture. The opt-in live controller and router check returned 1,467.9 m, 183.7 s and 56 points for the sample using the local graph. Root clean verify and GitHub CI for 8.6 remain with the owner.

## Fleet visual identity before Stage 8 Part 7

R157 applies across the current sign-in, registration, booking, tracking, orders, account and admin screens. Shared colours live in frontend/src/styles/variables.css. Use continuous sage grey #A5A79B for the page, header, map base, sheets and bottom navigation with no navbar divider. Use charcoal #292824 for headings and text, warm beige #E8D2B5 for My Orders cards, Account panels and small accents and burgundy #590907 for emphasis such as primary actions, selected navigation and route highlights. Ivory #FAF8F5 and white #FFFFFF support controls. Preserve distinct operational status colours, GPS health and error feedback. Use the shared tokens for new booking controls. R158 hides scrollbar indicators globally in global.css while keeping native scrolling. Check the driver list, order history and mobile sheet bodies with overflowing content.

DM Sans Variable is the current typography choice. Vite bundles it locally from @fontsource-variable/dm-sans with the license in public/fonts. Run npm ci after pulling the dependency change. No runtime font service is required. Stage 8.7 replaces the sample booking with interactive stops.

Local checks from frontend covered npm test (19 passed), npm run build and npm run test:browser (all seven Chrome suites passed). Browser previews used sample accounts and local OSRM street tiles. Review sign-in, account, booking and Fleet overview on desktop and mobile. Check the 750/751px breakpoint, marker contrast, customer navigation, status colours and sheet gestures. The existing React Router directive warning remains. Deployment and hosted checks are unverified.

## Stage 8 Part 7 — Interactive Book Delivery

The customer /book route now opens on Manhattan with two empty fields. Search either field (three characters, 450 ms pause), then select a result by pointer or arrow keys and Enter. Escape closes the suggestions. Unconfirmed text cannot be booked. Shuffle requests a local pair, while Swap exchanges confirmed stops. Both controls use the existing customer APIs. No new service or paid integration.

CustomerArea retains the draft in React memory across customer page changes. Refresh, sign-out or successful booking clears it. BookDelivery and AddressField use the shared API client. usePreview sends coordinates only and enables submission only for a matching successful preview. Editing a stop discards the displayed route. Failed Shuffle retains the previous stops. The booking map renders static A/B markers and an outlined OSRM GeoJSON line. The beige summary shows kilometres and approximate driving minutes, excluding driver approach and waiting. No driver is displayed before booking. Explicit Book delivery submits both addresses and coordinates through the existing order API and opens the individual tracker. The profile prompt preserves both stops and still requires explicit confirmation after saving.

Mobile search expands the sheet at 750px and below. Completing a pair after automatic expansion restores split view. Manual expansion, independent body scrolling, full map, marker taps and bottom navigation are retained. The desktop sidebar scrolls independently with a fixed action. Part 8 adds booking pin dragging. Part 9 synchronizes route changes. Failure coverage follows in Part 10.

### Verify the booking page

From frontend install locked dependencies if needed. Leave live profile credentials unset for automated fixtures.

    npm ci
    npm test
    npm run build
    npm run test:browser

For just the new suite run node scripts/booking-regression.mjs after building. For manual checks start local infrastructure including OSRM, Auth, Gateway and Map - Order with its Geoapify key for search. Start the remaining tracking, assignment and simulation services for a full trip. Run npm run dev and sign in as a customer.

1. Check the empty page, disabled action, hidden scrollbars and no driver markers. Try the 750/751px breakpoint.
2. Select pickup and drop-off using keyboard and touch. Check A/B, road line, distance and drive time. Confirm mobile expansion and restoration. Try a manually expanded sheet too.
3. Swap, clear and Shuffle. Confirm the old route disappears immediately on edit. Check retry after a failed preview and that a failed Shuffle preserves the selection.
4. Visit Account and My Orders and return. Confirm both stops survive and no order exists from previewing. For an incomplete profile dismiss the prompt, reopen, save and verify that submission still requires a click.
5. Book only when intending to create a demo order. Check both stops on the tracker, then return to a blank draft. Verify sign-out and a fresh login start empty.

Production build, 19 unit tests and all eight Chrome suites passed. The new booking suite used API fixtures at 320, 390, 750, 751 and 1280 px. Desktop and mobile screenshots used local OSRM tiles and driving geometry with simulated customer and location responses. No live customer order, live provider search or physical phone test. The React Router directive warning persists. Owner plans to push after Part 9.

### Stage 8 Part 8 — Draggable booking pins (R14 and R15)

Customers can drag A or B on /book with a mouse or one finger. Only booking pins are editable. A pin drag leaves the mobile sheet in its current position. A tap still restores the split view from the full map. The header controls expansion and sheet content scrolls independently.

Leaflet reports the drop to usePinMove. The app hides the old line and summary and pauses booking while checking the stop. One reverse lookup runs on release. With two different stops, the app requests a road preview before saving the new address, coordinates and route together. With one stop, only the address lookup is needed. A failed lookup, duplicate location or rejected route restores the previous selection. Leaving the page aborts pending work. Moving a pin never creates an order.

From frontend run npm test, npm run build and npm run test:browser. For focused checks after building run node scripts/pin-regression.mjs and node scripts/delivery-sheet-regression.mjs.

1. Use the Part 7 setup with Geoapify enabled for reverse lookup. Sign in as a customer, choose Shuffle and drag each pin separately. Check that only the moved address changes and the line, distance and time match the new pair.
2. Try dropping outside Manhattan. Confirm the restoration message, original pin, address and road line. Use the fixture suite for route rejection without spending provider quota.
3. On mobile drag vertically from a pin in split and full map views. Check the sheet stays put. Tap a pin to restore split, swipe on empty map space, pinch to zoom, expand from the header and scroll inside the sheet. Verify tracking markers remain read-only.

The production build, 19 unit tests and all nine Chrome suites passed locally. Pin tests used simulated API responses and mouse or emulated touch at 320, 390 and 1280 px. No physical phone, live provider or live order test.

### Stage 8 Part 9 — Address and route synchronization (R16)

The booking form, map and submission use the same confirmed stops. Editing a selected address immediately removes its pin, route and metrics and disables booking until a new selection has a valid preview. Search selection, Shuffle and Swap each create a fresh draft. A preview belongs to that draft and retry attempt, even if a second Swap reuses the original two stops. Superseded requests are aborted and their results ignored.

Pin drops validate the candidate before replacing the draft. The accepted preview travels with the new draft so there is no duplicate route request. Both flows check for a complete road line and finite, nonnegative distance and duration. A rejected pin move keeps the last confirmed pair. No gesture handlers or backend endpoints changed.

Run npm run build, npm test and npm run test:browser in frontend. For a focused check after building run node scripts/booking-regression.mjs, node scripts/pin-regression.mjs and node scripts/delivery-sheet-regression.mjs.

1. With the Part 7 services running, sign in as a customer and select Shuffle. Check both addresses, A and B, the road line and the summary.
2. Edit one address without selecting a suggestion. Check the old route and edited pin disappear and booking is disabled. Select a new address and check the route returns. Select the same stop twice and verify booking stays disabled.
3. With network throttling, swap twice before the first preview finishes. Check that only the latest pair supplies the distance and drive time. Clear one stop during a preview and verify no late route appears.
4. Drag either pin, swap, then visit Account and return. Confirm the current addresses and route agree. Repeat the Part 8 mobile gesture checks. The automated suite verifies the submitted pair using a simulated order.

The production build, 19 unit tests and all nine Chrome suites passed locally. The delayed double-swap test passed at 320, 390, 750, 751 and 1280 px. Tests used API fixtures and emulated touch. No live provider, physical phone or live order test.

Parts 7–9 were pushed together in 19dd2b7.

### Stage 8 Part 10 — Failure and integration tests

Commit 19dd2b7 was pushed to origin/main through Part 9. Part 10 changes only tests and documentation. Root Maven verification and CI results remain unconfirmed.

OrderApiIntegrationTests sends a real Shuffle response through the Order Service preview and booking APIs with MockMvc, local HTTP fixtures for OSRM and Auth, and transactional PostgreSQL. The first routing request fails. The retry succeeds. The customer has no orders until explicit submission, then exactly one with both selected addresses. Test data rolls back.

The browser suites exercise unavailable, unreachable and malformed routes, failed booking with preserved stops and explicit retry, rejected pin drops, rate limits, empty addresses and duplicate stops. Browser responses are simulated. No live Geoapify calls or physical device tests.

1. With local PostgreSQL running and the usual test credentials configured, run from the repository root

       mvn -pl services/order-service -am "-Dtest=OrderApiIntegrationTests,RoutePreviewTests,AutocompleteTests,GeoapifyClientTest,ManhattanTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

2. In frontend run npm run build and npm test. Then run node scripts/booking-regression.mjs, node scripts/pin-regression.mjs and node scripts/delivery-sheet-regression.mjs. Use npm run test:browser for the full suite.
3. For manual verification use Shuffle and block the route-preview request in browser developer tools. Check that both pins remain and booking is disabled. Unblock, retry and verify the route returns. For an uncertain booking response check My Orders before resubmitting.

Passed locally with 55 targeted Java tests, production build, 19 frontend unit tests, booking at 320/390/750/751/1280 px, pins at 320/390/1280 px and sheet gestures at 320/390 px.

### Stage 9 Part 1 — Delivery schema

Stage 8 Part 10 was pushed as f2e4473. Order Service Flyway V6 adds two optional one-to-one tables keyed by orders.id. Existing orders and API responses are unchanged. No backfill or frontend work. Part 2 adds delivery detail writes for new orders. Quote writes remain pending.

- order_delivery_details uses orders.customer_id for sender identity and stores the sender name at booking. SELF reuses that name and requires a null recipient name. OTHER requires a separate nonblank name. Both names follow the profile limit of 150 characters. Each stop can independently have a unit and instructions. Omit unused fields with NULL. No phone or parcel attributes.
- order_initial_quotes stores the initial road distance in meters, USD base fee, per-mile rate and distance fee in integer cents, a generated total in cents, lower and upper ETA bounds in seconds and the quote timestamp. This preserves the original estimate for later comparison. Pricing, ETA calculations, price locking and writing snapshots belong to later parts.

With local PostgreSQL running and the Order Service test credentials configured, run from the repository root

    mvn -pl services/order-service -am "-Dtest=DeliverySchemaTests,OrderApiIntegrationTests,OrderRepositoryTests,OrderCreationServiceTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

Flyway migrated the local order database to V6. All 28 targeted tests passed, including 20 schema cases for constraints, generated totals and compatibility. A separate rolled-back PostgreSQL check replayed V1–V5, inserted an order, applied V6 and confirmed the original row was identical and both new tables empty. For manual verification connect to order_db and check

    SELECT version, description, success FROM flyway_schema_history WHERE version = '6';
    SELECT to_regclass('order_delivery_details'), to_regclass('order_initial_quotes');

Expect one successful migration and two non-null table names. Existing order history should remain readable. Root Maven verification and CI remain with the owner.

### Stage 9 Part 2 — Sender and recipient (R22, R23, R29–R31, R39)

The owner reported root Maven passed for 9.1 (f945435), with CI processing. Part 2 changes Order Service only. Restart Map - Order after rebuilding. No frontend change or new migration.

POST /api/v1/orders still accepts pickup and delivery alone. An omitted or null recipient defaults to SELF for compatibility. An explicit recipient object accepts either {"type":"SELF"} or {"type":"OTHER","fullName":"Sam Lee"}. SELF uses the sender snapshot and must omit the name or send null. OTHER requires a nonblank name of at most 150 characters after trimming. Unknown choices and invalid combinations return 400. No phone number is required or stored.

The JWT subject identifies the sender. The existing Auth /me check supplies the matching customer name before the database transaction. Incomplete profiles still return 409 PROFILE_INCOMPLETE. A complete profile without a usable name returns 503. Order creation stores the sender name, recipient type and optional other name in order_delivery_details in the same transaction as orders and order_outbox. Later profile edits leave past snapshots unchanged. The public order responses and events retain their prior shape without names. Earlier orders remain unchanged.

Verification

1. Run the Part 1 targeted Maven command with local PostgreSQL. All 29 tests passed locally, including five API integration tests using an HTTP Auth fixture, 20 schema cases, three transaction tests and one repository test. Root clean verify and GitHub CI remain with the owner.
2. For an optional live demo use a completed customer profile with Auth, Gateway, Map - Order and the usual local infrastructure running. Each successful POST creates a real local order. Use an authenticated customer request with Content-Type application/json and the example below.

       {
         "pickup":{"address":"Midtown","latitude":40.753,"longitude":-73.984},
         "delivery":{"address":"Chelsea","latitude":40.745,"longitude":-73.995},
         "recipient":{"type":"OTHER","fullName":"Sam Lee"}
       }

3. Expect 201. Inspect the returned order ID in order_db with the following query, substituting the UUID.

       SELECT sender_full_name, recipient_type, recipient_full_name
       FROM order_delivery_details WHERE order_id = '<order UUID>';

4. Confirm the profile name, OTHER and Sam Lee. Omit recipient or send SELF to verify SELF and a null recipient name. Try OTHER without a name and SELF with a name. Both should return 400 without creating an order. The existing UI continues to book for SELF until the recipient selector is added.

### Stage 9 Part 3 — Unit and instructions (R32, R33)

The owner reported root Maven passed for 9.2 (91e9057), with CI processing. Part 3 uses the V6 columns in Order Service. No frontend, database migration or event contract change.

POST /api/v1/orders accepts optional unit and instructions independently inside pickup and delivery. The example uses the existing SELF default. The recipient options from Part 2 still apply.

    {
      "pickup": {"address":"Midtown","latitude":40.753,"longitude":-73.984,
                 "unit":"Apt 4B","instructions":"Ring once"},
      "delivery": {"address":"Chelsea","latitude":40.745,"longitude":-73.995,
                   "unit":"Floor 12","instructions":"Use side door"}
    }

Implementation defaults after trimming are 100 Unicode code points for a single-line unit and 500 for instructions. Instructions allow line breaks and tabs. Other embedded ISO control characters and excessive lengths return 400 INVALID_STOP_DETAILS. Missing, null and blank values persist as SQL NULL. These limits are API defaults, not additional locked product requirements.

BookingStop keeps private details separate from the public address and coordinates. The existing order transaction saves all four values with the sender and recipient. Order responses and OrderCreated events exclude these details.

Verification

1. With local PostgreSQL running, use the targeted Maven command in Part 1. All 30 tests passed locally with an Auth HTTP fixture, including 20 schema, six API integration, three transaction and one repository test. Root verification and GitHub CI remain with the owner.
2. For optional live testing restart Map - Order after rebuilding. With Gateway and Auth running, send the example using a completed customer profile and bearer token. A successful 201 creates a real local order. Verify the returned ID in order_db.

       SELECT pickup_unit, pickup_instructions, delivery_unit, delivery_instructions
       FROM order_delivery_details WHERE order_id = '<order UUID>';

3. Expect Apt 4B, Ring once, Floor 12 and Use side door respectively. Try blank or omitted fields for NULL. Try 101 unit characters or 501 instruction characters at either stop for 400 without an order. Confirm the existing frontend can still submit addresses alone.

### Stage 9 Part 4 — Pricing configuration (R41 and R42)

The owner reported root Maven passed for 9.3 (fcb6d3f), with CI processing. Order Service now binds immutable PricingProperties at startup using the existing Spring validation dependency. USD rates use whole cents to match the initial quote schema.

| Environment variable | Spring property | Default |
|---|---|---|
| ORDER_BASE_FEE_CENTS | fleet.pricing.base-fee-cents | 500 ($5.00 per booking) |
| ORDER_RATE_CENTS_PER_MILE | fleet.pricing.rate-cents-per-mile | 200 ($2.00 per pickup-to-delivery road mile) |

No local setup change is required. The root .env.example lists optional overrides. To test a different rate, set the variable in the Map - Order process environment and restart. Remove the override and restart to restore the default. Both settings must be positive 32-bit integers. Blank, fractional, nonnumeric, overflowing or nonpositive values prevent startup.

This part configures rates only. Part 5 uses OSRM mileage from pickup to delivery, excluding driver travel to pickup. Existing orders, API responses, frontend and database are unchanged.

Verification

1. From the repository root run the isolated pricing checks without external services.

       mvn -pl services/order-service -am "-Dtest=PricingPropertiesTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

2. With local PostgreSQL running, use the following command to include startup and order regression checks.

       mvn -pl services/order-service -am "-Dtest=PricingPropertiesTests,OrderServiceApplicationTests,DeliverySchemaTests,OrderApiIntegrationTests,OrderRepositoryTests,OrderCreationServiceTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

3. All 42 targeted tests passed locally, including 11 pricing cases for defaults, overrides and rejected values. For a manual negative check use ORDER_BASE_FEE_CENTS=0 in a temporary local run configuration. Expect a pricing binding failure. Remove the setting and confirm normal startup. Root clean verify and CI remain with the owner.

### Stage 9 Part 5 — OSRM mileage calculation (R41–R44)

The owner reported root Maven passed for 9.4 (9cc0e6b), with CI processing. Order Service can now derive a RoadCharge from a validated PreviewRouter.Preview using charge(rates). This internal calculation reuses the pickup-to-delivery driving distance. It requires no additional OSRM request and includes neither waypoint snap distances nor driver travel to pickup. Invalid routes cannot produce a fallback price.

One international mile equals 1609.344 meters. BigDecimal multiplies the original meter value by the configured cents per mile before dividing by 1609.344. It rounds the result once to whole cents using HALF_UP for ties. Adding the integer base fee is equivalent to rounding the full total once. The breakdown retains meters, both configured rates and the distance fee. A checked integer conversion protects the distance fee column and a long total matches the V6 schema.

There is no pricing change to the preview response or booking flow in Part 5. The quote validation API follows in Part 7. The calculation does not write a quote, issue a payment or change existing orders.

Verification

1. Run the isolated arithmetic tests from the repository root.

       mvn -pl services/order-service -am "-Dtest=RoadChargeTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

2. With local PostgreSQL available, run the regression checks. These use local routing fixtures by default.

       mvn -pl services/order-service -am "-Dtest=RoadChargeTests,RoutePreviewTests,PricingPropertiesTests,OrderServiceApplicationTests,DeliverySchemaTests,OrderApiIntegrationTests,OrderRepositoryTests,OrderCreationServiceTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

3. With local OSRM on port 5000, verify a real route.

       mvn -pl services/order-service -am "-Dtest=RoutePreviewTests#localRouteWhenRequestedOtherwiseUseFixture" "-Dfleet.liveOsrm=true" "-Dsurefire.failIfNoSpecifiedTests=false" test

All 66 targeted tests passed, including 15 arithmetic cases and nine routing cases. The additional live check returned 1467.9 m and 183.7 s with 56 geometry points. At the default rates the distance fee was $1.82 and the total was $6.82. Road data changes may alter this example. Root clean verify and CI remain with the owner.

### Stage 9 Part 6 — Initial delivery ETA (R46)

The owner reported root Maven passed for 9.5 (f302c4c), with CI processing. The approved Option B estimates normal seconds from booking confirmation through delivery. PreviewRouter.Preview.initialEta(timing) and charge(rates) share one validated OSRM response. Invalid routing gives no estimate. No driver lookup, simulation speed adjustment or extra routing call is needed.

Add the following allowances to OSRM driving duration. Assignment and both extra travel delays start at zero. Pickup travel is a provisional assumption to calibrate against completed trips. The wait and delay defaults match Simulation Service. Order Service reads these settings independently at startup.

| Environment setting | Default seconds |
|---|---:|
| ETA_ASSIGNMENT_MAX_SECONDS | 180 |
| ETA_PICKUP_TRAVEL_MIN_SECONDS | 120 |
| ETA_PICKUP_TRAVEL_MAX_SECONDS | 360 |
| ETA_PICKUP_WAIT_MIN_SECONDS | 30 |
| ETA_PICKUP_WAIT_MAX_SECONDS | 90 |
| ETA_PICKUP_DELAY_MAX_SECONDS | 60 |
| ETA_DELIVERY_DELAY_MAX_SECONDS | 90 |

The lower bound adds minimum pickup travel and collection wait (150 seconds). The upper bound sums all maxima (780 seconds). Round the driving time upward to whole seconds, then add the integer allowances. Round each resulting bound upward to minutes for display. Negative allowances, reversed ranges and sums too large for database seconds fail startup. The estimate is a planning range. Assignment failure and later ETA refinement remain separate concerns.

The public preview response stays unchanged. Part 7 assembles the quote, Part 8 will show it and Part 9 covers historical recording. Keep the original prediction separate from later updates and outcomes.

Verification from the repository root

1. Run the deterministic ETA and startup tests.

       mvn -pl services/order-service -am "-Dtest=DeliveryEtaTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

2. With local PostgreSQL available, repeat the Part 5 regression command with DeliveryEtaTests added to the test list. All 91 targeted cases passed, including 25 ETA cases and a one-request check for pricing and ETA.
3. With OSRM running on port 5000, run the additional live check.

       mvn -pl services/order-service -am "-Dtest=RoutePreviewTests#localRouteWhenRequestedOtherwiseUseFixture" "-Dfleet.liveOsrm=true" "-Dsurefire.failIfNoSpecifiedTests=false" test

The local route returned 1467.9 meters and 183.7 seconds. The resulting range was 334–964 seconds (6–17 minutes) and the price remained $6.82. This verifies the calculation. Accuracy against actual completed deliveries remains unmeasured. Root clean verify and CI remain with the owner.

### Stage 9 Part 7 — Quote validation API

The owner reported root Maven passed for 9.6 (e0b1839), with CI processing. POST /api/v1/orders/quote requires CUSTOMER at Gateway and Order Service. It shares the booking request and profile validation with POST /api/v1/orders. It uses the existing Manhattan, distinct-stop and road accessibility checks. One OSRM request per valid quote supplies both the USD breakdown and delivery window. No order, event, quote snapshot, payment or driver reservation is created. Later confirmation must recompute authoritative values. A quote is not a price lock.

Restart ApiGatewayApplication and Map - Order after rebuilding. With local PostgreSQL, Auth and OSRM running, send this JSON to the Gateway with a completed customer's bearer token and Content-Type application/json.

    {
      "pickup":{"address":"Midtown","latitude":40.758,"longitude":-73.98,"unit":"4B"},
      "delivery":{"address":"Empire State Building","latitude":40.7484,"longitude":-73.9857,"instructions":"Ring once"},
      "recipient":{"type":"OTHER","fullName":"Sam Lee"}
    }

Expect HTTP 200 and Cache-Control no-store. The response includes senderFullName from Auth, recipient with resolved type and fullName, normalized pickup and delivery including optional details, and the following calculated fields for the tested route and defaults.

    {
      "distanceMeters":1467.9,
      "durationSeconds":183.7,
      "pricing":{"currency":"USD","baseFeeCents":500,"rateCentsPerMile":200,"distanceFeeCents":182,"totalCents":682},
      "eta":{"minimumSeconds":334,"maximumSeconds":964}
    }

1. Omit recipient to verify SELF uses the profile name. Client sender, amount, duration and ETA overrides have no authority. Check My Orders remains unchanged after repeated requests.
2. Verify anonymous 401, wrong role 403, incomplete profile 409 PROFILE_INCOMPLETE, invalid recipient or stop 400, inaccessible route 422 and unavailable routing 503. The existing location preview and booking endpoints remain available.
3. Run the focused tests from the repository root with PostgreSQL. Test Auth and routing use HTTP fixtures by default.

       mvn -pl services/order-service,services/api-gateway -am "-Dtest=GatewaySecurityTests,OrderApiIntegrationTests,RoutePreviewTests" "-Dsurefire.failIfNoSpecifiedTests=false" test

4. For a live calculation against local OSRM on port 5000 run

       mvn -pl services/order-service -am "-Dtest=RoutePreviewTests#quoteUsesTheSameRouteForTimingAndPricing" "-Dfleet.liveOsrm=true" "-Dsurefire.failIfNoSpecifiedTests=false" test

The targeted run passed 12 Gateway and 94 Order Service tests. A separately added live QuoteService test passed with the values above. The live check did not exercise a signed-in Gateway session. Root verification and CI remain with the owner. Discuss the review UI before Part 8 frontend changes.

### Stage 9 Part 8A — Locations and delivery details

Part 7 is committed as 4071316. The approved Review UI subdivisions are A (progression and delivery details), B (quote and review), C (synchronization and submission) and D (responsive refinement and regression). Together they count as one roadmap part. Keep all changes local through 8D.

On /book the map stays mounted. Locations shows road miles and drive time. Continue checks the customer profile and opens Details. A missing name uses the existing profile prompt. Details shows the read-only sender, Myself or Someone else, optional units and instructions for each stop. The in-memory customer draft retains the step and inputs across Account and My Orders. Only location changes invalidate the route. Swap moves notes with their address. A different confirmed address requires confirmation before discarding populated notes. Part B moves Book delivery to Review and adds quote retrieval.

On mobile Continue expands Details, Back restores split and the booking step is independent of sheet position. Only the handle and heading resize the sheet by dragging. Fields and the scrollable body retain native scrolling. The footer is excluded from resize gestures. A short split view may require scrolling for the route summary.

Verification from frontend

1. Run npm test, npm run build and npm run test:browser. For focused checks run node scripts/booking-regression.mjs and node scripts/delivery-sheet-regression.mjs after building.
2. With the usual local booking services running, start npm run dev. Shuffle, check miles and Continue. Confirm the sender, switch between recipient choices and try an empty other name. Check the 150-character name, 100-character unit and 500-character instruction limits.
3. Enter distinct notes, go back, swap and check the notes followed each address. Try Shuffle and cancel clearing notes. Visit Account and return. Verify the step and entries survive. Only click Book delivery if a demo order is intended.
4. On mobile scroll within the form, drag the header down to split, swipe down on the map, tap a pin and expand again. Check the notes, navigation, fixed action and independent scrolling. Verify pin dragging, pinch zoom and existing tracking and admin gestures.

Build and 23 unit tests passed. All nine Chrome suites passed. After short-screen spacing adjustments booking passed again at 320, 390, 430, 750, 751, 768, 1280 and 1440 px and mobile sheet gestures at 320 and 390 px. Screenshots inspected at 320, 390 and 1280 px. API fixtures and emulated touch only. No physical keyboard, device or live booking test. The existing React Router directive warning persists.

### Stage 9 Part 8B — Quote and review

S9P8A is recorded at 2355684. The existing /book map and sheet now host Locations, Details and Review. Review delivery sends the normalized draft to POST /api/v1/orders/quote. The form remains visible during loading. Invalid, failed or mismatched responses cannot enable booking. Retry preserves the customer’s entries. The existing profile prompt handles PROFILE_INCOMPLETE.

Review shows the verified sender and resolved recipient, stops, optional notes, miles, the estimated delivery window rounded upward to minutes, and the USD fee breakdown returned by Order Service. Edit locations and Edit delivery details return to the corresponding step. The Book delivery action submits the reviewed request to the existing order endpoint and opens tracking. A quote is not a price lock or payment.

On mobile the Review step initially expands. The existing header, handle, scrollable body, map and fixed action remain in place. Sheet gestures do not change the booking step. Location changes invalidate the displayed quote. Returning to Review requests a fresh quote. No backend, migration or dependency changes.

Verification

1. From frontend run npm test, npm run build and npm run test:browser in sequence. Avoid rebuilding during a browser run because Vite replaces dist. For focused checks run node scripts/booking-regression.mjs, node scripts/pin-regression.mjs and node scripts/delivery-sheet-regression.mjs after building.
2. For a live check, run PostgreSQL, OSRM, Auth, Gateway and Map - Order with S9P7. Run npm run dev, sign in, Shuffle and Continue. Try Myself and Someone else with a unit and instructions. Select Review delivery. Compare the price, ETA and names to the quote response. Check My Orders remains unchanged.
3. Edit both steps, return to Review and verify the updated inputs. Block the quote endpoint in browser developer tools, check Retry quote and the retained fields, then unblock it and retry. No booking action should be available until a quote succeeds.
4. On mobile scroll the review body, collapse using the header, enter full map, move a pin, tap a marker and restore the expanded sheet. Check that the header, footer and navigation behave as before. Book delivery creates an actual demo order. Start the usual tracking and assignment services if intentionally testing that path.

The production build, 27 unit tests and all nine Chrome suites passed across separate runs. Booking covered 320, 390, 430, 750, 751, 768, 1280 and 1440 px. Reviewed screenshots at 320, 390 and 1280 px. Chrome used simulated API responses and emulated touch. No live signed-in booking or physical phone check. The existing React Router directive warning persists.

### Stage 9 Part 8C — Quote synchronization and submission

Review uses the normalized request paired with its validated quote. Editing details while a quote is pending cancels that request. Only the current draft and retry attempt can enable booking. During a Review pin drag, BookDelivery stages the replacement address, route, reconciled notes and quote together. A failed lookup, route or quote restores the previous pin and keeps the reviewed draft available.

CustomerArea owns useSubmission so leaving /book and returning cannot start a second POST while the first is pending. A confirmed order ID clears the matching draft and opens tracking if the customer is still on /book. An uncertain response preserves the draft. Check My Orders before retrying. This guard covers the mounted customer session only. Server idempotency is separate Stage 10 work.

Login, registration and My Orders reserve space for a fixed header. Map sheets retain their own header and navigation rules. Run npm run build, npm test and npm run test:browser from frontend. See the handoff for manual checks.

### Pre-9.9 correction — Interrupted trips and stale markers

Fleet activity and GPS freshness are separate. Assigned vehicles stay orange and delivering vehicles stay gold. A grey badge with a white border marks a stale fix. Stale markers stay at their last position and Follow remains disabled. Drivers without usable coordinates remain list-only. The fixed navigation and sheet gesture code from b33afac is unchanged.

Simulation still restores saved journeys first. With trip-workers enabled, it scans active simulated assignments after 10 seconds and then every 30 seconds. Two consecutive observations without a worker allow recovery. The simulation-key protected Tracking endpoint GET /internal/v1/simulation-receipts/{assignmentId}/recovery checks Fleet ownership, Order linkage and accepted milestones. It returns no route for completed work or conflicting state. Even a locally finished trip may need recovery if publication never led to acceptance. The worker rechecks the active ID, routes from the last known Fleet fix and checkpoints before advancing. After an accepted pickup it routes only the remaining delivery leg. A rebuilt trip lacks complete timing history and contributes no synthetic timing sample. A transient dependency failure defers recovery. GPS age alone never releases a driver.

Local Compose audit

1. Run node infra/reconcile-simulated.mjs from the repository root. The default is read-only. Inspect each candidate against the local databases before using --apply followed by explicit assignment UUIDs. Use only with the matching local Compose databases, never during a restore or import. The reads span separate databases and are not a distributed transaction.
2. Only simulated claims over one hour old without pickup or tracking milestones are candidates. Restore both missing order links only when the Fleet event identity, processed event receipt and both stops match. Release a missing-order claim and restore availability together in Fleet. Leave conflicting evidence for investigation. Repeat the audit after repair.
3. Local verification restored links on 002, 003 and 011 and released the unmatched claims on 001 and 034. No history was deleted. Repeat audit offered no further writes. All three routes returned valid results from local OSRM.
4. Restart Map - Tracking before Map - Simulation with the existing trip-workers profiles. Allow at least two scans and route time. Verify the three orders move through pickup and delivery, each milestone is accepted once and the drivers return to service. Do not expect a zero count when other work is active.
5. Run TripGpsTest and RecoveryTest in their modules. From frontend run npm run build, npm test and npm run test:browser. Check Assigned with Stale GPS, the grey badge, disabled Follow, marker tap, header drag, body scroll and map swipes.

### Navigation and admin dashboard follow-up

Keep the Fleet header fixed during normal page scrolling across authentication, admin and customer pages. The desktop Fleet Overview and Sign out row stays under it. Mobile full-map and expanded sheets retain their existing navigation behavior. Verify desktop scrolling with the admin regression at a short viewport height.

Admin activity counts include all active assignments regardless of GPS age. Filter by Assigned and Stale GPS to inspect interrupted trips.

### Stage 9 Part 8D — Responsive review and regression testing

The Review footer repeats the server total beside Book delivery and associates it with the button for screen readers. The full breakdown stays in the scrolling body. The footer hides the previous amount while a pin is moving. A failed move brings back the original total. The quote and order contracts are unchanged.

On narrow screens, sender and recipient names sit under their labels. Long notes wrap within the route card. In split view at heights up to 560px on mobile, the handle sits beside the title and the progress row hides until expansion. Short desktop views use tighter heading and panel spacing. The shared map gestures and the 50/50 split are unchanged.

The booking regression checks the footer against the navigation boundary and scrolls a 500-character note. It also resizes from 390px portrait to 667x375, then 844x390 and back. The delivery sheet, pin and admin suites cover touch gestures and reduced motion.

### Stage 9 Part 9 — Record estimates and outcomes

Local verification passed 149 Order Service tests and five event-contract tests. The Stage 4 script parsed and the local route fixture returned the expected HTTP response. Full Kafka verification remains pending.

The user reported CI processing for the preceding recovery correction (c96b4ee). This part changes Order Service and its tests. No frontend, public response, event schema, payment or assignment changes.

POST /api/v1/orders/quote stays read-only. POST /api/v1/orders calculates a fresh route, price and delivery window from the verified draft before opening the write transaction. A routing failure prevents booking. The order, details, initial quote and outbox record commit together. The booking estimate may differ from the preview. Price locking belongs to Stage 10.

Flyway V7 adds drive_seconds to order_initial_quotes and stores accepted pickup and delivery timestamps separately in order_eta_outcomes. The status transition and outcome write share one transaction and the same assignment, driver and prior-state checks. Older orders without snapshots still progress. There is no historical backfill.

The order_eta_history view uses order creation as the confirmation time. observed_elapsed_seconds measures confirmation to Tracking's accepted completion, including reporting delays and simulation speed. It stays null until both milestones are present in chronological order. Use Tracking's synthetic_trip_summaries for simulated travel duration, matching order_id and assignment_id. Never train on future milestones as initial prediction inputs. Cancelled bookings keep their original estimates.

The assignment-only Stage 4 harness starts a local JDK HTTP fixture on port 18085 for its fixed stop pair. It checks snapshot creation alongside the existing order assertions. Normal bookings and Stage 5 runs continue to require OSRM. The fixture does not change application defaults.

### Stage 9 Part 10 — Calculation and integration tests

The owner confirmed root Maven verification and push of 16b2908 for Part 9. Both GitHub checks for Part 9 passed. Part 10 adds tests and documentation only. Stage 10 Part 1 (payment schema) is next after approval.

Local evidence. All 161 Order Service and five event-contract tests passed. Isolated Stage 5 run c89fc42d89 on Kafka port 19153 passed the outage, delivery, release and replay checks. Two notices and one simulated summary remained. The stored price and ETA did not change and both accepted timestamps matched Tracking.

The HTTP tests use local Auth and OSRM fixtures with real Order Service calculations and PostgreSQL. Each case first reviews a valid route, then changes the route before booking. The tests check just below, exactly at and just above a half-cent boundary, fractional driving seconds, both ETA bounds, verified names, stop details and the OrderCreated outbox row. Zero distance, zero duration, fee overflow and ETA overflow must leave no order. PostgreSQL also rejects zero, negative and nonfinite drive durations.

The isolated delivery flow checks the saved mileage charge and both initial ETA bounds against the default allowances. It compares the quote before and after delivery and duplicate Kafka reports, then matches the assignment and both accepted timestamps against Tracking. Observed elapsed time remains separate from synthetic travel time.

Verification from the repository root

1. Start local PostgreSQL. Run mvn -pl services/order-service -am test with Java 21. Check the Order Service and event-contract reports.
2. After packaging the services, start local OSRM on port 5000. With Docker and the existing Auth keys available, run ./infra/stage4-e2e/verify.ps1 -Stage5 in PowerShell. If 19093 is busy, set FLEET_E2E_KAFKA_PORT to a free local port such as 19153 in that shell.
3. Expect the order to remain assigned during the Tracking outage. After restart, verify delivery, driver release, unchanged estimate and matching accepted timestamps after replay. The harness cleans up its disposable Compose project.

### Stage 9 Part 10A — Frontend CI stabilization

Local verification passed the production build, 27 unit tests and all nine browser suites. Three successful runs each covered 12 routing cases and 15 signup cases. An interim failed assertion produced local PNG and JSON diagnostics. Hosted artifact upload remains unverified.

Four earlier failed attempts timed out after admin logout and Back. A separate failure involved mobile input font size during registration. The old logs lack browser state, so the underlying timing mechanism remains unconfirmed.

The routing test now waits for the signed-out form, registers a main-frame navigation observer before Back and checks the protected history entry and return to login. No new admin fleet read or sign-out control is allowed. Signup checks wait for the expected route, heading, map, viewport and fonts, then measure layout and input sizes together. The 16px minimum remains enforced on mobile. No retries, timeout increases or application changes.

On browser failure the nine suites attempt to save masked screenshots and JSON for open pages in frontend/test-results. Routing and signup include recent navigation paths. Capture skips live profile runs with FLEET_TEST_EMAIL. GitHub Actions uploads frontend-failure-<run ID>-<attempt> for five days on failure. Inspect the job log first, then the artifact for the failing viewport. A run cancelled by a newer push may have no artifact.

Verification

1. In frontend run npm ci, npm test, npm run build and npm run test:browser with Chrome installed.
2. Repeat node scripts/routing-regression.mjs and node scripts/signup-regression.mjs three times. Verify Back returns to sign-in after admin logout and registration stays within the viewport.
3. Check the delivery sheet, admin and pin suites for full map, marker taps, independent body scroll, header dragging and pin rollback. Only CI and test files changed.
4. On the next push check the first Frontend CI attempt. A rerun alone does not establish stability.

## Approved implementation plan

[Approved requirements](Fleet_Product_Requirements.md) govern future scope. Stage 9.10A is committed as ec1301d. Under R159 the current phase is policy AI. S14P0.7 is prepared locally. Next is the S14P0.8 owner review. Ask before editing frontend files.

Each numbered list gives the parts of that stage in order. For example, the third item under Stage 8 is Part 8.3. The [handoff](Logistics_Fleet_Management_System_Handoff.md) gives the acceptance checks. Unmarked parts below are planned.

**Through Stage 13** — Add timing and error logging during MVP work. Keep customer identity separate from recipient details. The booking path goes from selected addresses through a validated quote to a single order and simulated payment. Reuse the current search, assignment and tracking pipeline. The price is fixed at confirmation. ETA can change.

**Stages 14–17** — Use a separate FastAPI service for policy retrieval. Import approved Markdown into PostgreSQL with pgvector. Combine similarity and keyword matches, cite the relevant sections and preserve keyword search without inference. Keep hosted evaluation out of routine CI.

**Stages 18–20** — Measure before caching. Keep authoritative writes in PostgreSQL. Demonstrate a free remote deployment or the approved scheduled fallback.

### Stage 7 — Customer identity and navigation

1. Profile migration (implemented and locally tested)
2. Registration with full name (implemented and locally tested)
3. Automatic sign-in (API and React locally tested separately)
4. Read and edit profile (API implemented and locally tested)
5. Existing customer onboarding (backend tested, UI pending)
6. Protected routing and Home redirect (implemented and locally tested)
7. Desktop header and mobile bottom bar, including 7.7A mobile delivery sheets (implemented and locally tested)
8. Account page and profile completion (implemented and locally tested)
9. Frontend CI and responsive authentication tests (locally tested, hosted run pending)

### Stage 8 — Custom locations

1. Geoapify backend configuration
2. Autocomplete
3. Manhattan validation
4. Reverse geocoding
5. Local Shuffle dataset
6. OSRM preview API
7. Book Delivery page
8. Draggable pins
9. Address and route synchronization
10. Failure and integration tests

### Stage 9 — Delivery details and quote

1. Delivery schema
2. Sender and recipient
3. Unit and instructions
4. Pricing configuration
5. OSRM mileage calculation
6. Initial ETA range
7. Quote validation API
8. Review UI (A: delivery details, B: quotation and review, C: synchronization and submission, D: responsive refinement and regression)
9. Record estimate and outcome data
10. Calculation and integration tests

### Stage 10 — Booking and simulated payment

1. Payment schema
2. Idempotent booking reference
3. Server-side quote validation
4. Atomic order and payment
5. Assignment event integration
6. Single confirmation action
7. Open tracking
8. Multiple active bookings
9. Duplicate and recovery tests

### Stage 11 — Cancellation and exceptions

1. State machine
2. Assigned cancellation
3. Pickup race
4. Release and stop simulation
5. Idempotent refund
6. Three-minute timeout
7. Retries and automatic cancellation
8. GPS failure and recovery
9. Updated ETA
10. Concurrency and failure tests

### Stage 12 — Orders and notifications

1. Customer order APIs
2. Active and History tabs
3. Order detail
4. Route and payment history
5. Repeat with fresh quote
6. Notification events
7. Read state
8. Global bell and inbox
9. Customer journey regression

### Stage 13 — Admin operations and MVP

1. Admin order API and access checks
2. Search and filters
3. Timeline
4. Status counts
5. Alerts API
6. Orders page
7. Alerts page
8. Refresh the customer policies and FAQs prepared in S14P0 for the completed MVP
9. Complete local Compose setup
10. MVP monitoring and clean demo

### Stage 14 — AI infrastructure

**Part 0 (preparation under R159).** Start after 9.10A. Parts 0.1-0.5 cover RAG basics, policy boundaries, folders, metadata and section design. Part 0.6 supplies [ten customer guides](../knowledge-base/README.md) with 41 independently citable H2 sections. The README lists eligible sources and stays outside retrieval. The documents cover simulated deliveries through Stage 9.10A. Check pricing against deployed settings before import.

Part 0.7 prepared a [20-case JSON array](../evaluations/rag/golden-dataset.json) outside the ingestion scope (R129). It contains 15 answers, two partial answers, one abstention and two rejections. Ten cases are marked critical. Each source pairs a document ID with an H2. Cases with no expected sources test behavior and should be excluded from retrieval recall. For partial answers, cite the supported portion only.

In 0.8 review each question against its cited sections before provider evaluation. Judge facts and prohibited claims by meaning, allow equivalent wording and flag alternative supporting passages for review. For calculated examples verify the arithmetic independently. Keep the test file out of ingestion and model prompts. Critical errors block release even if a case lacks a critical flag. R130 blocks incorrect prices, fabricated refund or cancellation terms and invented live facts. Retrieval and inference remain future work.

1. Free provider and hardware evaluation
2. Python FastAPI service
3. PostgreSQL and pgvector
4. SQLAlchemy and Alembic
5. Document and vector schema
6. Embedding integration
7. Local inference
8. Hosted inference
9. Provider configuration
10. Gateway authorization and Python CI

### Stage 15 — Knowledge retrieval

1. Corpus layout
2. Markdown parsing
3. Chunking
4. Metadata
5. Embeddings
6. Vector storage
7. Semantic search
8. PostgreSQL full-text search
9. Hybrid result fusion
10. Incremental imports and offline CI

### Stage 16 — Ask Fleet V1

1. Context construction
2. Grounded generation
3. Citations
4. Unsupported questions
5. Ephemeral chat
6. Customer chat UI
7. Injection and access tests
8. Keyword fallback
9. 20 reviewed questions
10. Release verification

### Stage 17 — Advanced retrieval

1. Expand evaluation set
2. Exact vector baseline
3. HNSW experiments
4. Chunk-size tests
5. Reranking
6. Query rewriting
7. Context optimization
8. Recall@K and MRR
9. Grounding citations and latency
10. Comparative report

### Stage 18 — Observability and performance

1. Structured logging and correlation
2. Application metrics
3. Prometheus
4. Grafana
5. Distributed tracing
6. Kafka monitoring
7. AI monitoring
8. Load tests
9. Baseline report

### Stage 19 — Redis and resilience

1. Redis setup
2. Address cache subject to terms
3. Route cache
4. Expiry and invalidation
5. Concurrent reads
6. Redis outage recovery
7. Circuit breakers and safe retries
8. Before-and-after tests

### Stage 20 — Portfolio V1

1. Zero-spend hosting assessment
2. Container optimization
3. Configuration and secrets
4. Deployment pipeline
5. Remote demo
6. Security and regression checks
7. Architecture and API docs
8. Recording and benchmark evidence
9. Interview and resume evidence

### Beyond Portfolio V1

- Stage 21 — Read-only AI tools for the customer’s own orders
- Stage 22 — Saved addresses and customer enhancements
- Stage 23 — Dispatcher dashboard and manual assignment
- Stage 24 — Business analytics and reports
- Stage 25 — Traffic simulation and dynamic pricing
- Stage 26 — ML for ETA and delays
- Stage 27 — Demand forecasting and fleet optimization
- Stage 28 — Confirmed AI booking and cancellation workflows
- Stage 29 — Admin AI operations
- Stage 30 — Kubernetes and horizontal scaling
- Stage 31 — Final frontend showcase
- Stage 32 — Final verification and evidence

## How to continue this guide

After each part, update the affected flow, schema, source files, configuration, measured evidence and limitations. Keep planned work separate from tested behavior. Preserve a worked example when a new subsystem changes what users see.

Suggested question for another chatbot: “Using this guide, explain one order from login through delivery and the resulting ML record. Identify each service, database write, event, retry and customer-visible state. Explain which timings were measured and which were generated. Flag anything the guide does not establish.”
