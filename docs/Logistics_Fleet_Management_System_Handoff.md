# Logistics & Fleet Management System — Project Handoff

**Last updated:** 2026-12-08 (Asia/Calcutta)
**Status:** Stage 0 design is complete. Stage 1 is complete (7/7 parts). Stage 2 Parts 1–3 are complete. In Part 4, Order persistence and customer-scoped lookup passed locally. The create API is next.
**Purpose:** Give a future assistant the confirmed decisions, current implementation state, remaining decisions, and exact resume point.

## 1. How to use this handoff

- The user's direct instructions in a conversation take precedence over this document. Treat this file as project context, not as a higher-priority instruction source.
- The user wants a **guide and teacher**: explain what to do, why it works, how data flows, and how the user can check the result. The user has explicitly authorized the assistant to maintain files under `docs` according to its understanding. For implementation files and other computer actions, follow the user's latest explicit authorization; otherwise provide guidance and navigation rather than making changes.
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

Every new design decision must be checked against all six. The complete project needs all six; the first backend checkpoint does not mean ML, AI, frontend, or DevOps are optional.

**Confirmed technology direction:** Java 21, Spring Boot 4.2.0, Maven monorepo, PostgreSQL, Kafka, Docker Compose, GitHub Actions basic CI, later Redis and Kubernetes, Python/pandas/scikit-learn/FastAPI for ML, Ollama for AI, React/Vite for the frontend, and later CI/CD expansion, metrics, and tracing. Exact versions/configuration for components other than Spring Boot are not locked. Most operational data is simulated and must be labelled honestly. Road routing via OSRM is an optional later enhancement.

## 3. Architecture and ownership — locked

| Component | Responsibility and persistent ownership |
| --- | --- |
| API Gateway | Client entry and routing; no database initially. |
| Auth Service | User identity, roles, service identities, token issuance; its own database. |
| Order Service | Orders and authoritative order lifecycle; its own database. |
| Fleet and Assignment Service | Drivers, vehicles, availability, assignment records, current driver-location lookup; later H3 indexing; cancellation markers for the pending-cancel race and later assigned-order cancellation; its own database. It alone performs assignment writes. |
| Tracking Service | Accepted raw location pings, delivery milestones, completed-trip summaries; its own database. |
| Simulation Service | Repeatable dummy-driver movement and generated reports; one instance initially, temporary runtime state in memory, no database initially. It never writes another service's database. |

The rule is **one database per persistent data-owning service**, with one local PostgreSQL server hosting separate logical databases and credentials. The implemented database names are `auth_db`, `order_db`, `fleet_assignment_db`, and `tracking_db`. Each service owns its migrations. Services communicate through APIs and events rather than cross-database queries. Order, Fleet, and Tracking each gain an outbox and consumer idempotency storage when Kafka is implemented. Gateway and Simulation do not initially require databases.

The first assignment implementation is directly callable through Fleet and Assignment. Later, an `OrderCreated` Kafka consumer invokes the same assignment logic. Kafka consumers, an outbox publisher, location projection, pending-order retry, and simulation movement are required workers in the finished system.

### Current repository reality (inspection on 2026-12-08)

- Root `../pom.xml` uses Spring Boot parent `4.2.0`, Java 21, Maven group `com.logisticfleet`, and six modules: API Gateway, Auth, Order, Fleet and Assignment, Tracking, and Simulation. The root Maven `clean verify` built all six modules and ran Order's database-backed context test successfully. The user reported the Order health endpoint returning `UP`.
- Order Service has a Spring Boot application and `GET /api/v1/orders/health` under Java package `com.logisticfleet.orderservice` in main and test sources. It has JDBC, Flyway, the PostgreSQL driver, datasource configuration, and `V1__create_orders.sql`; Flyway applied version 1 to `order_db`. Its test profile imports the ignored local `.env` file when present; CI supplies database credentials through job environment variables. Maven Surefire runs the test JVM in UTC to avoid the local PostgreSQL rejection of `Asia/Calcutta`. Order entity/repository and business endpoints are not implemented. Auth Service is now a working Spring Boot module with its own database, users migration, registration, login, JWT signing, JWKS, and tests. Fleet, Tracking, and Simulation remain POM-only skeletons.
- The Gateway uses Spring Cloud Gateway Server Web MVC on port 8090. It forwards Auth registration, login, JWKS, and the protected Order health request. It validates tokens with Auth's public RSA key and maps the JWT `role` claim to Spring Security authorities. Commit `9fe6112` allows `CUSTOMER`, `DISPATCHER`, and `ADMIN` to reach Order health. On 2026-12-14, the demo customer received `200` and `order-service UP`, a missing or malformed bearer token returned `401`, and public JWKS returned `200`. A Gateway test confirmed `403` for an authenticated request without an allowed role.
- Git `main` tracks `origin/main` at `YashSinha23/fleet-logistics-management-system`. Commit `c827fc2` contains the Order datasource and migration; commit `951e451` added CI; commit `4dc0769` adds Auth registration and verified JWT login. The user reported a green GitHub Actions run for `4dc0769` on 2026-12-08. The working tree was clean before this documentation update.
- Root `../compose.yaml` and `../infra/postgres/init/01-create-databases.sh` start one PostgreSQL 17 container with `auth_db`, `order_db`, `fleet_assignment_db`, and `tracking_db`, each with its own role. Host port `5433` maps to container port `5432` because Windows denied a bind on host port `5432`. A local ignored `../.env` supplies unique generated passwords; `../.env.example` is the tracked template. On 2026-12-06, the container was healthy, all four database owners matched, each service role could connect to its own database, and cross-service `CONNECT` privileges were absent.
- The GitHub Actions workflow checks out the repository, generates disposable RSA test keys, starts the PostgreSQL Compose service, waits for it to become healthy, runs root `mvn --batch-mode clean verify` with Java 21, and removes the disposable database afterward. The local `.env` and private key are ignored and are not tracked. Kafka, workers, Order business endpoints, Gateway authorization, Fleet behavior, Tracking behavior, Simulation behavior, ML, AI, frontend, and scaling demonstrations remain unimplemented.

## 4. Order, assignment, and geospatial decisions — locked

### Order lifecycle

Normal path: `PENDING → ASSIGNED → IN_TRANSIT → DELIVERED`.

**First backend checkpoint:** `PENDING → CANCELLED` is supported. Cancelling an `ASSIGNED` order is deferred and returns `409 Conflict` in this version. `IN_TRANSIT` and `DELIVERED` cancellation also returns `409 Conflict`.

**After the first checkpoint:** add the previously agreed `ASSIGNED → CANCELLATION_PENDING → CANCELLED` path. `CANCELLATION_PENDING` is a durable temporary state while a worker releases the driver. Order Service is the authority for the race between pickup and cancellation: whichever valid status transition it commits first wins; conflicting later events are ignored or reconciled. Cancelling an assigned order must release its driver. This is a scheduling change, not removal of the agreed feature.

### Proposed v1 Order database schema, locked for implementation

One `orders` table with: `id` UUID primary key; `customer_id` UUID (from the Auth identity, without a cross-database foreign key); required pickup and delivery address text; required pickup and delivery latitude/longitude as `NUMERIC(9,6)`; required status constrained initially to `PENDING`, `ASSIGNED`, `IN_TRANSIT`, `DELIVERED`, `CANCELLED`; and `created_at`/`updated_at` timestamp-with-time-zone values. Coordinates are signed decimal degrees; validate latitude from -90 to 90 and longitude from -180 to 180. `PENDING` is the creation default. The `orders` table, coordinate/address/status checks, and indexes on `(customer_id, created_at DESC)` and `(status, created_at DESC)` are implemented in `../services/order-service/src/main/resources/db/migration/V1__create_orders.sql`. Add `CANCELLATION_PENDING` to the status constraint in a later Flyway migration when assigned-order cancellation is implemented. Customer-auth integration still needs implementation design. Package, pricing, and detailed address fields are deferred rather than invented.

Keep raw order coordinates as the source of truth. Do **not** store an H3 cell in the Order database. The first assignment version filters and ranks using raw coordinates. After the checkpoint, Fleet and Assignment can derive the pickup cell at assignment time and derive/store a current H3 cell for each driver's latest location as a candidate index.

### Order HTTP API, locked at contract level

- `POST /api/v1/orders`: pickup and delivery objects, each with address, latitude, and longitude. The service assigns `PENDING`; the client cannot choose status. After Auth integration, `customer_id` comes from the authenticated user, not the request body. Return `201 Created` with ID, locations, status, and timestamps.
- `GET /api/v1/orders/{orderId}`: authorized retrieval; missing or unauthorized-to-view order returns `404`.
- `GET /api/v1/orders`: the caller's orders, with optional status filter and pagination. Dispatcher/admin access follows the role policy below.
- `POST /api/v1/orders/{id}/cancel`, no body: for the first backend checkpoint, from `PENDING`, commit `CANCELLED` and return the cancelled order; from `ASSIGNED`, `IN_TRANSIT`, or `DELIVERED`, return `409 Conflict`. After the checkpoint, add assigned-order cancellation: commit `CANCELLATION_PENDING`, return `202 Accepted`, and start driver release.
- Clients cannot directly set arbitrary order states. State changes come from validated business actions/events.

### Driver selection

- First-version eligibility: driver available, no active assignment, latest location no more than **90 seconds** old, and within **5 km** straight-line distance of pickup. No package/vehicle capacity matching in this first algorithm because those requirements are not yet defined.
- **First implementation:** scan available drivers with fresh raw coordinates, calculate straight-line distance to pickup, keep those within 5 km, and rank ascending. With 100 simulated drivers, this makes the assignment and race proof the immediate priority. Use this exact-distance rule even when candidate indexing is added later.
- **After the first checkpoint:** add **H3 resolution 8** as a candidate index, then apply the same exact-distance filter and ranking to candidates. H3 is not a road-distance or ETA calculation. Ring coverage must be checked against the 5 km radius so nearby drivers are not missed; benchmark and tune the index before claiming a scaling benefit.
- Use PostgreSQL row-level locking during the claim transaction and a partial unique index enforcing at most one active assignment per driver. Assignment remains owned by Fleet and Assignment. The planned concurrency proof launches 100 attempts against one available driver and verifies exactly one successful assignment and no conflicting active record.
- When no eligible driver exists, the order remains `PENDING`. A driver-availability event triggers a retry; a periodic pending-order scan provides recovery. The exact scan interval is not yet locked.

## 5. Simulation, tracking, Auth, and frontend decisions — locked

### Repeatable simulation

- Initial operating area: **Manhattan, New York City**. Fleet seeds **100** reproducible simulated driver records; Simulation Service obtains their IDs through a Fleet API, without reading Fleet's database.
- Initial trip time factor: **10×**. Moving drivers report positions every **5 seconds**; idle drivers send a heartbeat every **30 seconds**. The 90-second assignment freshness limit supersedes an earlier 20-second proposal, which would have incorrectly excluded healthy idle drivers.
- Initial route movement interpolates between driver start, pickup, and delivery coordinates. Simulation explicitly reports pickup and delivery arrival; Tracking validates these milestones. Road-based OSRM routes are an optional later enhancement.
- Tracking stores accepted raw pings for **7 days** and retains compact completed-trip summaries for reporting and later ML. The exact summary retention duration is not locked.
- A first React map polls current driver positions every **5 seconds**. Further map design and tile provider remain open. The dashboard should read actual backend-generated positions and statuses, rather than animate independent frontend-only data.
- Synthetic locations, trip times, delays, and any ML training records must be clearly labelled simulated. NYC TLC data is only a possible external input; taxi trips are not parcel deliveries.

### Identity and permissions

- Initial login roles: `CUSTOMER`, `DISPATCHER`, `ADMIN`. Simulated drivers are fleet records without login accounts.
- Customers create/read/list/cancel **their own** orders. Dispatchers can see all orders and retry assignment. Admins manage users and simulation controls. Any additional action needs an explicit authorization rule when implemented.
- Auth uses UUID user IDs; JWT `sub` identifies the user. Auth signs tokens; Gateway and protected services verify tokens and enforce permissions. Tracking authenticates internal Order/Fleet API reads with a short-lived service JWT. The initial human login contract is locked below. Service-token claims, key rotation, account administration, and later refresh/reset behavior remain future implementation decisions.

### Stage 2 Part 2 human authentication contract — locked on 2026-12-08

- `POST /api/v1/auth/register` accepts email and password only, trims/normalizes email, always creates a `CUSTOMER`, and returns `201 Created` with ID, email, and role but never the password hash or access token. Public callers cannot choose `DISPATCHER` or `ADMIN`.
- `POST /api/v1/auth/login` accepts email and password and returns `200 OK` with an access token, `Bearer` token type, and expiry. Unknown email, wrong password, and disabled account share the same generic `401 Unauthorized` response. Invalid request data returns `400 Bad Request`; duplicate email returns `409 Conflict`.
- Store only a one-way adaptive password hash using Spring Security `PasswordEncoder`, initially bcrypt through `DelegatingPasswordEncoder`. Never log or return raw passwords or stored hashes.
- Auth signs RS256 access JWTs using a private key that is not committed. Gateway and protected services verify with the public key. A public JWKS endpoint exposes only public keys. Tokens include UUID user ID in `sub`, role, issuer, issue time, expiry, audience, and key ID. Initial access-token lifetime is **30 minutes**. No refresh token in the first slice; users log in again after expiry. Detailed issuer/audience strings and key-file wiring are implementation settings, not changes to this contract.
- Local development uses ignored private-key material; CI uses temporary test keys. Account administration, password reset, refresh, immediate revocation, and key rotation are later work; do not claim them as built in Part 2.

## 6. Event design — locked architecture and initial contracts

All events use `eventId` (UUID), `eventType`, `schemaVersion` (initially `1`), and `occurredAt` (UTC). Order-related events use `orderId` as Kafka key; driver-location and driver-availability events use `driverId`. This gives ordering within a topic/partition for a key, not one global order across services or topics. Consumers validate current business state and tolerate duplicate delivery.

| Producer | Event | Initial consumer(s) | Main purpose |
| --- | --- | --- | --- |
| Order | `OrderCreated` | Fleet assignment worker | Start asynchronous assignment. |
| Order | `OrderCancellationRequested` | Fleet, Simulation | After checkpoint: release an assigned driver and stop movement. |
| Order | `OrderCancelled` | Fleet, Simulation | First version: record pending-order cancellation; after checkpoint also compensate a racing assignment. |
| Fleet | `DriverAssigned` | Order, Simulation | Set order `ASSIGNED` and start the virtual trip. |
| Fleet | `AssignmentReleased` | Order, Simulation | After checkpoint: confirm driver release and finish assigned-order cancellation. |
| Fleet | `DriverAvailable` | Fleet pending-order retry worker | Retry pending orders. |
| Simulation | `DriverLocationReported` | Tracking | Submit a synthetic raw location report. |
| Simulation | `PickupReached`, `DeliveryReached` | Tracking | Report explicit trip milestones. |
| Tracking | `DriverLocationUpdated` | Fleet location worker | Maintain Fleet's current coordinates; add H3 cell projection after checkpoint. |
| Tracking | `DeliveryStarted`, `DeliveryCompleted` | Order, Fleet | Change order lifecycle and Fleet assignment/availability. |

### Initial v1 payloads defined in Stage 0

- **`OrderCreated`**: common envelope plus `orderId` UUID, `pickup.latitude`, `pickup.longitude`, `delivery.latitude`, `delivery.longitude` as numbers. Order produces through its outbox after storing the order. Customer ID and address strings are omitted because assignment and simulation only need these coordinates.
- **`DriverAssigned`**: common envelope plus `assignmentId`, `orderId`, `driverId` UUIDs; `driverStart.latitude/longitude`, pickup and delivery latitude/longitude; and numeric `straightLineDistanceMeters`. `occurredAt` is the committed assignment time. Fleet produces through its outbox only after a safe assignment transaction. Order and Simulation consume it idempotently.
- **`DriverLocationReported` and `DriverLocationUpdated`**: common envelope plus `driverId`, latitude, longitude, and `recordedAt`; key `driverId`. Tracking emits `DriverLocationUpdated` only after accepting and storing the report. Fleet updates its own latest-location projection; H3 derivation is added after the checkpoint.
- **`PickupReached` and `DeliveryReached`**: common envelope plus `orderId`, `assignmentId`, `driverId`, reached time, and reported latitude/longitude; key `orderId`. Tracking calls Order and Fleet APIs using its service JWT to validate the active order, assignment, expected location, and allowed transition. If either API is temporarily unavailable, it delays processing and retries; it does not emit a validated milestone prematurely.
- **`DeliveryStarted` and `DeliveryCompleted`**: Tracking emits after validating/storing the corresponding milestone; identify order, assignment, driver, and accepted milestone time. Order conditionally changes status. Fleet handles assignment state and makes the driver available after completion.
- **Cancellation**: first implement `OrderCancelled` for a pending order, with `orderId`, `cancelledAt`, the common envelope, and key `orderId`. Fleet must persist a cancelled-order marker and reject a late `OrderCreated`; if a claim already committed, the cancellation consumer releases that assignment. This compensation is needed **before the checkpoint**, even though the API does not yet accept cancellation of an `ASSIGNED` order. After the checkpoint, add `OrderCancellationRequested` (`orderId`) and `AssignmentReleased` (`orderId`, `assignmentId`, `driverId`, `releasedAt`) for assigned-order cancellation. Duplicate release/cancel events have no second business effect.

### Reliability and local Kafka defaults

- Order, Fleet, and Tracking write business changes and outbox rows in one local PostgreSQL transaction. A **polling outbox worker** publishes rows to Kafka. Simulation, which has no database initially, publishes synthetic events directly.
- Treat Kafka application delivery as at least once: consumers use event IDs and database constraints/conditional transitions to avoid repeated effects. Retry temporary technical errors with bounded backoff; route poison messages to a dead-letter topic and expose how to inspect/reprocess them. A no-eligible-driver result is a business outcome, not a poison message.
- Suggested domain topics are `orders.events.v1`, `fleet.events.v1`, `tracking.events.v1`, and `simulation.events.v1`; exact partition counts, retention, retry counts, DLQ names, and publisher polling intervals are implementation settings, not yet locked. Keep order creation and cancellation events for the same order on the same order topic/key when implemented.
- Tracking performs live Order/Fleet API reads for milestone validation, a deliberate choice over keeping an assignment projection. This adds synchronous dependencies and requires service JWT authentication, timeouts, and bounded retries.

## 7. Development stages and parts

These are **planned work**, not implemented functionality. Week numbers through the first checkpoint are rough time boxes, not deadlines; later stages are milestone based because H3 and assigned-order cancellation were added after that checkpoint. Stage numbers give a recommended working sequence, not a strict dependency chain: the React showcase can begin after stable Order/Tracking APIs, ML after usable trip data, AI after protected operational read APIs, and Kubernetes after containerized services. These may overlap with Stage 8. Preserve time for other study and job preparation in parallel. Show this breakdown at stage transitions, then guide one part at a time. Confirm later-stage details when the work reaches them.

| Stage | Approximate timing | Parts, in order | Evidence before calling complete |
| --- | --- | --- | --- |
| **0. Design** | Week 0 | Requirements; boundaries/data ownership; lifecycle/assignment; Order schema; Order API; events/workers; local topology; review. **Complete.** | This handoff records confirmed choices, open implementation settings, and the resume point. |
| **1. Development foundation** | Start of Weeks 1–2 | (1) Git initialization, `../.gitignore`, secret review, baseline commit; remote connected. (2) Normalize Maven group/packages and add Simulation module. (3) Run root `mvn clean verify` and Order health check. (4) Add root Docker Compose with PostgreSQL and separate service databases/credentials. (5) Add Order Flyway migration and datasource. (6) Add basic CI. (7) Review foundation. **All 7 parts complete.** | Baseline and later commits exist; six modules load; local databases start; Order connects and Flyway applies V1; root build and GitHub Actions pipeline pass. |
| **2. Core backend** | Weeks 1–2, provisional | (1) Auth foundation: agree schema and account rules, then Boot application, migration, datasource, and tests. (2) Registration/login, password hashing, JWT issuance. (3) Gateway routing, token verification, and role enforcement. (4) Order mapping, validation, and create/get/list APIs. (5) **PENDING-only** cancel command and authorization rules. (6) End-to-end customer flow through Gateway and integration tests. **Parts 1–3 complete. Part 4 is next. Parts 5–6 are pending.** | Order flow through Gateway and integration evidence. Customers cannot access others' orders. Assigned-order cancellation is rejected in this version. |
| **3. Fleet and assignment** | Weeks 3–4 | Driver/vehicle records and seed; availability/current-location data; direct assignment API; raw-coordinate 5 km filter and distance ranking; row-locked atomic claim with partial unique index. | 100-way one-driver race has exactly one winner; no conflicting active assignment. |
| **4. Kafka and workers** | Weeks 5–6 | Local Kafka; polling outboxes; `OrderCreated` assignment consumer; `DriverAssigned` outcome; `OrderCancelled` marker and compensation for a PENDING-cancel race; idempotency; retries and dead-letter handling; pending-order retry. | Duplicate event has one business effect; a delayed creation cannot leave a cancelled order assigned; poison message reaches DLQ; workers can recover. |
| **5. Tracking, Simulation, Notifications** | Week 7 | Simulation worker and repeatable scenario; location report and projection pipeline; movement to pickup/delivery; validated milestones; delay alerts and notification worker. | Map-relevant backend updates and lifecycle progress are observable; synthetic provenance is clear. Notification channel remains to be chosen. |
| **6. Redis and resilience** | Weeks 8–9 | Cache only justified reads; timeouts; safe retry/circuit breaker behavior; failure/recovery exercises; initial worker scaling measurements. | Defined recovery behavior demonstrated without lost or duplicate business effects. |
| **7. First backend checkpoint** | Around Week 10 | README, architecture diagram, demonstration, measured benchmark. | A working backend slice with simple distance ranking and PENDING-only cancellation is demonstrable; implemented and simulated pieces are accurately labelled. This is not final project completion. |
| **8. Dispatch enhancements** | After checkpoint | (1) Benchmark the 100-driver scan; (2) add and tune H3 resolution-8 candidate indexing while preserving exact 5 km filtering; (3) add a Flyway migration for `CANCELLATION_PENDING`; (4) implement assigned-order cancellation and release events with race/recovery tests, reusing the existing cancelled-order marker. | H3 returns all eligible drivers within radius and has measured benefit at larger scale; assigned cancellation releases exactly one driver and tolerates duplicate/reordered events. |
| **9. ML ETA/delay service** | After usable trip data; may overlap Stage 8 | Dataset provenance and preparation; baseline/model training; evaluation; FastAPI prediction endpoint; Tracking integration. | Measured duration/delay metrics; train/test separation and data limitations documented. |
| **10. AI operations assistant** | After protected operational read APIs; may overlap Stage 9 | Ollama integration; authorized service/API retrieval; grounded answers and failure behavior. | Answers cite retrieved Fleet data internally and do not invent operational facts. |
| **11. Kubernetes and scaling** | After containerized backend; may overlap Stages 9–10 | Container polish; local kind/minikube deployment; HPA and worker scaling demonstration. | Local scaling evidence and limitations documented. |
| **12. CI/CD and observability** | Expand as services mature | Expand GitHub Actions; Prometheus/Grafana metrics; OpenTelemetry/Jaeger tracing. | Pipeline and traces/metrics demonstrate actual requests and worker flows. |
| **13. React showcase** | May begin after stable Order/Tracking APIs | Order list; live driver/delivery map using 5-second polling; alerts/operations view. | UI shows backend data and end-to-end simulated deliveries. |
| **14. Final evidence** | After feature work | Recheck all six non-negotiables; documentation, demo, metrics, honest resume claims. | Every claimed capability is implemented and supported by evidence. |

The learning sequence is: PostgreSQL transactions/locking, Docker/Compose, Kafka/consumer groups/outbox, resilience/idempotency, Redis, Python ML tools, then Kubernetes and observability. Teach these with project-specific examples as each stage requires them.

## 8. Remaining decisions and practical limits

Stage 0 is complete at architecture/initial-contract level. These implementation details are intentionally assigned to the relevant later stage and must be decided **before implementing that feature**:

- Auth account administration, password reset, later refresh and key-rotation behavior, service-token claims, and authorization for any API beyond the locked role matrix. Initial human access-token expiry is locked at 30 minutes above.
- Exact Fleet/Tracking/Auth tables, foreign keys, indexes, migration SQL, and whether further order fields are required. No cross-database foreign keys.
- Exact H3 ring/query tuning, driver-seed API shape, simulated route interpolation and reset/restart behavior, raw-ping purge job, and completed-trip summary schema/retention.
- Exact Kafka topic partitions/retention, outbox row shape and polling period, retry counts, DLQ topic names/reprocessing, and pending-order scan interval.
- Notification channel, ML features/model/dataset/license and evaluation, Ollama model/tools/security, frontend map provider and visual design, Kubernetes scaling metrics, and CI/CD deployment target.
- Exact ports, Docker images, local credentials/secrets handling, and Compose service/profile configuration.

The initial version excludes real payment integration, a real driver mobile app, complex warehouse management, and unsupported claims of production scale.

## 9. Exact resume point

**Active:** Stage 2, Part 4. Block 1 adds the Order model and JDBC repository over the existing Flyway schema. The user reported root Maven `verify` succeeded. The local Maven report confirms that the repository test created a `PENDING` order, read it back for its owner, and found no row for a different customer. IntelliJ's unresolved SQL inspections can be addressed by mapping the Order module to the `order_db.public` schema. Next implement request validation and the create endpoint, deriving the customer ID from the verified token. The get and list endpoints follow. Part 3 is complete at `9fe6112` with local root Maven verification, the customer login and Order health checks, and green GitHub Actions run `49308302651`. The user prefers complete GUI navigation and explanations of why each step works. The user has authorized the assistant to update documentation files directly. Other file edits require explicit authorization.

**Part 3 working blocks:** (1) Boot Gateway application and routes to Auth, public JWKS, and Order on local port 8090; verify proxy behavior. (2) Configure the Gateway as a JWT resource server using Auth's JWKS, validate issuer and audience, and permit only the intended public routes. (3) Map the `role` claim to authorization rules, verify role/invalid-token responses and routing, then run root Maven and GitHub CI. Order's own authorization and ownership checks are implemented in Parts 4–6; Gateway routing alone is not treated as service-level protection.

**Current progress:** Stage 0 is complete. Stage 1 is **7/7 complete**. Stage 2 is **3/6 complete**. Auth and Gateway routing, JWT verification, and role enforcement are complete. Order APIs are next, followed by pending-order cancellation and end-to-end integration. Stages 3–14 are pending.
