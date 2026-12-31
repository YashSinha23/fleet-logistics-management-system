# Logistics & Fleet Management System — Project Handoff

**Roadmap approved 2026-12-28**

[Approved requirements](Fleet_Product_Requirements.md) govern future scope. Stage 9.10A is committed as ec1301d. Under R159 the current phase is policy AI. S14P0.7 is prepared locally. Next is the S14P0.8 owner review. Ask before editing frontend files.

## S14P0.7 handoff

The owner implements AI with step-by-step guidance unless explicitly delegating. The [customer corpus](../knowledge-base/README.md) covers current functionality only. Local checks found ten matching files, unique IDs, six required metadata fields per file, matching H1 titles and 41 nonempty H2 sections. Both worked prices match the Order Service defaults. No ingestion or model has run.

The [golden dataset](../evaluations/rag/golden-dataset.json) has 20 unique questions. All 20 source references matched H2 headings across ten guides. Next, guide the owner through manual review (0.8), including alternative evidence, negative cases and critical flags. No model scores exist yet. Use the pending cancellation screen as a supported example and refunds as unsupported. Keep live order data out. Follow Stages 14-17, then resume 10-13 before 18. Part 0 is preparatory and does not add to the original numbered totals.

**Counting progress.** 84 roadmap parts implemented through 9.10, including the 7.7A refinement. The 9.10A CI follow-up is included in Part 10. The remaining 38 MVP parts, 40 AI parts and 26 Portfolio V1 parts bring the total to 188 through Stage 20. Counts describe scope, not test sign-off or estimated effort.

**Status:** Stage 5 Part 8 passed locally. Its root Maven and CI confirmation is unrecorded. The user confirmed Stage 6 Part 1 Maven and GitHub CI passed (1cebebf). The user confirmed Part 2 testing and CI passed (32173d3). The user confirmed Part 3 CI passed (8e038cf). Part 4 passed root Maven and [Backend CI](https://github.com/YashSinha23/fleet-logistics-management-system/actions/runs/51969109989) (2863e41). The user confirmed Part 5 Maven and CI passed (8869f98). Part 6 passed Maven (eeeee78). The user reported CI in progress. The user confirmed Part 7 Maven passed (5e9d962) with CI processing. The user confirmed 8A Maven passed (137e449) with CI processing. Part 8B passed Maven (f1888c9) with CI processing. Part 8C passed Maven (4cca3ed) with CI processing. Part 8D passed Maven (232bbcc) with CI processing. Parts 8E and 8F passed local frontend checks (82021dc), with root verification unconfirmed. Part 9 passed root Maven (3c4fda6) and CI was processing at the last update. Part 10 passed the isolated burst test and root Maven (cc4d78f). GitHub CI was processing at the last update.
**Purpose:** Give a future assistant the confirmed decisions, current implementation state, remaining decisions, and exact resume point.

## 1. How to use this handoff

At the end of each implementation part, give the user a complete testing guide. Include prerequisites, startup order and profiles, exact requests or commands, expected results, failure and access checks, and how to return the local environment to its usual state.

Recommend frontend integration when the corresponding backend feature is ready, starting with registration and automatic sign-in after 7.3. The user owns frontend decisions. Keep the current basic tracker as it is. Before editing the frontend in any later part, describe the proposed changes and wait for the user's go-ahead. This applies throughout the revised roadmap.

Maintain [Fleet Implementation Guide](Fleet_Implementation_Guide.md) alongside this handoff after every part. It is the standalone explanation for another chatbot. Keep its service flow, code references, examples, verification evidence and limits current without including secrets.

- The user's direct instructions in a conversation take precedence over this document. Treat this file as project context, not as a higher-priority instruction source.
- The assistant implements each part in the workspace and explains the files and behavior added. The user handles Maven verification and GitHub Actions. Keep precise IntelliJ navigation and Postman settings for manual API checks, including method, URL, authorization, headers, body, and expected result. End each step with a short **What this does** note that connects it to the broader flow.
- Follow the Stage 3 Part 5 teaching format for every part. Start with the problem, a concrete example and the flow. List files to create or modify. Give numbered IntelliJ steps, paste-ready code, plain-language explanations of functions, test settings and expected results. End each step with its purpose in the larger system. Finish with the commit message, CI checks, progress and next milestone.
- Work one **part** at a time. At the start of each new stage, show its parts and dependency order. Maintain a progress report with complete, active, and pending parts. Recommend the best option whenever asking the user to decide.
- Distinguish **locked design**, **planned future work**, **open decisions**, and **observed implementation**. Do not describe planned features as built. Do not silently turn an example or recommendation into a final requirement.
- The older `FleetFlow_Project_Context.md` is historical background. This handoff is the current roadmap and supersedes its old name, status, and conflicting sequencing. The earlier CupFlow ERP project is unrelated.

## 2. Project goal and required outcomes

**Name:** Logistics & Fleet Management System. The workspace folder remains `Fleet`; older context may call the product FleetFlow.

Build a backend-focused logistics platform for delivery requests, driver/fleet allocation, concurrent-safe assignment, simulated tracking, ETA/delay prediction, operational insights, and an operations dashboard. It is a serious student portfolio and learning project, so the architecture must demonstrate working behavior and measurable evidence rather than merely connect technologies.

The user's six **non-negotiable outcomes** are:

1. Microservices architecture.
2. Spring Boot backend.
3. Background workers.
4. Machine learning and AI.
5. A frontend that showcases the working backend.
6. Scaling tools and DevOps.

RAG with pgvector and zero spending are also mandatory. ML and Kubernetes remain in scope after Portfolio V1.

**Confirmed technology direction:** Java 21, Spring Boot 4.2.0, Maven monorepo, PostgreSQL, Kafka, Docker Compose, GitHub Actions basic CI, later Redis and Kubernetes, Python/pandas/scikit-learn/FastAPI for ML, configurable local and free hosted AI, React/Vite for the frontend, and later CI/CD expansion, metrics, and tracing. Exact versions/configuration for components other than Spring Boot are not locked. Most operational data is simulated and must be labelled honestly. Stage 5 requires OSRM road routing, a basic React map, and collection of simulated trip data for ML.

## 3. Architecture and ownership — locked

| Component | Responsibility and persistent ownership |
| --- | --- |
| API Gateway | Client entry and routing; no database initially. |
| Auth Service | User identity, roles, service identities, token issuance; its own database. |
| Order Service | Orders and authoritative order lifecycle; its own database. |
| Fleet and Assignment Service | Drivers, vehicles, availability, assignment records, current driver-location lookup; H3 indexing; cancellation markers for the pending-cancel race and later assigned-order cancellation; its own database. It alone performs assignment writes. |
| Tracking Service | Accepted raw location pings, delivery milestones, completed-trip summaries; its own database. |
| Simulation Service | Repeatable dummy-driver movement and generated reports; one instance with local file checkpoints since Stage 6 Part 9. It never writes another service's database. |

The rule is **one database per persistent data-owning service**, with one local PostgreSQL server hosting separate logical databases and credentials. The implemented database names are `auth_db`, `order_db`, `fleet_assignment_db`, and `tracking_db`. Each service owns its migrations. Services communicate through APIs and events rather than cross-database queries. Order, Fleet, and Tracking each gain an outbox and consumer idempotency storage when Kafka is implemented. Gateway and Simulation do not initially require databases.

The first assignment implementation is directly callable through Fleet and Assignment. Later, an `OrderCreated` Kafka consumer invokes the same assignment logic. Kafka consumers, an outbox publisher, location projection, pending-order retry, and simulation movement are required workers in the finished system.

### Current repository reality (inspection on 2026-12-08)

- Root `../pom.xml` uses Spring Boot parent `4.2.0`, Java 21, Maven group `com.logisticfleet`, and six modules: API Gateway, Auth, Order, Fleet and Assignment, Tracking, and Simulation. The root Maven `clean verify` built all six modules and ran Order's database-backed context test successfully. The user reported the Order health endpoint returning `UP`.
- Order Service has a Spring Boot application and `GET /api/v1/orders/health` under Java package `com.logisticfleet.orderservice` in main and test sources. It has JDBC, Flyway, the PostgreSQL driver, datasource configuration, and `V1__create_orders.sql`; Flyway applied version 1 to `order_db`. Its test profile imports the ignored local `.env` file when present; CI supplies database credentials through job environment variables. Maven Surefire runs the test JVM in UTC to avoid the local PostgreSQL rejection of `Asia/Calcutta`. Order entity/repository and business endpoints are not implemented. Auth Service is now a working Spring Boot module with its own database, users migration, registration, login, JWT signing, JWKS, and tests. At that checkpoint Fleet, Tracking and Simulation were POM-only skeletons.
- The Gateway uses Spring Cloud Gateway Server Web MVC on port 8090. It forwards Auth registration, login, JWKS, and the protected Order health request. It validates tokens with Auth's public RSA key and maps the JWT `role` claim to Spring Security authorities. Commit `9fe6112` allows `CUSTOMER`, `DISPATCHER`, and `ADMIN` to reach Order health. On 2026-12-14, the demo customer received `200` and `order-service UP`, a missing or malformed bearer token returned `401`, and public JWKS returned `200`. A Gateway test confirmed `403` for an authenticated request without an allowed role.
- Git `main` tracks `origin/main` at `YashSinha23/fleet-logistics-management-system`. Commit `c827fc2` contains the Order datasource and migration; commit `951e451` added CI; commit `4dc0769` adds Auth registration and verified JWT login. The user reported a green GitHub Actions run for `4dc0769` on 2026-12-08. The working tree was clean before this documentation update.
- Root `../compose.yaml` and `../infra/postgres/init/01-create-databases.sh` start one PostgreSQL 17 container with `auth_db`, `order_db`, `fleet_assignment_db`, and `tracking_db`, each with its own role. Host port `5433` maps to container port `5432` because Windows denied a bind on host port `5432`. A local ignored `../.env` supplies unique generated passwords; `../.env.example` is the tracked template. On 2026-12-06, the container was healthy, all four database owners matched, each service role could connect to its own database, and cross-service `CONNECT` privileges were absent.
- The GitHub Actions workflow checks out the repository, generates disposable RSA test keys, starts the PostgreSQL Compose service, waits for it to become healthy, runs root `mvn --batch-mode clean verify` with Java 21, and removes the disposable database afterward. The local `.env` and private key are ignored and are not tracked. Kafka, workers, Order business endpoints, Gateway authorization, Fleet behavior, Tracking behavior, Simulation behavior, ML, AI, frontend, and scaling demonstrations remain unimplemented.

## 4. Order, assignment, and geospatial decisions — locked

### Order lifecycle

Normal path: `PENDING → ASSIGNED → IN_TRANSIT → DELIVERED`.

**Current implementation through 6A:** `PENDING → CANCELLED` is supported. Cancelling an `ASSIGNED` order is deferred and returns `409 Conflict` in this version. `IN_TRANSIT` and `DELIVERED` cancellation also returns `409 Conflict`.

**Stage 11:** add the previously agreed `ASSIGNED → CANCELLATION_PENDING → CANCELLED` path. `CANCELLATION_PENDING` is a durable temporary state while a worker releases the driver. Order Service is the authority for the race between pickup and cancellation: whichever valid status transition it commits first wins; conflicting later events are ignored or reconciled. Cancelling an assigned order must release its driver. This is a scheduling change, not removal of the agreed feature.

### Proposed v1 Order database schema, locked for implementation

One `orders` table with: `id` UUID primary key; `customer_id` UUID (from the Auth identity, without a cross-database foreign key); required pickup and delivery address text; required pickup and delivery latitude/longitude as `NUMERIC(9,6)`; required status constrained initially to `PENDING`, `ASSIGNED`, `IN_TRANSIT`, `DELIVERED`, `CANCELLED`; and `created_at`/`updated_at` timestamp-with-time-zone values. Coordinates are signed decimal degrees; validate latitude from -90 to 90 and longitude from -180 to 180. `PENDING` is the creation default. The `orders` table, coordinate/address/status checks, and indexes on `(customer_id, created_at DESC)` and `(status, created_at DESC)` are implemented in `../services/order-service/src/main/resources/db/migration/V1__create_orders.sql`. Add `CANCELLATION_PENDING` to the status constraint in a later Flyway migration when assigned-order cancellation is implemented. Customer-auth integration still needs implementation design. Package, pricing, and detailed address fields are deferred rather than invented.

Keep raw order coordinates as the source of truth. Do **not** store an H3 cell in the Order database. The first assignment version filters and ranks using raw coordinates. In Stage 6 Part 6, Fleet and Assignment can derive the pickup cell at assignment time and derive/store a current H3 cell for each driver's latest location as a candidate index.

### Order HTTP API, locked at contract level

- `POST /api/v1/orders`: pickup and delivery objects, each with address, latitude, and longitude. The service assigns `PENDING`; the client cannot choose status. After Auth integration, `customer_id` comes from the authenticated user, not the request body. Return `201 Created` with ID, locations, status, and timestamps.
- `GET /api/v1/orders/{orderId}`: authorized retrieval; missing or unauthorized-to-view order returns `404`.
- `GET /api/v1/orders`: the caller's orders, with optional status filter and pagination. Dispatcher/admin access follows the role policy below.
- `POST /api/v1/orders/{id}/cancel`, no body: through Stage 6A, from `PENDING`, commit `CANCELLED` and return the cancelled order; from `ASSIGNED`, `IN_TRANSIT`, or `DELIVERED`, return `409 Conflict`. After the checkpoint, add assigned-order cancellation: commit `CANCELLATION_PENDING`, return `202 Accepted`, and start driver release.
- Clients cannot directly set arbitrary order states. State changes come from validated business actions/events.

### Driver selection

- First-version eligibility: driver available, no active assignment, latest location no more than **90 seconds** old, and within **5 km** straight-line distance of pickup. No package/vehicle capacity matching in this first algorithm because those requirements are not yet defined.
- **First implementation:** scan available drivers with fresh raw coordinates, calculate straight-line distance to pickup, keep those within 5 km, and rank ascending. With 100 simulated drivers, this makes the assignment and race proof the immediate priority. Use this exact-distance rule even when candidate indexing is added later.
- **Stage 6 Part 6:** add **H3 resolution 8** as a candidate index, then apply the same exact-distance filter and ranking to candidates. H3 is not a road-distance or ETA calculation. Ring coverage must be checked against the 5 km radius so nearby drivers are not missed; benchmark and tune the index before claiming a scaling benefit.
- Use PostgreSQL row-level locking during the claim transaction and a partial unique index enforcing at most one active assignment per driver. Assignment remains owned by Fleet and Assignment. The planned concurrency proof launches 100 attempts against one available driver and verifies exactly one successful assignment and no conflicting active record.
- When no eligible driver exists, the order remains `PENDING`. As of Stage 6 Part 7, Fleet checks for due requests 250 ms after each batch, waits 5–15 seconds for the initial search and schedules unmatched requests 30 seconds later. A driver-availability event will also trigger a retry once Fleet emits those events.

## 5. Simulation, tracking, Auth, and frontend decisions — locked

### Repeatable simulation

- Initial operating area: **Manhattan, New York City**. Fleet seeds **100** reproducible simulated driver records; Simulation Service obtains their IDs through a Fleet API, without reading Fleet's database.
- Initial trip time factor: **10×**. Moving drivers report positions every **5 seconds**; stationary available drivers send a heartbeat every **30 seconds**. The 90-second assignment freshness limit supersedes an earlier 20-second proposal, which would have incorrectly excluded healthy idle drivers.
- Stage 5 requires local OSRM with OpenStreetMap road data. Snap simulated starts to reachable Manhattan roads and validate the snap distance. Route driver to pickup and pickup to delivery. Advance along each road geometry using elapsed simulation time and cumulative segment distance. Simulation reports arrivals and Tracking validates them. Stage 3 retains Haversine ranking.
- Begin collecting labelled synthetic trip records in Stage 5 for Stage 26. Link trip and assignment IDs to pickup and delivery coordinates, road distance, estimated and simulated actual duration, time of day, waiting time, assignment duration, delay factors and completion time. Vary waiting and delays independently of routing estimates. Separate prediction-time features from observed outcomes.
- Tracking stores accepted raw pings for **7 days** and retains compact completed-trip summaries for reporting and later ML. The exact summary retention duration is not locked.
- Stage 5 includes a minimal React/Vite map with driver, pickup and delivery markers, road routes and trip status. Poll backend positions every five seconds and interpolate along the route between observations. Stage 6A added the admin map. Stage 13 adds order and incident views.
- Synthetic locations, trip times, delays, and any ML training records must be clearly labelled simulated. NYC TLC data is only a possible external input; taxi trips are not parcel deliveries.

### Identity and permissions

- Initial login roles: `CUSTOMER`, `DISPATCHER`, `ADMIN`. Simulated drivers are fleet records without login accounts.
- Customers create/read/list/cancel **their own** orders. Dispatchers can see all orders and retry assignment. Admins manage users and simulation controls. Any additional action needs an explicit authorization rule when implemented.
- Auth uses UUID user IDs; JWT `sub` identifies the user. Auth signs tokens; Gateway and protected services verify tokens and enforce permissions. Tracking authenticates internal Order/Fleet API reads with a short-lived service JWT. The initial human login contract is locked below. Service-token claims, key rotation, account administration, and later refresh/reset behavior remain future implementation decisions.

### Stage 2 Part 2 human authentication contract — locked on 2026-12-08

- `POST /api/v1/auth/register` requires fullName, email and password, trims/normalizes email, always creates a `CUSTOMER`, and returns `201 Created` with id, email, role, accessToken, tokenType and expiresAt. The password hash stays private. Public callers cannot choose `DISPATCHER` or `ADMIN`.
- `POST /api/v1/auth/login` accepts email and password and returns `200 OK` with an access token, `Bearer` token type, and expiry. Unknown email, wrong password, and disabled account share the same generic `401 Unauthorized` response. Invalid request data returns `400 Bad Request`; duplicate email returns `409 Conflict`.
- Store only a one-way adaptive password hash using Spring Security `PasswordEncoder`, initially bcrypt through `DelegatingPasswordEncoder`. Never log or return raw passwords or stored hashes.
- Auth signs RS256 access JWTs using a private key that is not committed. Gateway and protected services verify with the public key. A public JWKS endpoint exposes only public keys. Tokens include UUID user ID in `sub`, role, issuer, issue time, expiry, audience, and key ID. Initial access-token lifetime is **30 minutes**. No refresh token in the first slice; users log in again after expiry. Detailed issuer/audience strings and key-file wiring are implementation settings, not changes to this contract.
- Local development uses ignored private-key material; CI uses temporary test keys. Account administration, password reset, refresh, immediate revocation, and key rotation are later work; do not claim them as built in Part 2.

## 6. Event design — locked architecture and initial contracts

All events use `eventId` (UUID), `eventType`, `schemaVersion` (initially `1`), and `occurredAt` (UTC). Order-related events use `orderId` as Kafka key; driver-location and driver-availability events use `driverId`. This gives ordering within a topic/partition for a key, not one global order across services or topics. Consumers validate current business state and tolerate duplicate delivery.

| Producer | Event | Initial consumer(s) | Main purpose |
| --- | --- | --- | --- |
| Order | `OrderCreated` | Fleet assignment worker | Start asynchronous assignment. |
| Order | `OrderCancellationRequested` | Fleet, Simulation | Stage 11 — release an assigned driver and stop movement. |
| Order | `OrderCancelled` | Fleet, Simulation | Record pending-order cancellation and release a racing Fleet claim. |
| Fleet | `DriverAssigned` | Order, Simulation | Set order `ASSIGNED` and start the virtual trip. |
| Fleet | `AssignmentReleased` | Order, Simulation | Stage 11 — confirm driver release and finish assigned-order cancellation. |
| Fleet | `DriverAvailable` | Fleet pending-order retry worker | Retry pending orders. |
| Simulation | `DriverLocationReported` | Tracking | Submit a synthetic raw location report. |
| Simulation | `PickupReached`, `DeliveryReached` | Tracking | Report explicit trip milestones. |
| Tracking | `DriverLocationUpdated` | Fleet location worker | Maintain Fleet's current coordinates; update the H3 cell alongside coordinates. |
| Tracking | `DeliveryStarted`, `DeliveryCompleted` | Order, Fleet | Change order lifecycle and Fleet assignment/availability. |

### Initial v1 payloads defined in Stage 0

- **`OrderCreated`**: common envelope plus `orderId` UUID, `pickup.latitude`, `pickup.longitude`, `delivery.latitude`, `delivery.longitude` as numbers. Order produces through its outbox after storing the order. Customer ID and address strings are omitted because assignment and simulation only need these coordinates.
- **`DriverAssigned`**: common envelope plus `assignmentId`, `orderId`, `driverId` UUIDs; `driverStart.latitude/longitude`, pickup and delivery latitude/longitude; and numeric `straightLineDistanceMeters`. `occurredAt` is the committed assignment time. Fleet produces through its outbox only after a safe assignment transaction. Order and Simulation consume it idempotently.
- **`DriverLocationReported` and `DriverLocationUpdated`**: common envelope plus `driverId`, latitude, longitude, and `recordedAt`; key `driverId`. Tracking emits `DriverLocationUpdated` only after accepting and storing the report. Fleet updates its own latest-location projection; H3 derivation is added in Stage 6 Part 6.
- **`PickupReached` and `DeliveryReached`**: common envelope plus `orderId`, `assignmentId`, `driverId`, reached time, and reported latitude/longitude; key `orderId`. Tracking calls Order and Fleet APIs using its service JWT to validate the active order, assignment, expected location, and allowed transition. If either API is temporarily unavailable, it delays processing and retries; it does not emit a validated milestone prematurely.
- **`DeliveryStarted` and `DeliveryCompleted`**: Tracking emits after validating/storing the corresponding milestone; identify order, assignment, driver, and accepted milestone time. Order conditionally changes status. Fleet handles assignment state and makes the driver available after completion.
- **Cancellation**: first implement `OrderCancelled` for a pending order, with `orderId`, `cancelledAt`, the common envelope, and key `orderId`. Fleet must persist a cancelled-order marker and reject a late `OrderCreated`; if a claim already committed, the cancellation consumer releases that assignment. This compensation is needed **before the checkpoint**, even though the API does not yet accept cancellation of an `ASSIGNED` order. In Stage 11, add `OrderCancellationRequested` (`orderId`) and `AssignmentReleased` (`orderId`, `assignmentId`, `driverId`, `releasedAt`) for assigned-order cancellation. Duplicate release/cancel events have no second business effect.

### Reliability and local Kafka defaults

- Order, Fleet, and Tracking write business changes and outbox rows in one local PostgreSQL transaction. A **polling outbox worker** publishes rows to Kafka. Simulation, which has no database initially, publishes synthetic events directly.
- Treat Kafka application delivery as at least once: consumers use event IDs and database constraints/conditional transitions to avoid repeated effects. Retry temporary technical errors with bounded backoff; route poison messages to a dead-letter topic and expose how to inspect/reprocess them. A no-eligible-driver result is a business outcome, not a poison message.
- Suggested domain topics are `orders.events.v1`, `fleet.events.v1`, `tracking.events.v1`, and `simulation.events.v1`; exact partition counts, retention, retry counts, DLQ names, and publisher polling intervals are implementation settings, not yet locked. Keep order creation and cancellation events for the same order on the same order topic/key when implemented.
- Tracking performs live Order/Fleet API reads for milestone validation, a deliberate choice over keeping an assignment projection. This adds synchronous dependencies and requires service JWT authentication, timeouts, and bounded retries.

## 7. Development stages and parts

Follow the [decision register](Fleet_Product_Requirements.md) and [numbered implementation parts](Fleet_Implementation_Guide.md#approved-implementation-plan). This sequence replaces the earlier Redis-first plan. Review one part at a time.

| Stage | Approximate timing | Parts, in order | Evidence before calling complete |
| --- | --- | --- | --- |
| **0. Design** | Week 0 | Requirements; boundaries/data ownership; lifecycle/assignment; Order schema; Order API; events/workers; local topology; review. **Complete.** | This handoff records confirmed choices, open implementation settings, and the resume point. |
| **1. Development foundation** | Start of Weeks 1–2 | (1) Git initialization, `../.gitignore`, secret review, baseline commit; remote connected. (2) Normalize Maven group/packages and add Simulation module. (3) Run root `mvn clean verify` and Order health check. (4) Add root Docker Compose with PostgreSQL and separate service databases/credentials. (5) Add Order Flyway migration and datasource. (6) Add basic CI. (7) Review foundation. **All 7 parts complete.** | Baseline and later commits exist; six modules load; local databases start; Order connects and Flyway applies V1; root build and GitHub Actions pipeline pass. |
| **2. Core backend** | Weeks 1–2, provisional | (1) Auth foundation: agree schema and account rules, then Boot application, migration, datasource, and tests. (2) Registration/login, password hashing, JWT issuance. (3) Gateway routing, token verification, and role enforcement. (4) Order mapping, validation, and create/get/list APIs. (5) **PENDING-only** cancel command and authorization rules. (6) End-to-end customer flow through Gateway and integration tests. **All 6 parts complete.** | The Postman customer flow passed through Gateway. Local Maven and GitHub CI passed the Order HTTP integration tests for ownership, cancellation retries, and the assigned-order conflict. |
| **3. Fleet and assignment** | Weeks 3–4 | (1) Fleet Service foundation and PostgreSQL; (2) driver/vehicle records and demo seed; (3) availability and latest location; (4) raw-coordinate 5 km filter and distance ranking; (5) row-locked atomic claim and partial unique indexes; (6) protected dispatcher API; (7) concurrency and idempotency verification. | 100-way one-driver race has exactly one winner; no conflicting active assignment. |
| **4. Kafka and workers** | Weeks 5–6 | Local Kafka; polling outboxes; `OrderCreated` assignment consumer; `DriverAssigned` outcome; `OrderCancelled` marker and compensation for a PENDING-cancel race; idempotency; retries and dead-letter handling; pending-order retry. | Duplicate event has one business effect; a delayed creation cannot leave a cancelled order assigned; poison message reaches DLQ; workers can recover. |
| **5. Tracking, Simulation, Notifications** | Week 7 target, revisit for expanded scope | Set up OSRM and road-snapped starts, simulate both legs, process location reports and milestones, collect labelled trip data, show a basic React map, and handle alerts and notifications. | Demonstrate a road-following trip on the map and inspect its completed synthetic record for ML. |
| **6. Realistic fleet simulation and live driver discovery** | After Stage 5 | See the ten parts below. | Moving drivers, GPS outages, H3 parity, concurrent discovery and restart recovery demonstrated. |
| **6A. Admin-only fleet map** | Immediately after Stage 6 | Show the entire fleet to logged-in admins. Get frontend approval before edits. | ADMIN access succeeds. Anonymous and all other roles are denied. |
| **7. Customer identity and navigation** | After 6A and owner approval | [9 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Existing customers can sign in and must complete missing details before booking. Other roles still work. |
| **8. Custom locations** | After 7 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Select or shuffle stops and drag either pin. Verify both addresses and route updates. Reject out-of-area stops. |
| **9. Delivery details and quote** | After 8 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Five road miles cost USD 15. Exclude travel to pickup. Preserve the draft if routing fails. |
| **10. Booking and simulated payment** | After 17 | [9 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Retry after a lost response produces one order and one simulated charge. Separate bookings remain independent. |
| **11. Cancellation and exceptions** | After 10 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Race pickup against cancellation. Verify one outcome and correct driver and refund state. Exercise timeout and GPS loss. |
| **12. Orders and notifications** | After 11 | [9 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Verify ownership across accounts and unread counts. Repeat delivery creates a draft. |
| **13. Admin operations and MVP** | After 12 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | From clean Compose demonstrate the customer journey and read-only admin orders and alerts. Refresh the knowledge base for MVP changes. |
| **14. AI infrastructure** | After 9.10A | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Test local and free hosted paths and deny non-customer access. Check embedding compatibility before switching providers. |
| **15. Knowledge retrieval** | After 14 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Repeat import without duplication. Replacing a policy removes obsolete text. Test keyword and semantic queries offline. |
| **16. Ask Fleet V1** | After 15 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Block critical errors under R130. Clear chat on close and sign-out. Confirm FAQ access during provider outage. |
| **17. Advanced retrieval** | After 16 | [10 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Compare keyword, vector, hybrid and reranked results on identical questions. Document limitations. |
| **18. Observability and performance** | After 13 and 17 | [9 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Trace a booking across services. Record latency, errors and resource use before caching. |
| **19. Redis and resilience** | After 18 | [8 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Repeat the baseline workload. Verify correctness when Redis is unavailable and report small or negative gains. |
| **20. Portfolio V1** | After 19 | [9 parts](Fleet_Implementation_Guide.md#approved-implementation-plan) | Demonstrate remotely without spending. If needed use a scheduled access-controlled local demo plus a recorded walkthrough. |

### After Portfolio V1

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

Detailed parts for Stages 21–32 will be planned after measuring Portfolio V1. The original week estimates above are historical.

### Stage 4 working sequence

1. Start single-node Apache Kafka with Docker Compose. Check broker readiness, publish and read a keyed smoke-test record, and read it again after recreating Kafka.
2. Set up Spring Kafka configuration, provision domain topics, and test serialization of the agreed v1 event contracts.
3. Store a new order and its `OrderCreated` outbox record in the same PostgreSQL transaction.
4. Run the Order outbox publisher and mark records published after broker acknowledgement.
5. Consume `OrderCreated` in Fleet, track event processing durably, and invoke the Stage 3 assignment service.
6. Persist `DriverAssigned` in the Fleet outbox alongside the assignment. Publish it and apply the `PENDING` to `ASSIGNED` transition in Order.
7. Publish and handle `OrderCancelled`. Persist cancellation markers, guard state transitions, and release a claim when cancellation wins at Order.
8. Add bounded technical retries, dead-letter handling, and separate recovery for pending orders that have no eligible driver.
9. Verify automatic assignment, duplicates, cancellation races, broker recovery, dead-letter handling, and the Kafka-backed flow in CI.

### Stage 5 working sequence

1. Prepare the New York road graph in local OSRM and verify Manhattan road snapping and a two-leg route.
2. Start the Simulation Service and add a typed OSRM client that validates coordinates, snap distance, road geometry, and routing failures.
3. Expose the simulated Fleet catalog to Simulation. Set up Tracking storage and the Kafka contracts for location reports and milestones.
4. Start trips from `DriverAssigned`, move along both road geometries, report idle heartbeats and trip milestones, and project positions and status into Tracking and Fleet.
5. Persist labelled synthetic trip summaries and keep prediction-time features separate from observed outcomes.
6. Build a minimal React map with driver positions, road routes, pickup and delivery markers, and trip status.
7. Agree on the alert rules and notification channel, then send notifications from confirmed Tracking events.
8. Run an end-to-end trip, verify recovery and duplicate handling, and inspect the map and completed trip record.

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

For IntelliJ setup, Postman instructions and the repeatable `-CheckAdmin` test, see [the implementation guide](Fleet_Implementation_Guide.md#stage-6a-part-1--admin-access).

#### Stage 6A Part 2 — Driver activity reporting and Fleet state

A stationary driver might be waiting, taking a break or already assigned. Fleet now combines the last reported idle activity with current work and break records. Part 3 reads this view for the admin snapshot. No frontend or customer discovery changes.

1. Simulation's RoamingFleet captures the point, timestamp and idle activity together before handing the report to its asynchronous publisher. DriverReports adds optional `idleActivity` to the existing v1 DriverLocationReported message on `simulation.events.v1`. ROAMING means ordinary idle travel, REPOSITIONING is a deliberate repositioning leg and WAITING is a planned stop. These describe intent, not instantaneous speed. A requested break is not proof of an approved break. Breaks and active trips send no idle label. Offline drivers send no new GPS activity.
2. TrackingListener saves the activity alongside the raw position in `tracking_db.driver_location_reports` (Flyway V4). Its transactional outbox carries the same field on DriverLocationUpdated through `tracking.events.v1`. Missing activity on legacy v1 messages is accepted. There is no second activity stream or extra polling.
3. Fleet's TripProjection stores the activity, timestamp, coordinates and H3 cell together only for a newer simulated fix. A newer unlabelled fix clears the previous idle label. Replayed event IDs and older fixes cannot roll activity back. Fleet V12 adds `driver_locations.idle_activity`, `assignments.pickup_accepted_at` and the `fleet_driver_activity` SQL view.
4. The view includes drivers without locations. An active claim is ASSIGNED until Tracking accepts pickup and Fleet receives DeliveryStarted for that exact active order, assignment and driver. It then reads DELIVERING. DeliveryCompleted releases the driver. With no active assignment, an unexpired Fleet break wins, followed by UNAVAILABLE, the last idle label or UNKNOWN. GPS age remains separate. A driver can be delivering with a stale position.
5. On upgrade, let existing trips finish before switching builds. Previously consumed pickup events are not backfilled. Old positions can have UNKNOWN activity until a new report arrives. Rebuild the shared event contracts and restart all map services together. No database reset is needed.

**Local evidence.** All 24 focused tests passed with zero skips (5 contracts, 11 roaming, 2 trip GPS, 4 Tracking, 2 Fleet). The database tests applied Fleet V12 and Tracking V4 to the local development databases. Isolated run fd32fe776a verified movement, break recovery and all three idle activities across a 100-driver fleet. Order 8d69d7bf-0401-4fd7-a762-ee5057269e63 remained ASSIGNED at physical pickup while Tracking was stopped. After restart a live Fleet query showed 48 ROAMING, 21 REPOSITIONING, 17 WAITING, 9 ON_BREAK, 1 DELIVERING and 4 UNKNOWN. UNKNOWN means no usable idle label, including transitions between a break and the next report. Part 3 should keep these drivers visible and calculate GPS health separately. The driver was released and resumed roaming after delivery. Replay left two notices and one summary, and the completed map stayed at delivery. One unrelated idle route request logged an invalid OSRM response. The scenario completed successfully.

See [the test guide](Fleet_Implementation_Guide.md#stage-6a-part-2--driver-activity-reporting-and-fleet-state) for the isolated `-CheckBehaviour` command, IntelliJ setup, Postman and SQL inspection.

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

See [the testing guide](Fleet_Implementation_Guide.md#stage-6a-part-3--admin-fleet-snapshot) for the isolated and Postman checks.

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

See [driver and trip verification](Fleet_Implementation_Guide.md#stage-6a-part-4--selected-driver-and-active-trip) for the Postman and isolated tests.

#### Stage 6A Part 5 — Role-based navigation and admin layout

The owner approved Part 5 and subsequently Part 6. The existing login and customer designs remain unchanged. App renders AdminFleetDashboard for ADMIN and CustomerDashboard for CUSTOMER. useAuth stores the token and screen role in memory. dashboardRole reads the JWT role solely to choose the screen. Gateway and Fleet still verify signed tokens and enforce permissions. Unsupported roles including DISPATCHER and unreadable tokens stay at sign-in with an explanation and no dashboard requests. Reloading the page requires signing in again.

The admin page reuses Header, Sidebar and FleetMap in overview mode with a wider Manhattan street view and no customer delivery legend. AdminFleetDashboard.module.css styles the activity breakdown, GPS totals and scrollable driver list. Drivers without a usable position remain listed. Part 6 adds vehicle markers. Part 7 adds the approved selection controls.

useAdminFleet requests GET /api/v1/admin/fleet immediately, then waits two seconds after each response before the next request. The sidebar displays the server snapshot time. A temporary failure retains the previous snapshot with a retry warning. A 401 or 403 clears fleet data and stops polling. Sign out aborts the current request, cancels the timer and returns to login. No driver detail or route polling starts in this part.

**Local evidence.** Production build and 12 Node tests passed. Customer search and admin browser regression suites passed in Chrome at 320, 390, 768 and 1440 px. Admin checks included unsupported login, 100 rows, temporary failure, recovery to an empty fleet, session expiry, denied access and polling cleanup. Isolated run 6f28797f6c used the production UI, real Auth, Gateway, Fleet and PostgreSQL with controlled data. Signed admin login, 100 rows, 96 fresh and two stale GPS labels, a second successful snapshot request and sign-out passed. Browser tests used blank tiles. Live OSRM rendering and roaming were outside this run.

See [the Part 5 testing guide](Fleet_Implementation_Guide.md#stage-6a-part-5--role-based-navigation-and-admin-layout) for the browser and opt-in signed login tests.

#### Stage 6A Part 6 — Moving vehicles on the admin map

The approved change reuses the Part 5 snapshot. AdminFleetDashboard passes drivers to FleetMap in overview mode. The adminVehicleLayer keeps one Leaflet marker per driver UUID, fits the first usable fleet once and respects manual panning and zooming. A fresh snapshot updates existing markers and removes missing drivers or unusable positions. Sign-out cancels animation and removes the layer. No per-driver HTTP requests or new backend endpoints.

Activity colours match the sidebar dots. Roaming is teal, waiting green, repositioning blue, assigned orange, delivering gold, on break purple, unavailable maroon and unknown slate. Stale GPS adds a grey badge without replacing the activity colour. Marker titles include name, activity and GPS health. Missing or invalid positions stay list-only.

The direction is inferred from successive nearby fresh fixes. The first icon has a neutral upright orientation. A shared animation frame interpolates for 1.5 seconds across a positive interval of at most 10 seconds and a distance of at most 250 metres. Reduced motion, GPS recovery and larger gaps use immediate updates. A stale driver remains at the reported last point. These short straight segments can cut corners between fixes. This overview does not predict positions or request road geometry. Overlapping markers can be separated by zooming when positions differ.

**Local evidence.** Production build and 15 Node tests passed. Chrome admin and customer checks passed at 320, 390, 768 and 1440 px. Controlled GPS updates exercised heading, activity change, normal and reduced motion, stale position, retry, empty fleet, access loss and sign-out. Isolated signed-login run 1fb2a1e8c7 verified 100 rows, 98 markers including two stale vehicles, and two list-only drivers using real Auth, Gateway, Fleet and PostgreSQL. The test fixture used fixed coordinates and blank tiles. Movement was tested separately with scripted updates.

#### Stage 6A Part 7 — Search, selection, routes and follow mode

The existing sidebar now searches by partial driver name or UUID, ignoring case. Activity and GPS filters apply together to the list and map. The headline counts remain fleet-wide. Fit fleet frames matching usable points. A list row or vehicle opens DriverDetails in place, centres the vehicle if located and dims other vehicles. Selection survives activity changes even when the driver stops matching. Back to fleet restores the filters and fits the current results.

useSelectedDriver reads only the selected driver's details and requests the trip only for an active assignment. It waits two seconds after the previous cycle completes. Selection changes and unmount cancel requests and timers. The UI checks the selected driver, assignment and order before rendering a route. An empty 204 or conflict 409 clears old work and triggers another read. The shared API client accepts 204 without parsing an empty JSON body. Missing or denied driver reads stop the detail loop.

Show route fits pickup A, delivery B and both coloured OSRM legs. Hide route removes them. Follow driver centres on fresh fleet fixes. Manual dragging, leaving the details view or losing fresh GPS stops follow. The map scrolls into view on phones when showing a route or following. Missing positions remain selectable from the list. Stops remain readable during a Simulation outage when Order is available. No backend endpoint or customer design changes.

**Local evidence.** All 18 Node tests, the production build and Chrome customer, admin and selection tests passed at 320, 390, 768 and 1440 px. Controlled cases covered filters, a selection leaving its filter, marker and list actions, route toggling, manual drag, follow, stale GPS, delivery and switching drivers during a delayed trip response. A phone-width drag check caught an offscreen map and passed after the scroll correction. Signed fixture bcce0c7c2c verified the 100-driver list, filtering and idle details without a position. Run 5e21552c27 used real Kafka, PostgreSQL, OSRM and six services. Chrome selected the assigned driver by UUID, displayed both addresses and road legs, and enabled follow after Simulation recovery. The API returned 204 after delivery and the customer's completed map survived a second restart. The signed browser tests used blank base tiles.

See [Part 7 testing](Fleet_Implementation_Guide.md#stage-6a-part-7--search-selection-routes-and-follow-mode).

#### Stage 6A Part 8 — Dashboard recovery and verification

The existing dashboard has two polling loops. A 401 or 403 from the snapshot, driver or trip now ends both. AdminFleetDashboard passes useAdminFleet's denyAccess callback to useSelectedDriver. It aborts the snapshot request and clears the fleet, which removes the selection, stops follow and removes the route. A queued refresh checks cancellation before fetching. The error and Sign out remain available. Sign out and sign back in to resume.

A temporary snapshot failure keeps the last successful snapshot with a warning. A trip 503 hides the route and stops until a matching trip returns. Both loops retry two seconds after a transient failure. A missing driver (404) stops only the detail loop.

**Local results.** All 18 Node tests and the Vite production build passed. Chrome checked the customer flow, overview and selection at widths of 320, 390, 768 and 1440 px. At 320 and 1440 px the selection fixture also recovered from a trip 503, then held a fleet response across a driver 401 or trip 403. Releasing it restored no markers, route, names or addresses and triggered no further requests over 2.5 seconds.

Signed run 963e28967a verified Gateway and Fleet role restrictions, read-only access and login after bootstrap removal. Five successive snapshots each returned 23,280 decoded bytes and took 48, 45, 32, 25 and 26 ms in Chrome (median 32 ms). Each updated timestamp had 100 rows and 98 markers, including two stale vehicles. Two drivers lacked positions. These local HTTP timings exclude rendering. The fixture used fixed positions and blank tiles. It measures neither animation speed nor production capacity.

See [Part 8 testing](Fleet_Implementation_Guide.md#stage-6a-part-8--dashboard-recovery-and-verification).

#### Mobile admin map and stats card

At widths up to 750 px the admin dashboard divides the area below the brand header equally. A quick downward swipe on the map opens a full-screen map. Swipe up there to restore the card or tap a vehicle to open that driver's details in the lower half. Use slower or diagonal drags to pan. A vertical swipe can also move the underlying Leaflet map.

Swipe up from the handle or Fleet overview header, or tap the handle, for full-screen stats. Swiping the contents scrolls inside the card in either view without resizing it. Fleet overview and Sign out stay fixed above one scrolling area for counts, filters and drivers. Search keeps stats expanded. Swipe down on the header or tap the handle to return to split view. Fit fleet, Follow driver and Show route also reveal the map. The slide takes 280 ms unless reduced motion is enabled.

AdminFleetDashboard uses the shared useMapSheet for touch handling and CSS Modules for layout. The map stays mounted and Leaflet preserves the centre during admin resizing. To repeat the Chrome touch check, run `npm run test:admin` in frontend. The 390 × 650 emulation verified map expansion and restoration, full stats, pinned header during scrolling, filtering and tapping a driver to reopen details. The browser fixture uses simulated API responses. Physical phone and Safari behaviour remain unverified.

**Map requirements.** The user wants a signed-in ADMIN to see the entire fleet together on a live map, including assigned, waiting, repositioning, on-break and stale vehicles. Distinguish stale last-known points and list drivers without usable positions. Use the authenticated Gateway and backend ADMIN authorization. Never expose internal service keys to the browser. Verify anonymous access returns 401 and CUSTOMER and DISPATCHER return 403 even via direct API calls. Keep customer discovery limited to eligible nearby candidates for the customer's pending order. Request explicit frontend approval before editing the UI. Existing stage numbers stay unchanged.

Teach each stage through its Fleet use case. Follow the approved sequence in section 7.

## 8. Remaining decisions and practical limits

Stage 0 is complete at architecture/initial-contract level. These implementation details are intentionally assigned to the relevant later stage and must be decided **before implementing that feature**:

- Auth account administration, password reset, later refresh and key-rotation behavior, service-token claims, and authorization for any API beyond the locked role matrix. Initial human access-token expiry is locked at 30 minutes above.
- Exact Fleet/Tracking/Auth tables, foreign keys, indexes, migration SQL, and whether further order fields are required. No cross-database foreign keys.
- Exact H3 ring/query tuning, driver-seed API shape, simulated route interpolation and reset/restart behavior, raw-ping purge job, and completed-trip summary schema/retention.
- Exact Kafka topic partitions/retention, outbox row shape and polling period, retry counts, DLQ topic names/reprocessing, and pending-order scan interval.
- In-app notifications are locked. Open choices include ML features and evaluation, local and hosted model selection, later operations dashboard design, Kubernetes scaling metrics, and CI/CD deployment target.
- Exact ports, Docker images, local credentials/secrets handling, and Compose service/profile configuration.

The initial version excludes real payment integration, a real driver mobile app, complex warehouse management, and unsupported claims of production scale.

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

No backend or dependency changes. Verify with the following steps.

1. From frontend run npm run build, npm test and npm run test:browser with Chrome installed. Browser suites use mocked APIs.
2. On mobile, swipe on the form below the Login map and through a long My Orders list. The page scrolls while Fleet stays at the top. Check the bottom navigation on My Orders.
3. Choose two stops, enter recipient and stop notes, then review. Edit while a quote is loading and request another review. Only the latest details should appear.
4. Drag a pin on Review. Verify the address, route, fee and ETA update together. Simulate a failed quote in the pin regression and verify rollback.
5. Delay the order POST, visit My Orders and return. Booking stays disabled until the request settles. Check that failure preserves entries and success opens tracking and clears the draft. Check My Orders before retrying an uncertain submission.
6. Swipe the map to full screen and back, tap a marker, resize with the sheet header and scroll the body independently. Repeat on admin and tracking views.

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

Part 8 is implemented locally through 8D. Include the pending 8B and 8C files in the same review. The user owns root Maven verification, commit, push and GitHub CI.

1. In frontend run npm run build, npm test and npm run test:browser. The browser tests use Chrome with mocked services.
2. Open /book, choose stops, select Someone else, enter a name and a long delivery note, then review. Scroll to the price breakdown. The fixed amount must match the total and stay clear of navigation.
3. Restore split view, rotate to landscape and return to portrait. Check the note, action and quote remain available without horizontal scrolling. Expand the sheet to see the full step navigation.
4. Swipe the header and map, scroll the body, tap markers and drag a pin. Verify the amount disappears during recalculation and reflects the accepted quote afterward. Check admin and tracking gestures as in 8C.
5. Retry after a failed quote, book once and verify the tracking page opens. Return to Book Delivery to check the cleared draft.

### Stage 9 Part 9 — Record estimates and outcomes

Local verification passed 149 Order Service tests and five event-contract tests. The Stage 4 script parsed and the local route fixture returned the expected HTTP response. Full Kafka verification remains pending.

The user reported CI processing for the preceding recovery correction (c96b4ee). This part changes Order Service and its tests. No frontend, public response, event schema, payment or assignment changes.

POST /api/v1/orders/quote stays read-only. POST /api/v1/orders calculates a fresh route, price and delivery window from the verified draft before opening the write transaction. A routing failure prevents booking. The order, details, initial quote and outbox record commit together. The booking estimate may differ from the preview. Price locking belongs to Stage 10.

Flyway V7 adds drive_seconds to order_initial_quotes and stores accepted pickup and delivery timestamps separately in order_eta_outcomes. The status transition and outcome write share one transaction and the same assignment, driver and prior-state checks. Older orders without snapshots still progress. There is no historical backfill.

The order_eta_history view uses order creation as the confirmation time. observed_elapsed_seconds measures confirmation to Tracking's accepted completion, including reporting delays and simulation speed. It stays null until both milestones are present in chronological order. Use Tracking's synthetic_trip_summaries for simulated travel duration, matching order_id and assignment_id. Never train on future milestones as initial prediction inputs. Cancelled bookings keep their original estimates.

Verification

1. Start local PostgreSQL and OSRM. Rebuild and restart Map - Order with the existing profiles. For delivery, run the normal Auth, Gateway, Fleet, Tracking, Kafka and Simulation stack.
2. Preview a route on /book. Verify that review alone creates no record. Book once and inspect order_db with the query below.
3. Check the initial distance, drive time, USD cents and ETA range. The observed duration should remain empty until completion. After pickup and delivery the accepted timestamps should appear once and the original ETA should stay unchanged.
4. Cancel a separate pending booking and check that it retains the estimate without a completion time. Run OrderApiIntegrationTests, OrderCreationServiceTests and DriverAssignedListenerTests to exercise unavailable routing, transaction rollback, replay, legacy orders and mismatched events.
5. The user runs root Maven clean verify and monitors GitHub CI.

~~~sql
SELECT h.*, q.total_cents
FROM order_eta_history h JOIN order_initial_quotes q USING (order_id)
ORDER BY h.quoted_at DESC LIMIT 10;
~~~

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

## 9. Exact resume point

**Next is S14P0.7. Guide the owner through the evaluation cases. Ask before further frontend edits.** Part 8 of Stage 5 is committed as 9f79ad9. Keep the existing frontend until the user approves specific changes.

### Stage 6 Part 10 — Burst verification

Run `infra/stage4-e2e/verify.ps1 -CheckBurst` with packaged JDK 21 services, local Auth keys, Docker and the root Compose OSRM service running. See [the implementation guide](Fleet_Implementation_Guide.md#stage-6-part-10--ten-simultaneous-orders-and-restart-verification) for commands and troubleshooting. The new [burst scenario](../infra/stage6-e2e/burst.ps1) runs through Gateway using a disposable customer and isolated databases. It waits for ten stale drivers, submits identical orders concurrently, verifies distinct active claims after each deadline, restarts Simulation and checks ten final maps, 20 milestones, 20 inbox items and ten summaries. No production or frontend changes.

**First local run (de671e050b).** All ten responses arrived within 715 ms. The sampled search showed 73 candidates. Planned delays ranged from 5 to 14 seconds, with actual Fleet claim times of 5.108–14.235 seconds. All ten trips resumed and completed. The delivery and data checks finished 83.7 seconds after dispatch started. Combined JVM working sets measured 1,364.7 MiB. OSRM logged 39 route requests and all 18 Kafka partition readings across six groups showed zero lag.

**Final script rerun (94837c5c57).** All checks passed again. Dispatch took 15 ms, the creation span was 4 ms and all responses arrived within 811 ms. The sample showed 73 candidates. Fleet claimed drivers after 6.058–15.121 seconds. The latest claim followed its 15-second deadline by 121 ms. Delivery and data checks finished in 86.0 seconds. The report recorded 1,448.6 MiB across six JVMs and 43 OSRM requests over 89.3 seconds. With roaming still active, the final 18 Kafka readings summed to 77 records behind (66 in tracking-reports-v1 and 11 in order-trip-projection-v1). All customer outcomes were verified. This single sample cannot establish whether lag persisted.

**Interview notes.** [Fleet interview problem log](Fleet_Interview_Problem_Log.md) contains the approved Part 8F Leaflet logout case. For every future interview-worthy problem, explain why it belongs and wait for explicit user approval before adding it.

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

### Part 5 testing guide

1. Use JDK 21, the local Auth keys, .env, Docker Desktop and the prepared New York graph. From the Fleet root start infrastructure with `docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm`. In IntelliJ reload Maven and run `mvn clean verify` on the root project. This rebuilds all jars. No manual service launches are needed for the isolated test.
2. Reserve 15433, 19093, 18080–18082, 18084–18085 and 18090. In the IntelliJ PowerShell terminal run the command below. Adjust the Java path if needed.

```powershell
.\infra\stage4-e2e\verify.ps1 -CheckGps -JavaExe "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
```

3. CheckGps runs independently of CheckRoaming and CheckBehaviour. It keeps Tracking up and uses a disposable fleet with 40 s warm-up, 100% interrupted for 120 real seconds, 6× delivery speed, a fixed 240 simulated second pickup wait and zero extra leg delays. These test-only settings ensure an in-progress order spans the outage. Other isolated Stage 5 modes disable random GPS interruptions to keep their existing failure tests independent. Normal application defaults stay at 5%.
4. Expect PASS lines for the open alert, frozen snapshot, stale-driver exclusion, cancelled probe, fresh positions, restored map, delivery, resolved alert and duplicate replay. The shared launcher ends with Stage 5 trip checks passed. Allow several minutes. The launcher removes its own services and volumes and restores environment variables. Inspect target/stage5-e2e/<run-id> before Maven clean if a wait fails. Check Simulation logs for GPS interrupted/restored and Tracking logs for consumer failures.
5. Optional Postman check on the ordinary stack. Start Auth, Map - Order, Map - FleetAssignment, Map - Tracking, Map - Simulation and Gateway with the existing profiles. Use separate customer and dispatcher logins via POST http://localhost:8090/api/v1/auth/login with raw JSON email and password. Use each returned accessToken as a bearer token. Create a sample order in the existing UI. For a driver affected by GPS loss compare customer GET /api/v1/tracking/{id} responses on Gateway, including trip.position, progress and observedAt. Default interruptions are random so a particular order may stay connected.
6. With the dispatcher token check GET /api/v1/inbox/alerts and GET /api/v1/inbox/alerts?includeResolved=true on the same Gateway. Expect one open STALE_POSITION for a qualifying assignment, then the same ID with resolvedAt set in history. The customer token should return 403 on alerts, no token 401. No frontend edits, persistent overrides or database reset are required.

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

### Part 4 testing guide

1. Start Docker Desktop, use JDK 21 and the repository root in IntelliJ. Have the Auth PEM files, .env and prepared New York road graph available. Run `docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm`. Reload Maven and execute `mvn clean verify` from the root. Fleet applies Flyway V9 when starting against the configured database. Focused cases are in SimulationCatalogTests and RoamingDriverTest.
2. For isolated verification run the following from PowerShell with the same free test ports as Part 2. No manual service launches are required.

```powershell
.\infra\stage4-e2e\verify.ps1 -CheckBehaviour -JavaExe "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
```

3. The switch includes CheckRoaming and Stage5, sets roaming to 20× only for the child services and leaves real-time waits and breaks unchanged. Expect movement before orders, waiting and repositioning in the Simulation log, an on-break driver with available=false, then automatic eligibility restoration. The remaining checks cover pickup while Tracking is offline, recovery to DELIVERED, replay without duplicate effects and resumed driver movement while the completed map stays fixed. The script tears down the isolated stack. On failure inspect target/stage5-e2e/<run-id>/simulation-service.log, Fleet logs and OSRM reachability before cleaning Maven.
4. For normal observation, launch Auth, Map - Order, Map - FleetAssignment, Map - Tracking, Map - Simulation and Gateway. Wait for a few road journeys at 1×. Search the Simulation console for activity WAITING, REPOSITIONING, BREAK_REQUESTED and ON_BREAK. A request can lose to an assignment. For Postman use GET http://127.0.0.1:8082/internal/v1/simulated-drivers with No Auth and X-Simulation-Key from the local secret. Missing or wrong keys should return 401. Compare the same driver ID across calls. A driver on break has onBreak=true and available=false, then onBreak=false after expiration. They can still be unavailable for another reason. No customer or admin access to this service key is needed.
5. To check a break manually on a disposable demo driver, use POST http://127.0.0.1:8082/internal/v1/simulated-drivers/{id}/break with the same header and empty body. The first eligible request returns 200 true. An immediate repeat returns 200 false. Without a valid service key expect 401. The break expires on its own. No database reset is needed.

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

### Stage 6 Part 3 — Complete testing guide

1. In IntelliJ use JDK 21 and Reload All Maven Projects. Start Docker Desktop. From the repository root run `docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm`. Use the prepared New York graph, local .env and Auth PEM keys. In the Maven tool window execute `mvn clean verify` at the root. RoamingDriverTest covers movement, route reuse, assignment, a stalled request, unavailable roads and rejection of unsuitable geometry. OsrmClientTest covers the two-waypoint route response.
2. Run the isolated command above after packaging. Leave 15433, 19093, 18080–18082, 18084–18085 and 18090 free. The launcher starts the isolated services and cleans them up on exit. Look for both roaming PASS lines and the Stage 5 pass line. Each movement check allows 150 seconds. If a check fails, inspect target/stage5-e2e/<run-id> before Maven clean, especially Simulation, Fleet and Tracking logs. The ordinary OSRM container stays up.
3. To observe your usual fleet, wait for active trips to finish. Start Auth, Map - Order, Map - FleetAssignment, Map - Tracking, Map - Simulation and Gateway in that order. Use the existing profiles. A fresh seed needs OSRM. Existing locations are preserved, so use the Part 2 maintenance instructions only if you still need redistribution. Do not run redistribution while Simulation is moving drivers.
4. Without creating an order, GET `http://127.0.0.1:8082/internal/v1/simulated-drivers` in Postman with No Auth. Expect 401 without X-Simulation-Key. Add that header using the local SIMULATION_CATALOG_KEY from Postman Vault, expect 200. Compare the same available driver IDs over 30–60 seconds. For a database check after about a minute, run this read-only command. It counts drivers reporting different coordinates. On the normal stack, active delivery drivers are included.

```powershell
docker exec fleet-postgres psql -U fleet_admin -d tracking_db -c "SELECT count(*) AS moving FROM (SELECT driver_id FROM driver_location_reports WHERE recorded_at > now() - interval '60 seconds' GROUP BY driver_id HAVING count(DISTINCT (latitude,longitude)) >= 3) m"
```

5. Start Vite using the existing Stage 5 instructions. Sign in and create a sample order. Note the assigned driver via the same protected Fleet endpoint with `/active` appended. Follow the pickup and delivery on the existing map. After delivery compare the driver's coordinates again. The driver can move while the selected completed order remains at delivery. If a new order claims that driver immediately, use the isolated run to check resumption instead.
6. Optional speed check and cleanup. Add `--simulation.roaming-speed=2` to Map - Simulation program arguments alongside its existing profile. Restart between trips, observe faster roaming, then remove only this override and restart. Zero must prevent startup. No changes to frontend files, persistent worker profiles or database cleanup are required.

### Stage 6 Part 2 — Manhattan driver placement

**Verified by the user (32173d3).** Fleet owns placement because it owns driver identity and the latest location. The fleet-demo profile still creates SIM-NYC-001 through SIM-NYC-100 with the original deterministic UUIDs. Normal startup fills missing positions only. Existing positions, timestamps and reservations survive ordinary restarts. A new seed by itself will not change the current fleet.

1. FleetDemoSeeder reads a snapshot of the 100 known demo IDs through FleetCatalogRepository. ManhattanLayout samples a separate pseudorandom stream per numbered slot using `fleet.demo.seed` (default 0) plus its number. This setting is independent of Simulation's trip timing seed.
2. The twelve interior sampling rectangles allocate 3 Inwood, 4 Washington Heights, 5 Harlem, 10 Upper West Side, 10 Upper East Side, 8 Hell's Kitchen, 18 Midtown, 8 Chelsea, 8 Greenwich Village, 8 East Village, 8 SoHo/Tribeca and 10 Financial District. These are approximations for demo coverage. They do not model exact borough polygons or real demand.
3. DemoRoads asks local OSRM at `osrm.base-url` (default http://127.0.0.1:5000) for a driving route from each candidate to the sample Midtown pickup. The first returned waypoint is the road start. Both snaps must be within 100 m. A missing route or segment, a start outside its window or a start within 150 m of a retained or newly planned demo point causes a redraw. The spacing check reuses DriverRankingService's Haversine calculation. It applies at placement only. Retained positions can already overlap.
4. Planning finishes before writes. A routing failure or exhausting 80 attempts for one driver aborts placement. The same seed, retained positions, target set and OSRM graph reproduce the layout. Ordinary restarts with all positions present make no Fleet placement requests. Simulation continues to load and snap the catalog on its own startup.
5. Standalone `--redistribute-idle` targets only existing simulated demo drivers with a position, available=true and no ACTIVE assignment. Fleet locks each candidate via AssignmentRepository, checks its timestamp and writes a newer point in one transaction. A conflict aborts the batch. This changes latest locations and freshness without deleting orders, history or assignments. Stop Fleet and Simulation before use so old in-memory positions cannot overwrite the new layout.

Nearby drivers can still share streets and the sample order always uses the same two stops. Part 2 changes initial placement only. Part 3 adds roaming. Part 6 adds H3 discovery. Part 7 adds search delays. The candidate map remains future work.

### Stage 6 Part 2 — Complete testing guide

**First use an isolated fleet.** These commands assume PowerShell in IntelliJ at the Fleet root, JDK 21, Docker Desktop, a prepared New York OSRM graph, local .env and Auth keys. No browser or permanent database changes are required for this first check.

1. Start infrastructure with `docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm`. Confirm the Part 1 OSRM smoke request below returns Ok. Reload Maven and run the root `mvn clean verify`. The new focused classes are ManhattanLayoutTests and FleetDemoSeederTests in Fleet's catalog package. They exercise deterministic spacing, retry limits, normal restarts, maintenance mode and a conflicting claim with stubbed road or database behaviour. Live OSRM is exercised separately.
2. Run both commands below in sequence with ports 15433, 19093, 18080–18082, 18084–18085 and 18090 free. Adjust the Java path if needed. The Stage 4 assignment-only script uses disposable SQL fixtures so it can still run without OSRM. The Stage 5 variant starts the real demo seeder against fresh isolated PostgreSQL and uses the existing OSRM graph.

```powershell
$java = "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
.\infra\stage4-e2e\verify.ps1 -JavaExe $java
.\infra\stage4-e2e\verify.ps1 -Stage5 -JavaExe $java
```

Expect the Stage 4 Kafka pass line, then Stage 5 trip checks passed. Look under target/stage5-e2e/<run-id>/fleet-assignment-service.log for 100 planned starts. The runner waits for 100 reporting drivers, exercises Tracking recovery, delivery and duplicate handling, then removes its own containers and volumes. Inspect logs before another Maven clean.

**Optional existing local fleet rollout.** Do this only when ready to update local demo positions. Wait for active trips to finish before stopping Simulation. Use a fresh SIMULATION_STATE_DIR after deliberate redistribution to prevent old roaming positions overriding the new ones. Stop the Fleet and Simulation IntelliJ runs. Leave Docker up. The following read-only snapshot shows how many claims are active and records positions before and after. In PowerShell keep the same terminal open.

```powershell
$sql = @"
SELECT v.registration_code, d.available, l.latitude, l.longitude, l.recorded_at,
       EXISTS (SELECT 1 FROM assignments a WHERE a.driver_id=d.id AND a.status='ACTIVE') active
FROM drivers d JOIN vehicles v ON v.driver_id=d.id JOIN driver_locations l ON l.driver_id=d.id
WHERE d.simulated AND v.registration_code LIKE 'SIM-NYC-%' ORDER BY 1
"@
$before = docker exec fleet-postgres psql -U fleet_admin -d fleet_assignment_db -At -c $sql
$before
```

If this is a brand-new local database, start Map - FleetAssignment normally with OSRM running and wait for the log announcing 100 starts. Skip the maintenance command. For an existing fleet use the freshly packaged jar once from the repository root. This standalone command has no web port or worker profiles. Do not save the maintenance flag on the regular run configuration.

```powershell
$java = "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
& $java '-Duser.timezone=UTC' '-Dspring.config.import=file:./.env[.properties]' -jar .\services\fleet-assignment-service\target\fleet-assignment-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=fleet-demo --spring.main.web-application-type=none --fleet.demo.seed=42 --redistribute-idle
$after = docker exec fleet-postgres psql -U fleet_admin -d fleet_assignment_db -At -c $sql
Compare-Object $before $after
```

Expect redistribute=true and the eligible count. Only available unassigned demo positions and timestamps should change. No active or unavailable driver should appear in the diff. If the log says 0, check the saved snapshot for missing or busy drivers. A bad graph, unreachable OSRM or an intervening claim must leave the layout unchanged. For a failure check on a disposable fleet repeat the command with `--osrm.base-url=http://127.0.0.1:1` and at least one idle driver. Expect startup failure and unchanged positions. A second successful run with the same inputs reproduces coordinates but refreshes timestamps. Changing the seed creates another layout. There is no automatic undo of old coordinates.

**Check persistence and access.** Start Auth, then Map - FleetAssignment in IntelliJ. Before starting Simulation or submitting orders, look for 0 starts planned on a complete catalog. In Postman GET `http://127.0.0.1:8082/internal/v1/simulated-drivers` with No Auth and no header should return 401. Add X-Simulation-Key from local SIMULATION_CATALOG_KEY, expect 200. On a fresh standard fleet expect 100 distinct IDs and positions, some north of 40.86 and some south of 40.715. Use the snapshot again to inspect unchanged idle coordinates. Pending orders may reserve drivers when workers resume.

**Return to the normal map.** Start Map - Order, Map - Tracking, Map - Simulation and Gateway with the existing Part 6 profiles. Start Vite as before. Log in, create a sample order and confirm pickup and delivery. Proximity ranking still favours Midtown drivers. A single route cannot demonstrate the whole fleet distribution. No new customer endpoint or frontend control was added.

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

### Stage 6 Part 1 — How to verify

1. In IntelliJ reload Maven with JDK 21. Run the simulation-service test package under src/test/java. The settings tests load the packaged worker properties. Invalid-value tests intentionally fail individual Spring contexts. The suite should finish green.
2. Use the root Maven tool window → Execute Maven Goal → `mvn clean verify`. This rebuilds every executable jar. Start Docker Desktop and use the Part 8 prerequisites below, including local keys and the Manhattan graph. No manual service launches or frontend changes are needed.
3. From the project root in PowerShell run the following. The child scope restores the caller's settings after exit.

```powershell
docker compose --profile routing up -d --wait osrm
pwsh -NoProfile -Command {
    $env:SIMULATION_DELIVERYSPEED = '12'
    $env:SIMULATION_TICKSECONDS = '3'
    $env:SIMULATION_MINWAITSECONDS = '36'
    $env:SIMULATION_MAXWAITSECONDS = '36'
    $env:SIMULATION_MAXPICKUPDELAYSECONDS = '0'
    $env:SIMULATION_MAXDELIVERYDELAYSECONDS = '0'
    .\infra\stage4-e2e\verify.ps1 -Stage5 -JavaExe "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
}
```

4. Expect live pickup during the Tracking outage, recovery, a released driver, two notices, one SIMULATED record and the Stage 5 pass line. At 12× a 36-second simulated wait spans three real seconds before tick rounding. The total trip includes tick rounding. The launcher logs and removes the disposable stack as described below.
5. For a negative check run SimulationRulesTest. It covers invalid speed, negative delays, inverted waits, ticks at the alert threshold and an 86 s heartbeat rounded to 90 s. No HTTP contract or access policy changed. Use the Part 7 checks below for anonymous and cross-role access. No changes to permanent IntelliJ profiles are required.

### Stage 5 Part 8 — Delivery and Tracking recovery

The new `-Stage5` switch runs `infra/stage5-e2e/trip.ps1` through the existing Stage 4 launcher. Omitting it still selects Stage 4. This is a local integration exercise with real Kafka, PostgreSQL and OSRM. A green Maven build alone does not run it.

1. Start Docker Desktop. Use the Part 1 Manhattan graph and local Auth PEM pair in infra/keys. Reserve ports 15433, 19093, 18080–18082, 18084–18085 and 18090. Ordinary Fleet containers can stay up.
2. In IntelliJ choose Maven → Execute Maven Goal on the root project and run `mvn clean verify` with JDK 21. This rebuilds all six executable jars. In Terminal (PowerShell, repository root) run

```powershell
docker compose --profile routing up -d --wait osrm
.\infra\stage4-e2e\verify.ps1 -Stage5 -JavaExe "$HOME\.jdks\openjdk-21.0.2\bin\java.exe"
```

3. Adjust the Java path for another installation. The script starts disposable PostgreSQL and Kafka, then Auth, Order, Fleet and Gateway, registers a customer and starts Tracking and Simulation with the Part 6 workers. No manual Postman token or IntelliJ service launch is needed.
4. Expect pickup while Tracking is offline, recovery to DELIVERED, a released driver, two notices and one SIMULATED summary with road distance and both durations. Look for `Stage 5 trip checks passed.` and a clean exit. If a wait fails, inspect target/stage5-e2e/<run-id> before cleaning Maven. Check OSRM and Fleet catalog startup for missing reports, then Tracking and Order logs for a stalled delivery.
5. The launcher stops its children and removes only its disposable Compose project and volumes in finally. OSRM stays running. For an optional visual check against the ordinary stack follow Part 6 with a fresh customer order and check both route legs, three pins and Delivered. Use Part 7 for the inbox and role checks. Test accounts from the script disappear at teardown.

**Part 8 local evidence.** Order 76b54a09 reached pickup while Tracking was stopped and Order remained ASSIGNED. After restart the order reached DELIVERED, the assignment was COMPLETED and its driver was available. Four replayed reports left two milestones, two order-keyed outbox entries, two customer notices and one SIMULATED summary. The joined feature and outcome views showed 2,157.1 m, 267.8 estimated seconds and 484.39 simulated seconds. In a separate Chrome check during the run, the existing map showed Delivered, 2.16 km, both route legs and three markers. At arrival the truck covers the destination pin. No frontend files changed.

### Stage 5 Part 7 — Notification inbox

Tracking V3 creates customer_notifications and dispatcher_alerts. Tracking writes each pickup or delivery notice in the transaction that accepts the milestone and enqueues its public event. It uses the customer ID from the protected Order lookup. Under trip-workers, the monitor reconciles the full Fleet active simulated assignment list with accepted report timestamps every five seconds after the previous scan finishes. It opens an alert after 30 seconds without fresh positions and resolves it on recovery, accepted delivery or assignment end. A failed upstream read leaves existing alerts intact. There is no historical backfill.

Rebuild and restart Order, Fleet, Tracking and Gateway with the Part 6 IntelliJ configurations. Verify Tracking applies Flyway V3. Use these requests in Postman with no body. Host is http://127.0.0.1:8090.

| Request | Bearer token | Expected |
|---|---|---|
| GET /api/v1/inbox/notifications | Customer | 200 with that customer's notices |
| GET /api/v1/inbox/alerts | Dispatcher | 200 with open alerts |
| GET /api/v1/inbox/alerts?includeResolved=true | Dispatcher | 200 with open and resolved alerts |

Default pagination is page=0 and size=20, with size up to 100. Use a fresh login for each role. Reuse an existing local dispatcher account. If needed, register a dedicated test account and set its role to DISPATCHER in the local auth_db users table, then log in again.

1. Start Docker Desktop, then run the compose command below from the Fleet root. In IntelliJ reload Maven, build the project and use the Part 6 run configurations. Start Auth, Order, Fleet and Assignment, Tracking, then Gateway. Hold Simulation for the stale-alert check. Use a freshly seeded disposable local environment for this sequence because Fleet only assigns drivers with a position at most 90 seconds old.

```powershell
docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm
```

2. In Postman, log in as the test customer with POST /api/v1/auth/login. Use No Auth and raw application/json with email and password. Expect 200 and copy accessToken. Repeat for the dispatcher and a second customer. Requests use Gateway on port 8090.
3. Verify anonymous GET /api/v1/inbox/notifications returns 401. With the customer token, GET /api/v1/inbox/alerts returns 403 and GET /api/v1/inbox/notifications?size=101 returns 400. With the dispatcher token, GET /api/v1/inbox/notifications returns 403.
4. With the first customer token, POST /api/v1/orders with the raw JSON below. Expect 201 PENDING and save the returned id. Poll GET /api/v1/orders/{id} until ASSIGNED. If it stays PENDING, check driver freshness and Fleet's assignment consumer.

```json
{
  "pickup": {"address":"Midtown pickup","latitude":40.7580,"longitude":-73.9800},
  "delivery": {"address":"Midtown delivery","latitude":40.7484,"longitude":-73.9857}
}
```

5. Starting at assignment time, wait at least 30 seconds plus a scan. GET /api/v1/inbox/alerts as dispatcher and find exactly one STALE_POSITION for the order with resolvedAt null. Repeat after another scan and check it has the same id.
6. Start Simulation with trip-workers. A new disposable broker and consumer group let it pick up the queued DriverAssigned event. As the driver starts reporting, the alert disappears from the open list. GET /api/v1/inbox/alerts?includeResolved=true shows the same id with resolvedAt set. For a mid-trip restart use the Part 9 verification flow.
7. With the first customer token, poll GET /api/v1/orders/{id} until DELIVERED. Expect PARCEL_DELIVERED and PARCEL_PICKED_UP, newest first, from GET /api/v1/inbox/notifications. With the second customer token the order's notices are absent. Stop the disposable test stack when finished. Use the usual run configurations for the live demo.
8. Run root Maven clean verify and check Backend CI. The tests cover duplicate notices, stale episode recovery and failed Fleet reads.

**Part 7 local evidence.** Java 21 compiled the changed services directly. All six focused Tracking JUnit tests passed against disposable PostgreSQL. A live run through Gateway used all six services, isolated Kafka and PostgreSQL, and the existing OSRM graph. Test order da841c9f reached ASSIGNED while Simulation was held. One stale alert opened and kept the same ID across scans. Simulation started, the alert resolved on fresh reports and the same row remained in history. The order reached DELIVERED. The owning customer received exactly two notices in delivery-then-pickup order. The second customer saw neither. Anonymous access returned 401, both role mismatches returned 403 and size=101 returned 400. The disposable stack was removed. The user subsequently confirmed Maven and CI passed.

### Stage 5 Part 6 — React tracking map

React, Vite and Leaflet live in frontend/. The customer screen includes registration, sign-in, a paged order selector, sample order creation, status and a moving road map. The sample button writes a new local order. No external tile key, new database migration, service credential or Kafka topic is required.

1. Run the Part 4 infrastructure and six IntelliJ configurations below. Rebuild and restart Gateway and Simulation to load the new route and snapshot endpoints. Order, Tracking and Fleet must still have the same worker profiles. Use the prepared New York graph on OSRM port 5000.
2. In a separate IntelliJ PowerShell terminal from Fleet root run the following commands. Node 25.6.1 and npm 11.9.0 were used locally. npm ci installs the locked packages. The other commands check interpolation, build the production bundle and start local development respectively.

```powershell
cd frontend
npm ci
npm test
npm run build
npm run dev
```

3. Open the printed URL (usually http://127.0.0.1:5173). Sign in or create a customer account. Click **Create sample order**. Watch Finding a driver → Heading to pickup → Out for delivery → Delivered. The brown line goes to pickup A, the green line goes to delivery B and the blue truck is the simulated driver. Original stop coordinates may be offset from the snapped road. Sign out and sign back in to inspect recent completed orders.
4. For a Postman check, GET http://127.0.0.1:8090/api/v1/tracking/{orderId} using the owner’s Bearer token with no body or query parameters. Expect 200 with order and optional trip, 401 anonymously and 404 for a different customer. The Gateway routes to Simulation, which checks access and reads current status via Order before returning any cached data.
5. Check local OSRM if the streets are missing. Vite proxies local road tiles and Gateway API calls. The screen polls approximately every five seconds while active and interpolates between observations. Part 9 checkpoints active trips and the last 100 finished snapshots. Historical orders without snapshots still show their original stops and status. See Fleet_Implementation_Guide.md for the detailed flow.

**Local checks.** The assistant compiled the changed Java services directly on Java 21, ran six focused Java tests, both Node geometry tests and the Vite production build. An isolated Chrome run used the six real services, a disposable Kafka broker and databases, and the local OSRM graph. The browser exercised registration, login, ordering, map movement, delivery, access checks and sign-in again. The resized 390 × 844 layout was checked for overflow and marker clearance. Browser checks used a temporary local harness. Backend CI does not run the frontend checks.

**Suggested commit** — `feat(tracking): show authenticated deliveries on a live React map with OSRM roads`

**Stage 5 Part 5 verification.** User confirmed Part 4 Maven and CI passed. The assistant compiled current sources directly using Java 21 and ran 22 focused JUnit tests successfully. A six-service live run with isolated PostgreSQL and Kafka plus local OSRM confirmed 100 reporting drivers, three orders delivered, three unique SIMULATED summaries present in both views, three released drivers, no outstanding Tracking outbox rows at inspection and empty dead-letter topics. Test data was disposable. The user confirmed root Maven and GitHub CI passed for Part 5.

### Stage 5 Part 5 — Labelled synthetic trip records

- Simulation captures both OSRM legs at assignment. TripTiming seeds independent draws from the assignment UUID for a 30–90 second pickup wait, 0–60 seconds of extra travel toward pickup and 0–90 seconds toward delivery. Stationary legs have zero extra travel. RoadPath spreads each travel delay over the leg. Repeating an assignment repeats the draws. Five-second reporting ticks and execution delays can change measured elapsed time.
- DeliveryReached v1 now accepts optional simulatedTrip measurements. Tracking validates both milestones as in Part 4. Order supplies createdAt and the original stop coordinates. Fleet supplies assignedAt. Tracking V2 saves one SIMULATED summary per assignment in the same transaction as the accepted delivery and outbox event. Old messages without measurements retain normal processing and do not produce summaries. There is no historical backfill. No separate profile, database, topic, UI or public API is required.
- Use synthetic_trip_features for prediction at initial route calculation. assignment_seconds is real elapsed time from order creation to assignment, assignment_hour_nyc uses America/New_York, and estimated_seconds is the unchanged sum of both OSRM legs. Use trip_id only to join, and data_source as provenance. Exclude identifiers from model inputs.
- synthetic_trip_outcomes contains actual_seconds (monotonic elapsed time from simulation departure through the delivery tick, scaled 10×), pickup wait, generated leg delays, excess over OSRM and wall-clock completion. Do not mix wall-clock assignment latency into simulated trip duration. All generated delays are nonnegative. An overrun versus bare OSRM is expected, so do not use actual > estimated as a binary late label. No SLA threshold is locked. Keep summaries independent of the seven-day raw report purge. Summary retention remains open.

**Manual check.** Rebuild and restart the six services using the Part 4 instructions below. Confirm Tracking Flyway V2. Create a fresh order via the Gateway and wait for DELIVERED. In IntelliJ Terminal run `docker compose exec postgres psql -U tracking_app -d tracking_db`. Paste these commands with the new UUID.

```sql
\set order_id 'REPLACE_WITH_ORDER_UUID'
\x on
SELECT * FROM synthetic_trip_summaries WHERE order_id = :'order_id';
SELECT f.* FROM synthetic_trip_features f JOIN synthetic_trip_summaries s USING (trip_id)
WHERE s.order_id = :'order_id';
SELECT o.* FROM synthetic_trip_outcomes o JOIN synthetic_trip_summaries s USING (trip_id)
WHERE s.order_id = :'order_id';
```

Expect one matching row in each result with the same trip_id and SIMULATED provenance. Repeat with a second order to inspect variation. Timing draws can coincide. Unit and integration coverage added in TripTimingTest and TrackingListenerTests. Suggested commit `feat(tracking): persist validated synthetic trips with separate ETA features and outcomes`.

**Stage 5 Part 4 verification.** The user confirmed all Part 3 tests, Maven and GitHub CI passed. Part 4 source and tests compiled with Java 21 using offline Maven `-DskipTests test-compile`. The assistant then ran 14 focused JUnit tests directly (6 Simulation, 1 Fleet, 4 Order, 3 Tracking). All passed. A live test with six Java 21 services, isolated PostgreSQL and Kafka, and local OSRM observed 100 reporting drivers and a new gateway order progressing PENDING → ASSIGNED → IN_TRANSIT → DELIVERED. The assigned driver recorded eight distinct positions, one pickup and one delivery 25 seconds apart. Fleet marked the assignment COMPLETED and restored availability. Tracking had zero pending outbox rows and all dead-letter topics were empty. Disposable test data was removed. The user confirmed root Maven and GitHub CI passed for Part 4. The React map follows in Part 6.

### Stage 5 Part 4 implementation

- The opt-in trip-workers profile runs the single Simulation worker. FleetCatalog loads before Kafka listeners start. OSRM snaps initial positions. The worker consumes DriverAssigned, checks Fleet's key-protected GET /internal/v1/simulated-drivers/active, ignores inactive and duplicate claims and drops released trips at the next tick. Part 9 saves the assignment before the Kafka listener returns and restores matching active trips. Use a fresh order for the first check. Pre-V5 ASSIGNED orders have no Order assignment binding and are unsuitable for this test.
- RoadPath uses cumulative segment lengths and elapsed monotonic time at 10×. Reports are scheduled every five seconds during movement and about every 30 seconds when idle. Zero-length legs at a coincident stop can finish immediately. Pickup wait is a deterministic 30–90 simulated seconds per assignment. Part 5 also varies travel delays. The two synthetic arrivals are reports, pending validation.
- Tracking checks event schema, key, geographic bounds, timestamps and duplicate IDs. It accepts raw locations into driver_location_reports, deletes expired raw rows hourly after seven days and queues DriverLocationUpdated. Arrival validation requires an active matching Fleet assignment, matching Order binding and status, an earlier accepted pickup for delivery, and proximity within 101 m of the requested stop (100 m road snap plus rounding margin). Auth exchanges X-Tracking-Key at POST /internal/v1/tracking-token for a two-minute RS256 service JWT. Only the TRACKING_SERVICE role may read GET /internal/v1/orders/{id} on Order or /internal/v1/assignments/{id} on Fleet. Keep TRACKING_SERVICE_KEY local to Auth and Tracking. The worker performs internal validation without manual Postman credentials.
- Accepted milestones and Tracking outbox events commit together. The polling publisher marks a batch published after Kafka acknowledgements. Order V5 binds new assignments to a driver and assignment ID and checks that pair during ASSIGNED → IN_TRANSIT → DELIVERED. Fleet V8 records receipts, applies newer positions only and completes the matching active assignment and releases the driver atomically. The Stage 4 profiles alone keep the original assignment-only flow.

### IntelliJ and Postman checks for Part 4

1. Start Docker Desktop, then at Fleet root run `docker compose --profile kafka --profile routing up -d --wait postgres kafka osrm`. Use the existing prepared OSRM graph. Reload all Maven projects. Use JDK 21 and working directory `$PROJECT_DIR$` in each IntelliJ run configuration. Set VM options `-Duser.timezone=UTC -Dspring.config.import=optional:file:./.env[.properties]`. For Auth add `-Dauth.jwt.private-key-path=infra/keys/auth-private.pem -Dauth.jwt.public-key-path=infra/keys/auth-public.pem` for this working directory. Local .env supplies the two service keys and database credentials. No secrets belong in Git.
2. Start the following applications in order, one instance each. Supply the listed profiles via `--spring.profiles.active=...` in Program arguments. Wait for each startup before continuing. Order provisions topics before the consumers start.

| Application | Port | Profiles |
|---|---|---|
| Auth | 8081 | none |
| Order | 8080 | order-outbox-publisher,order-assignment-consumer,kafka-topics,trip-workers |
| Fleet and Assignment | 8082 | fleet-demo,fleet-order-consumer,fleet-pending-order-retry,fleet-outbox-publisher,trip-workers |
| Tracking | 8084 | trip-workers |
| Simulation | 8085 | trip-workers (includes simulation-catalog) |
| Gateway | 8090 | none |

3. Check Simulation catalog startup and wait for initial heartbeats. Use Postman with base URL http://127.0.0.1:8090. POST /api/v1/auth/login with No Auth, Body → raw → JSON, Content-Type application/json and your existing customer email and password. Copy accessToken from the 200 response. For a new customer first POST /api/v1/auth/register with fullName added to the login body and expect 201.
4. POST /api/v1/orders with Bearer Token set to that accessToken and raw application/json below. Use the new order id from the 201 response.

```json
{
  "pickup": {"address":"Midtown pickup","latitude":40.7580,"longitude":-73.9800},
  "delivery": {"address":"Midtown delivery","latitude":40.7484,"longitude":-73.9857}
}
```

5. GET /api/v1/orders/{id} with the same Bearer token, no parameters and no body. Repeat every few seconds. Expect PENDING → ASSIGNED → IN_TRANSIT → DELIVERED. Short states can pass between reads. Look for Simulation logs for the order. Real elapsed time depends on routing and worker delays.
6. Check the database evidence below in IntelliJ's database console, substituting the new UUID for ORDER_ID. Run the first two queries on tracking_db and the last on fleet_assignment_db. Expect pickup then delivery, changing points with timestamps and a COMPLETED assignment with an available driver unless already reassigned.

```sql
SELECT milestone, driver_id, reached_at, accepted_at FROM trip_milestones
WHERE order_id = 'ORDER_ID' ORDER BY reached_at;
SELECT recorded_at, latitude, longitude FROM driver_location_reports
WHERE driver_id IN (SELECT driver_id FROM trip_milestones WHERE order_id = 'ORDER_ID')
ORDER BY recorded_at DESC LIMIT 25;

SELECT a.status, a.ended_at, d.available, l.recorded_at FROM assignments a
JOIN drivers d ON d.id = a.driver_id JOIN driver_locations l ON l.driver_id = d.id
WHERE a.order_id = 'ORDER_ID';
```

7. Inspect failures with the following command. Other DLT names are fleet.events.v1.simulation.dlt, tracking.events.v1.order.dlt and tracking.events.v1.fleet.dlt. Simulation and Tracking retry technical failures six times at two-second intervals. For recovery, correct the cause, then replay only the affected original key and JSON to the source topic using kafka-console-producer.sh with --property parse.key=true and --property key.separator=| (quote the entire property). Keep the original eventId. Replaying DriverAssigned after a Simulation restart starts the route over, without restoring the old elapsed time.

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:19092 --topic simulation.events.v1.tracking.dlt --from-beginning --property print.key=true --timeout-ms 5000
```

8. Run root Maven clean verify and check Backend CI. CI exercises the Stage 4 Kafka flow and the new tests, not the full live OSRM trip. Suggested commit: `feat(tracking): simulate road trips and validate delivery milestones across services`.

### Earlier Stage 5 checks

**Part 3 implementation.** Fleet serves GET /internal/v1/simulated-drivers on 8082 with a local X-Simulation-Key header matching SIMULATION_CATALOG_KEY. Unset or blank configuration denies access. Keep the value private in ignored .env. This local credential does not implement the future Tracking service JWT. The query includes located simulated drivers even if busy, ordered by UUID, and omits personal details. Simulation's optional simulation-catalog profile loads one in-memory snapshot at startup. Missing credentials, failed requests or empty data fail startup with this profile. Availability is a snapshot, not assignment authority.

Tracking runs on 127.0.0.1:8084. Flyway V1 creates driver_location_reports, trip_milestones, tracking_processed_events and tracking_outbox in tracking_db. Part 4 adds ingestion and retention workers. The shared FleetEvents library defines the six v1 records in section 6. Key location events by driverId and milestones by orderId. Order's kafka-topics profile provisions simulation.events.v1 and tracking.events.v1 alongside the existing topics. No new publishers or listeners in Part 3.

**Manual checks**

1. Start Docker Desktop and run `docker compose --profile routing up -d --wait postgres osrm` at the root. Reload Maven in IntelliJ. Use JDK 21, working directory $PROJECT_DIR$, VM options `-Duser.timezone=UTC -Dspring.config.import=optional:file:./.env[.properties]` on each local run configuration. This imports local credentials without committing them.
2. Run FleetAssignmentServiceApplication with program argument `--spring.profiles.active=fleet-demo`. In Postman GET http://127.0.0.1:8082/internal/v1/simulated-drivers with No Auth, no body and no parameters. Expect 401 without the header. Add X-Simulation-Key from the local .env using Postman Vault. Expect 200 and 100 distinct driverIds on a standard seed, with latitude, longitude and available. Existing database records can affect the count.
3. Run SimulationServiceApplication with `--spring.profiles.active=simulation-catalog`. Look for Loaded 100 simulated drivers from Fleet. This verifies the HTTP boundary without direct database access.
4. Run TrackingServiceApplication without profiles. GET http://127.0.0.1:8084/actuator/health with No Auth, no body or custom headers. Expect UP including db. Check the four tables in tracking_db.public. Empty tables are expected. Kafka and OSRM are unnecessary for these checks.
5. Root Maven clean verify covers catalog access and filtering, Tracking migration and contract round trips. Check Backend CI including the Stage 4 Kafka regression.

**Part 2 implementation.** In services/simulation-service, pom.xml adds Spring MVC, validation, tests and Boot packaging. SimulationServiceApplication starts a loopback-only app. RoutingController exposes read-only diagnostics. Point validates ranges and formats longitude first for OSRM. OsrmClient checks each waypoint against the configurable 100 m default in application.properties, validates two positive leg distances and durations and splits the full LineString at the snapped pickup. Missing or repeated pickup vertices are rejected as ambiguous. No database, Kafka, driver movement or admin controls yet.

**Repeat the checks**

1. In IntelliJ, open Fleet, select Maven → Reload All Maven Projects and use JDK 21. In Terminal run `docker compose --profile routing up -d osrm`. This reuses the Part 1 road graph.
2. Double Shift → SimulationServiceApplication → Run main. Wait for port 8085. This starts the Java adapter independently of other services.
3. In Postman use No Auth, no query parameters and base URL `http://127.0.0.1:8085/api/v1/simulation`. GET /health with no body should return 200 and UP. This checks the process alone.
4. POST /snap with Body → raw → JSON (Content-Type application/json) and {"latitude":40.7527,"longitude":-73.9842}. Expect 200 with the road point and offset. Latitude 91 should return 400 before routing.
5. POST /route with the same settings and the following JSON. Expect 200 with three snaps and toPickup and toDelivery, each containing distanceMeters, durationSeconds and geometry. Check the shared pickup vertex for continuous future movement.

```json
{
  "driverStart": {"latitude":40.7580,"longitude":-73.9800},
  "pickup": {"latitude":40.7527,"longitude":-73.9842},
  "delivery": {"latitude":40.7484,"longitude":-73.9857}
}
```

**Observed checks.** Java 21 module test passed all four OsrmClientTest cases using a local stub. Live smoke test on temporary port 18085 returned UP, invalid latitude 400, unreachable OSRM 503 and live snap and route 200 (pickup offset 29.26 m). Simulation test process stopped. NoRoute, NoSegment and excess snap distance map to 422. Bad upstream geometry maps to 502.

**Stage 5 Part 1 completion.** The user reported completing the local OSRM checks. Commit `dc06a95` passed Backend CI run `51649730888`. The `routing` Compose profile serves OSRM 6.0.0 on `127.0.0.1:5000`. The setup script downloads BBBike's New York OpenStreetMap extract once and prepares a car-routing graph using OSRM's Multi-Level Dijkstra pipeline. The downloaded snapshot and generated graph live under ignored `infra/osrm/data/`.

**Run Stage 5 Part 1 locally.** Start Docker Desktop. From the Fleet project root in IntelliJ's PowerShell terminal, run:

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\infra\osrm\prepare.ps1
docker compose --profile routing up -d osrm
docker compose --profile routing ps osrm
```

Send these two `GET` requests in Postman with **No Auth** and **Body → none**. OSRM coordinates use longitude first.

```text
http://127.0.0.1:5000/nearest/v1/driving/-73.9842,40.7527?number=1
http://127.0.0.1:5000/route/v1/driving/-73.9800,40.7580;-73.9842,40.7527;-73.9857,40.7484?overview=full&geometries=geojson
```

Both responses should be `200 OK` with `code: Ok`. The nearest response shows the snapped location and its distance from the input in metres. The route carries two legs, positive road distance and travel time, and a GeoJSON `LineString` through start, pickup, and delivery.

Map data © OpenStreetMap contributors, available under the ODbL. [OpenStreetMap attribution and license](https://www.openstreetmap.org/copyright) · [BBBike New York extract](https://download.bbbike.org/osm/bbbike/NewYork/)

**Stage 4 Part 9 completion.** Backend CI run `51394425262` passed for commit `ff9afea`. The first run passed Maven and failed before starting Kafka because the runner joined multiple Java executables into one path. The fix selects the first executable on `PATH` and still accepts an explicit `-JavaExe`.

`infra/stage4-e2e/verify.ps1` starts packaged Auth, Gateway, Order, and Fleet against disposable PostgreSQL and Kafka. It checks both cancellation paths, automatic assignment, duplicate events, both dead-letter topics, outbox publication after Kafka restarts, and retry when a driver becomes eligible. Backend CI runs it after Maven verify.

**Run Part 9 locally.** Start Docker Desktop. In IntelliJ, open **View → Tool Windows → Maven**, select the root project, and use **Execute Maven Goal** to run `mvn clean verify` as one command. With the existing Auth PEM files under `infra/keys`, run this from the project root in IntelliJ's PowerShell terminal.

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\infra\stage4-e2e\verify.ps1 -JavaExe "$env:USERPROFILE\.jdks\openjdk-21.0.2\bin\java.exe"
```

The runner binds the four test apps to `127.0.0.1` on ports `18080`, `18081`, `18082`, and `18090`. Its Compose project exposes PostgreSQL on `15433` and Kafka on `19093`. It stops its test apps and removes its own containers and volumes on exit. App logs remain under `target/stage4-e2e`. Expect `Stage 4 Kafka end-to-end checks passed.` GitHub Actions reports the same check under **Verify the Stage 4 Kafka flow**.

**Stage 4 Part 8 completion.** The user confirmed CI passed for commit `2e1d4e3`. The Order and Fleet Kafka listeners retry technical failures twice at one-second intervals and dead-letter invalid events immediately. The `kafka-topics` profile provisions `orders.events.v1.fleet-assignment.dlt` and `fleet.events.v1.order-assignment.dlt`. A failed dead-letter send leaves the source record eligible for redelivery. Fleet V7 adds `next_attempt_at`, and the opt-in `fleet-pending-order-retry` profile scans for due requests every five seconds and defers unmatched orders by 30 seconds. Assignment retries reuse the same per-order lock and Fleet outbox transaction.

**Stage 4 Part 8 local evidence.** Each malformed record reached its consumer's dead-letter topic with the original key, payload, source topic, and JSON parsing exception. A new Gateway order returned `201 PENDING`, and Fleet saved a request with a future retry. After one demo driver's location became fresh within range, GET returned `200 ASSIGNED` in 33 seconds. Fleet had one active assignment and the published `DriverAssigned` event ID matched Order's receipt. The recovery and Fleet listener test reports showed zero failures.

**Stage 4 Part 7 completion.** The user confirmed the late `DriverAssigned` receipt appeared and GET still returned `CANCELLED`. Commit `77d79b8` passed Backend CI run `51355471240`.

**Part 7 local check.** A pending order reached Fleet without a claim and was then cancelled. Order published `OrderCancelled` and Fleet recorded the marker. No available demo location met the 90-second freshness rule. The late-`DriverAssigned` check needs a new order with a confirmed `ACTIVE` Fleet claim and the Order result consumer temporarily inactive. Local Surefire reports show seven Fleet order-event tests passed, including release and replay.

**Stage 4 Part 6 completion.** The user confirmed GET returned `ASSIGNED`, the Fleet and Order event IDs matched, and GitHub CI passed.

**Stage 4 Part 6 local evidence.** The reported pending order had reached Fleet without a driver claim. At diagnosis, 99 simulated drivers were available and zero locations met the 90-second freshness rule. After refreshing one available demo driver, a new authenticated Gateway request returned `201 PENDING` and a later GET returned `200 ASSIGNED`. Fleet had one active assignment and a published `DriverAssigned` outbox row. Order recorded the same event ID. The existing pending request remains eligible for the recovery work in Part 8. Local Surefire reports show the Part 6 Fleet and Order tests passed.

**Stage 4 Part 5 evidence.** Commit `bea1748` adds Fleet's profile-enabled `OrderCreated` consumer and the V4 assignment-request table. All four listener tests passed locally. The user confirmed completing the live assignment check, and Backend CI run `51144021572` passed. Fleet retains requests with no eligible driver for Part 8.

**Stage 4 Part 4 evidence.** Commit `40c401b` adds the scheduled outbox publisher, acknowledgement check, and four publisher tests. The user reported completing Part 4. Backend CI run `51109310626` passed.

**Stage 4 Part 3 evidence.** Commit `5c33589` adds the Order outbox migration and inserts the order and its v1 `OrderCreated` payload in one PostgreSQL transaction. Six Order tests passed locally, including the rollback check. The user confirmed root verify succeeded and Postman returned `201` with a committed outbox row whose `published_at` was `NULL`. Backend CI run `50830190261` passed.

**Stage 4 Part 2 evidence.** Commit `5b60909` adds the shared v1 contracts, Spring Kafka in Order and Fleet, and profile-gated topic provisioning. The user confirmed root verify passed and both `orders.events.v1` and `fleet.events.v1` have three partitions and one replica, with broker 1 leading every partition. Three JSON contract tests passed locally and Backend CI run `50826071195` passed. Publish UTF-8 JSON strings with the string form of `orderId` as the key.

**Stage 4 Part 1 evidence.** The user reported completing the local Kafka walkthrough. Commit `7ec87f6` adds Apache Kafka 4.1.2 in KRaft mode with a named volume and the `kafka` Compose profile. IntelliJ apps use `localhost:9092`, and Compose clients use `kafka:19092`. Backend CI run `50822227596` passed.

**Stage 3 Part 7 evidence.** AssignmentConcurrencyTests passed five consecutive runs plus root clean verify (17 Fleet tests, 25 overall). With 100 concurrent Java tasks and a 10-connection pool, 100 distinct orders produced one winner and 99 empty results. All 100 retries for one order returned the same assignment. A separate transaction held the closest driver lock while another claimed the second driver. Local PostgreSQL retained the original assignment, 100 drivers, 99 available and zero test drivers. Commit `4a1a576` passed Backend CI run `50814470139`. Multi-instance testing belongs to Stage 30.

**Last verified milestone:** Commit `a0b8791` added the protected local dispatcher API. All 14 Fleet tests passed. The user confirmed Postman 07 returned ASSIGNED after refreshing stale demo locations, 08 returned the same assignment ID, and root verify succeeded. Backend CI run `50149239407` passed. Commit `74e3a84` introduced atomic assignment with CI run `50140644261`.

**Earlier milestones:** Commit `636494f` ranks available drivers with positions at most 90 seconds old and at most 5 km from pickup, sorting by distance and then UUID. `DriverRankingServiceTests` passed locally against PostgreSQL, the user reported a successful root Maven verify, and Backend CI run `50133040933` passed. Part 3 shipped with commit `082dff4` and green CI run `49868564820`. It seeded 100 Manhattan positions once and preserved locations and timestamps on restart. Parts 1–2 shipped with commit `4727302` and green CI run `49859285529`. Stage 2 closed at commit `c2e6f78` with green CI run `49804724902`.

**Current progress:** Stage 0 is complete. Stage 1 is **7/7 complete**. Stage 2 is **6/6 complete**. Stage 3 is **7/7 complete**. Stage 4 is **9/9 complete**. Stage 5 is **7/8 complete**, with Part 8 locally verified pending root Maven and Backend CI. Stage 6 Parts 1–5 passed. Part 6 passed Maven with CI pending confirmation. Part 7 passed Maven with CI processing. The user confirmed 8A Maven passed (137e449) with CI processing. Part 8B passed Maven (f1888c9) with CI processing. Part 8C passed Maven (4cca3ed) with CI processing. Part 8D passed Maven (232bbcc) with CI processing. Parts 8E and 8F passed local frontend checks (82021dc), with root verification unconfirmed. Part 9 passed root Maven (3c4fda6) and CI was processing at the last update. Part 10 passed the isolated burst test and root Maven (cc4d78f). GitHub CI was processing at the last update. All ten Stage 6 parts are implemented. Stage 6A Part 1 passed Maven with CI processing. Part 2 passed Maven with CI processing. Part 3 passed Maven with CI processing. Part 4 passed Maven with CI processing. Part 5 passed local checks. Part 6 passed Maven with CI processing. Part 7 passed Maven with CI processing. Part 8 passed local checks. All eight Stage 6A parts are implemented. Stage 7 is 9/9 implemented with 7.9 CI processing at last report. Stage 8 is 10/10 implemented. Stage 9 has 10/10 parts implemented locally. Stages 10–32 are planned.
