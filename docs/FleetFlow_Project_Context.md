# Logistics & Fleet Management Platform — Project Context & Development Specification

> **Roadmap update, 2026-12-18.** The [current handoff](Logistics_Fleet_Management_System_Handoff.md#5-simulation-tracking-auth-and-frontend-decisions--locked) supersedes the original phase numbering below. Stage 5 requires OSRM road movement, a minimal React map and labelled synthetic trip collection for Stage 9 ML. Stage 13 expands the map into the full dashboard.

> **Historical context (updated 2026-12-03):** This document predates the completed Stage 0 decisions. The current project name, locked decisions, roadmap, implementation status, and resume point are in `Logistics_Fleet_Management_System_Handoff.md`. Where the documents differ, use that newer handoff.

> **Original purpose of this document:** This file was the initial context handoff for AI assistants, collaborators, and future development sessions.
>
> **Status when originally written:** Selected and scoped; detailed Week 0 design had not yet been completed. This is historical status, not current progress. Items marked **UNDECIDED** here may have been resolved in the newer handoff.
>
> **Accuracy rule:** Do not invent requirements, services, database fields, APIs, event fields, infrastructure, or implementation details. Preserve the distinction between confirmed decisions, recommendations, examples, and open questions.

---

## 1. Project identity

### Name

**Logistics & Fleet Management**

### Full name

**Logistics & Fleet Management — Distributed Logistics & Intelligent Fleet Management Platform**

### Project type

A backend-focused, distributed logistics management platform built as a serious portfolio and learning project.

### Primary objective

Build a logistics platform using Java and Spring Boot microservices that manages delivery requests, driver allocation, shipment tracking, delivery-time prediction, and operational insights.

The project should demonstrate practical backend engineering rather than merely demonstrate that a list of technologies can be connected together.

### Main engineering emphasis

1. Java and Spring Boot backend development.
2. Microservice boundaries and independent service ownership.
3. Event-driven communication.
4. Asynchronous processing with Kafka consumers/workers.
5. Concurrency control, especially preventing a driver from being assigned to multiple deliveries.
6. Reliability: idempotency, retries, dead-letter handling, timeouts, and circuit breakers.
7. Horizontal scaling and worker scaling.
8. Docker, Kubernetes, CI/CD, monitoring, and observability.
9. A machine-learning service for delivery ETA and delay prediction.
10. An AI assistant that answers operational questions using actual application data.

The backend is the priority. A React frontend is planned later and must not drive or unnecessarily complicate the initial backend architecture.

---

## 2. Product concept and operating scenario

Imagine a logistics company handling many deliveries each day. The company has customers, delivery requests, warehouses, drivers, vehicles, dispatchers, and managers.

FleetFlow provides software to manage the delivery lifecycle.

### Main actors

The following actors are part of the product concept:

- **Customer:** Creates a delivery request and checks its progress.
- **Dispatcher:** Oversees delivery allocation and operational activity.
- **Driver:** Receives an assigned delivery and reports progress/location.
- **Manager/Admin:** Monitors fleet and delivery operations.
- **System workers:** Process background tasks such as assignment, notifications, and event-driven workflows.

The exact roles, permissions, and whether customers and drivers use separate interfaces are **UNDECIDED**.

### Example end-to-end workflow

1. A customer creates a delivery request.
2. The Order Service validates and stores the order.
3. The system publishes an order-created event through Kafka.
4. The Assignment Service processes the event and looks for a suitable available driver.
5. A background worker performs the assignment.
6. The driver accepts or otherwise progresses the delivery according to the eventual state machine.
7. The Tracking Service receives location updates.
8. The ML service predicts the expected delivery time and/or delay probability.
9. If a delivery is delayed or at risk, the system can generate an alert.
10. The delivery is completed and its final state is recorded.
11. An AI assistant can answer operational questions using information retrieved from FleetFlow services.

This is the intended product flow. Exact API contracts, event payloads, state transitions, assignment rules, and failure behaviour remain to be designed.

---

## 3. Confirmed direction and constraints

### Confirmed

- The project is named **FleetFlow**.
- The domain is logistics and fleet/delivery management.
- Backend engineering is the primary priority.
- Java and Spring Boot are core technologies.
- The project must include microservices, workers, scaling, DevOps, machine learning, and AI.
- Kafka is the planned event-streaming/message-broker technology.
- PostgreSQL is the planned relational database.
- Redis is planned for caching.
- Docker Compose is planned for local development from the beginning.
- Kubernetes is planned later for orchestration and autoscaling.
- Python, pandas, scikit-learn, and FastAPI are planned for the ML service.
- Ollama is planned for the AI assistant.
- React with Vite is planned for the frontend, after the backend milestones.
- Most logistics data will be simulated because FleetFlow will generate its own drivers, orders, and location updates.
- The README must clearly distinguish real data from simulated data.
- Tests and measurable proof are required at phase completion; code being written is not sufficient evidence of completion.
- The first complete version is targeted at the Week 10 checkpoint. This is a planning estimate, not a guaranteed deadline.

### User's existing skills

The user already has experience with:

- Java
- Spring Boot
- Spring Data JPA / Hibernate
- Spring Security and JWT
- PostgreSQL
- REST APIs
- React

The user has previously built a separate project, CupFlow ERP. FleetFlow should be treated as a new project, not as an extension of CupFlow ERP.

### Learning approach

Learn unfamiliar concepts as they become necessary, in this order:

1. PostgreSQL concurrency: transactions, isolation levels, `SELECT ... FOR UPDATE`, `SKIP LOCKED`, and conditional updates.
2. Docker and Docker Compose.
3. Kafka fundamentals: topics, partitions, keys, consumer groups, offsets, at-least-once delivery, and the outbox pattern.
4. Resilience: timeouts, retries with backoff, circuit breakers using Resilience4j, and idempotency.
5. Redis basics: caching and TTLs.
6. Python basics: pandas, scikit-learn, and FastAPI.
7. Later: Kubernetes, Prometheus/Grafana, and OpenTelemetry.

Do not assume the user already knows these topics merely because they are in the technology plan.

---

## 4. Proposed product capabilities

The following capabilities define the current project direction. Their detailed requirements are not yet finalized.

### 4.1 Authentication and access

- Authenticate users.
- Issue and validate JWTs.
- Apply role-based access control where required.
- Route client requests through the API Gateway.

The exact roles, token claims, refresh-token approach, account lifecycle, and authorization matrix are **UNDECIDED**.

### 4.2 Delivery/order management

- Create delivery requests.
- Validate requests.
- Persist orders.
- Track the order/delivery lifecycle.
- Publish an event when a new order is created.

Exact order fields, address representation, package details, pricing, cancellation rules, and state transitions are **UNDECIDED**.

### 4.3 Fleet management

- Maintain driver records.
- Maintain vehicle records.
- Represent driver/vehicle availability.
- Provide information needed by the assignment process.

Exact driver and vehicle fields, driver-to-vehicle relationship, availability states, and eligibility rules are **UNDECIDED**.

### 4.4 Driver assignment

- Select a suitable available driver for a delivery.
- Process assignment work asynchronously.
- Prevent a driver from being assigned to multiple active deliveries at the same time.
- Publish an event when an assignment succeeds.

The assignment algorithm and its exact eligibility/ranking rules are **UNDECIDED**.

**Critical correctness requirement:** Concurrent assignment attempts must not result in the same driver being assigned to multiple deliveries. This must be guaranteed by database-backed concurrency control, not merely by checking availability in application code before writing.

The planned proof is a concurrency test that launches 100 assignment attempts against one driver and verifies that exactly one succeeds.

### 4.5 Shipment tracking

- Receive simulated driver location pings.
- Store or process tracking updates.
- Support delivery progress/status updates.
- Provide data for ETA prediction.
- Support delay alerts.

The exact location-ping frequency, retention policy, geospatial storage approach, and real-time frontend transport (polling, SSE, or WebSocket) are **UNDECIDED**.

### 4.6 Notifications

- Process notification work asynchronously.
- Support delivery-related notifications and alerts.
- Handle failures and retries.

The notification channels and provider integrations are **UNDECIDED**. Do not assume SMS, email, WhatsApp, or push notifications are required.

### 4.7 Machine-learning ETA prediction

A Python-based ML service is planned.

Initial prediction goals:

- Estimate delivery duration or ETA.
- Predict the probability of a delivery delay.

Potential input features:

- Distance.
- Historical delivery duration.
- Time of day.
- Day of week.
- Number of previous delivery delays.
- Weather data, if available.

Potential data sources:

- Simulated FleetFlow delivery records.
- NYC TLC Trip Record Data for real trip-duration/distance patterns.
- A suitable delivery-time dataset found on Kaggle, after checking availability and its license.
- Open-Meteo weather data, if weather is included.

Distance can initially be calculated using the Haversine formula. OSRM or OpenStreetMap routing is an optional later enhancement.

**Important limitation:** NYC taxi trips are not the same as parcel deliveries. They may help with travel-time patterns, but their use and limitations must be documented. A model trained on simulated data must not be presented as if it were trained on real FleetFlow operational history.

The exact model, target variable, feature engineering, training/evaluation split, metrics, and retraining strategy are **UNDECIDED**.

### 4.8 AI logistics assistant

Ollama is planned for the LLM component.

Example questions the assistant should eventually support:

- "Why is delivery ORD-1024 delayed?"
- "Which drivers are currently available?"
- "Which deliveries have a high probability of delay?"
- "Summarize today's delivery performance."

The assistant must retrieve relevant facts from FleetFlow APIs/data. It must not invent operational facts or answer as though it has access to information it has not retrieved.

The exact Ollama model, tool-calling implementation, allowed tools, conversation persistence, and security boundaries are **UNDECIDED**.

---

## 5. Proposed microservice architecture

The following is the current proposed service decomposition. It is a design starting point, not a completed architecture decision record. During Week 0, verify boundaries and responsibilities before implementation.

### 5.1 API Gateway

**Responsibility:**

- Entry point for client requests.
- Route requests to backend services.
- Integrate with the authentication/authorization approach.

**Planned technology:** Spring Cloud Gateway.

Exact route definitions, rate limiting, token validation location, and gateway resilience settings are **UNDECIDED**.

### 5.2 Auth Service

**Responsibility:**

- User authentication.
- JWT issuance/validation support.
- User and role-related identity operations.

**Planned technology:** Java, Spring Boot, Spring Security, JWT.

Exact identity schema and authorization design are **UNDECIDED**.

### 5.3 Order Service

**Responsibility:**

- Create and validate delivery orders.
- Own order persistence.
- Manage order lifecycle data.
- Publish the order-created event through the planned event/outbox approach.

**Planned technology:** Java, Spring Boot, PostgreSQL, Spring Data JPA, Flyway, Spring Kafka.

Exact order schema and state machine are **UNDECIDED**.

### 5.4 Fleet Service

**Responsibility:**

- Manage driver and vehicle information.
- Track the availability information required by assignment.

**Planned technology:** Java, Spring Boot, PostgreSQL, Spring Data JPA, Flyway.

Exact schema and availability model are **UNDECIDED**.

### 5.5 Assignment Service

**Responsibility:**

- Consume order-created work/events.
- Find an eligible driver.
- Perform a safe, atomic assignment.
- Publish an assignment result event.

**Planned technology:** Java, Spring Boot, Kafka consumers, PostgreSQL, Spring Data JPA.

The service ownership boundary for driver availability and assignment writes must be explicitly resolved in Week 0. Avoid allowing multiple services to write the same service-owned tables. The final design must preserve a single clear owner for each piece of data while still enforcing the no-double-assignment invariant.

### 5.6 Tracking Service

**Responsibility:**

- Receive driver location updates.
- Manage shipment tracking information.
- Provide data for ETA prediction and delay detection.

**Planned technology:** Java, Spring Boot, PostgreSQL, Kafka where appropriate.

Exact event/API responsibilities and data ownership are **UNDECIDED**.

### 5.7 Notification Service / Worker

**Responsibility:**

- Consume notification-related events or jobs.
- Process notifications asynchronously.
- Handle retries and failed messages.

**Planned technology:** Java, Spring Boot, Spring Kafka.

Notification channels and provider integrations are **UNDECIDED**.

### 5.8 ML Prediction Service

**Responsibility:**

- Serve ETA/delivery-duration predictions.
- Serve delay-probability predictions when the model supports them.

**Planned technology:** Python, FastAPI, pandas, scikit-learn.

This is a separate Python service, not a Spring Boot service.

### 5.9 AI Assistant

**Responsibility:**

- Accept operational questions.
- Retrieve relevant information from FleetFlow's own APIs/tools.
- Use an Ollama-hosted model to formulate grounded answers.

**Planned technology:** Ollama. The implementation language and deployment boundary are **UNDECIDED**.

### Service discovery note

Kubernetes DNS is the preferred service-discovery mechanism when the application is deployed on Kubernetes. Do not introduce Eureka by default merely because the system uses microservices. Local development discovery/routing can be handled through the local Compose network and configured service addresses.

---

## 6. Technology stack

These are the selected/planned technologies. Versions should be checked for compatibility at implementation time rather than assumed to be the latest.

| Area | Planned technology | Purpose |
|---|---|---|
| Language | Java 21 | Main backend language |
| Backend framework | Spring Boot | Backend services |
| Build | Maven | Build and dependency management |
| API Gateway | Spring Cloud Gateway | Request routing |
| Messaging | Apache Kafka in KRaft mode | Event streaming and asynchronous work |
| Kafka inspection | Kafka UI or AKHQ | Inspect topics and consumer activity |
| Relational database | PostgreSQL | Service-owned relational data |
| Database migrations | Flyway | Versioned schema changes |
| Cache | Redis | Caching and TTL-based data |
| Messaging integration | Spring Kafka | Kafka producers/consumers |
| Resilience | Resilience4j | Circuit breakers and related resilience patterns |
| Metrics instrumentation | Micrometer | Application metrics |
| API documentation | springdoc-openapi | OpenAPI/Swagger documentation |
| Containers | Docker | Package services |
| Local orchestration | Docker Compose | Run local development stack |
| Testing | JUnit 5 | Automated tests |
| Integration testing | Testcontainers | Real PostgreSQL/Kafka test dependencies |
| Load testing | k6 or Gatling | Workload and performance testing |
| ML language | Python 3.11+ | ML service and experimentation |
| Data processing | pandas | Dataset processing |
| ML library | scikit-learn | Model training and evaluation |
| ML API | FastAPI | Serve model predictions |
| LLM runtime | Ollama | Run a local LLM |
| Metrics collection | Prometheus | Collect metrics |
| Dashboards | Grafana | Visualize metrics |
| Tracing | OpenTelemetry | Distributed tracing instrumentation |
| Trace UI/backend | Jaeger | Inspect traces |
| Frontend | React + Vite | Later operations dashboard |
| Frontend language | JavaScript | Frontend implementation |
| Map display | Leaflet (candidate) | Display delivery/driver locations |
| Kubernetes local environment | kind or minikube | Local Kubernetes practice |
| CI/CD | GitHub Actions | Build, test, and deploy automation |

### Avoid unnecessary technology additions

Do not add another broker, database, service registry, orchestration platform, or framework without explaining the concrete requirement it solves and asking before changing the agreed stack.

---

## 7. Local development and hardware

### Planned local setup

- Use a monorepo.
- Use a Maven parent POM.
- Keep one root `docker-compose.yml` for the local development environment.
- Use Docker Compose from Week 1.
- Run PostgreSQL, Kafka, Redis, and the services needed for the current phase.
- Use Kafka in KRaft mode; do not add ZooKeeper.
- Use a Kafka UI or AKHQ to inspect messages, topics, and consumer groups.

The exact repository folder layout, Compose service definitions, ports, environment variable names, and secrets strategy are **UNDECIDED** and must be designed before being written.

### Hardware guidance

Running Kafka, PostgreSQL, Redis, several Spring Boot services, observability components, and Ollama together can require substantial memory.

Planning guidance:

- Around 16 GB RAM is preferable for the full local stack.
- On an 8 GB machine, run fewer Spring services at a time.
- Defer Ollama until later if local resources are limited.
- Do not require all services to run simultaneously during early development.

These are practical estimates, not strict minimum specifications.

---

## 8. Event-driven architecture and Kafka

Kafka is intended to handle asynchronous communication between services and background workers.

### Kafka concepts to learn

- Topics.
- Partitions.
- Message keys.
- Consumer groups.
- Offsets and commits.
- At-least-once delivery.
- Duplicate message handling.
- Retry behaviour.
- Dead-letter topics/queues.
- Outbox pattern.

### Events currently named in the plan

- `OrderCreated`
- `DriverAssigned`

Other event names and their schemas are **UNDECIDED**. Do not invent final event contracts without first defining them.

### Event design rules to resolve in Week 0

For each event, define:

- Event name/type.
- Event versioning approach.
- Unique event identifier.
- Aggregate/entity identifier.
- Event creation timestamp.
- Producer/owner.
- Consumer(s).
- Partition key.
- Required payload fields.
- Compatibility strategy.
- Retry and dead-letter behaviour.

These are design questions, not yet finalized field definitions.

### Outbox pattern

The plan is to use the outbox pattern for reliable publication of database changes as events.

The intended reliability goal is to avoid a situation where the database transaction succeeds but the corresponding event is permanently lost because the process crashes before publishing it.

The exact outbox implementation, polling/CDC approach, cleanup policy, and event-publishing transaction details are **UNDECIDED**.

### Idempotency

Consumers must tolerate receiving the same event more than once.

A duplicate `OrderCreated` event must not create duplicate assignment side effects. The exact idempotency storage and retention strategy are **UNDECIDED**.

### Dead-letter handling

A poison message that cannot be processed after the defined retry policy should be moved to a dead-letter topic. The project must demonstrate that this happens and document how an operator can inspect/reprocess it.

---

## 9. Database ownership and concurrency

### Database direction

Use PostgreSQL. The intended architecture is database-per-service: each service owns its data and other services should interact through APIs or events rather than directly querying another service's tables.

The exact physical database arrangement—separate PostgreSQL databases versus separate schemas/credentials within one local PostgreSQL instance—is **UNDECIDED**. Logical ownership must remain clear even if local development uses one PostgreSQL server.

Use Flyway for schema migrations.

### Critical assignment race condition

A central engineering requirement is preventing double assignment.

Example race:

- Dispatcher/process A sees Driver 17 as available.
- Dispatcher/process B also sees Driver 17 as available.
- Both attempt to assign Driver 17 to different deliveries.
- Without database-backed concurrency control, both could succeed.

The system must guarantee that only one active assignment wins.

### PostgreSQL concepts to learn and evaluate

- Transactions.
- Isolation levels.
- Row-level locks.
- `SELECT ... FOR UPDATE`.
- `SKIP LOCKED`.
- Conditional updates.
- Unique constraints and indexes.
- Transaction boundaries.
- Lock contention and deadlocks.

Do not select a specific locking strategy until the data ownership and transaction boundary are designed.

### Required concurrency proof

Create an automated test that:

1. Sets up one available driver.
2. Starts 100 concurrent assignment attempts against that driver.
3. Waits for all attempts to finish.
4. Verifies exactly one attempt succeeds.
5. Verifies the persisted data contains no conflicting active assignments.

Use a real PostgreSQL instance through Testcontainers for the integration test. A mock-only unit test is not sufficient proof of database concurrency correctness.

---

## 10. Reliability and fault tolerance

The system should demonstrate practical failure handling.

### Planned mechanisms

- Timeouts for remote service calls.
- Retries with backoff where retrying is safe.
- Circuit breakers using Resilience4j.
- Idempotent event consumers.
- Dead-letter topics for messages that cannot be processed.
- Health checks.
- Observable failures and retry counts.

### Important correctness rules

- Do not blindly retry non-idempotent operations.
- Do not treat Kafka delivery as exactly-once application processing by default.
- Do not acknowledge/commit a message before its required processing outcome is safely handled.
- Do not allow a retry loop to overload an already failing dependency.
- Do not silently discard failed work.
- Do not claim that data cannot be lost or duplicated without tests that demonstrate the relevant guarantees.

### Planned failure test

Kill a consumer while messages are being processed. Verify that the system recovers and that the defined business effects are neither lost nor duplicated.

The exact test procedure and expected guarantees must be documented when the consumer/offset strategy is implemented.

---

## 11. Caching and scaling

### Redis

Redis is planned for caching and TTL-based data.

The exact cache keys, cached entities, TTL values, invalidation strategy, and consistency requirements are **UNDECIDED**.

Do not cache data merely to include Redis in the stack. Identify a real read-performance or repeated-computation problem first.

### Worker scaling

Kafka consumers/workers should be independently scalable from request-serving APIs where the architecture permits it.

Monitor consumer lag and processing throughput. Later, use Kubernetes to demonstrate scaling based on resource usage and/or worker backlog.

### Kubernetes

Planned learning and demonstration:

- Deploy services as containers.
- Configure Kubernetes deployments and services.
- Configure health checks and resource requests/limits.
- Configure Horizontal Pod Autoscaler (HPA).
- Demonstrate scaling under a controlled workload.
- Use kind or minikube for a local Kubernetes demonstration.

A local HPA demonstration must be described honestly as a local demo. Do not claim production Kubernetes operation.

The exact HPA metrics adapter and Kafka-lag-based scaling implementation are **UNDECIDED**.

---

## 12. Machine-learning data and model

### Data generation

Most FleetFlow data will be simulated.

Build a simulator in Java or Python to generate:

- Delivery orders.
- Drivers.
- Driver movement along coordinates in a city.
- Location pings.
- Delivery completion times and outcomes.

The simulator should also be usable for repeatable load tests.

The exact simulation distributions, city map, data volume, and realism assumptions are **UNDECIDED**.

### Potential external datasets

1. **NYC TLC Trip Record Data**
   - Real taxi trip records with pickup/dropoff times and distances.
   - Potentially useful for learning travel-time and time-of-day patterns.
   - Not a parcel-delivery dataset; document the difference.

2. **Kaggle delivery datasets**
   - Search for "Amazon Delivery Dataset" and "Food Delivery Time Prediction".
   - Check current availability, provenance, terms, and license before use.
   - Do not assume a dataset is legally or technically suitable until checked.

3. **Open-Meteo**
   - Potential weather source.
   - The plan describes it as free and not requiring an API key; verify current terms and API details before integration.

4. **Distance/routing**
   - Start with the Haversine formula.
   - OSRM or OpenStreetMap routing is optional later.

### Model development

The current goal is to predict delivery time/ETA and delay probability.

The exact prediction target and model are not yet selected. Possible model types should be evaluated against a simple baseline rather than selected for novelty.

Document:

- Dataset source and license.
- Which records are simulated and which are real.
- Feature definitions.
- Target definition.
- Train/validation/test split.
- Evaluation metrics.
- Baseline performance.
- Model limitations.
- Inference latency.

Do not claim the model is accurate or production-grade without measured evaluation.

---

## 13. AI assistant requirements

Ollama is planned as the local LLM runtime.

The assistant should be an operational interface over real FleetFlow data, not a generic chatbot.

### Example user questions

- Why is a particular delivery delayed?
- Which drivers are currently available?
- Which deliveries have a high predicted delay risk?
- Summarize today's delivery performance.

### Grounding requirement

The assistant should retrieve the required data from authorized FleetFlow APIs/tools and then formulate an answer. If the data is unavailable, it should say so rather than fabricate it.

### Security considerations to design

- Authenticate the user making the request.
- Enforce the user's permissions when retrieving data.
- Restrict the assistant to explicitly permitted operations/tools.
- Do not expose secrets or unrestricted database access to the model.
- Treat user-provided text and retrieved data as untrusted input.
- Do not allow the LLM to execute arbitrary actions.

The exact tool-calling protocol and authorization flow are **UNDECIDED**.

---

## 14. Testing strategy and proof of completion

Testing is part of implementation, not a final cleanup task.

### Planned tools

- JUnit 5.
- Testcontainers with real PostgreSQL and Kafka.
- k6 or Gatling for load testing.

### Test categories

**Unit tests**
- Business rules.
- Validation.
- State transition rules.
- Assignment eligibility logic.

**Integration tests**
- Service/database integration.
- Kafka producer and consumer behaviour.
- Outbox publication.
- Idempotent processing.
- Dead-letter behaviour.

**Concurrency tests**
- 100 concurrent attempts to assign one driver.
- Exactly one successful assignment.

**Failure/recovery tests**
- Consumer interruption.
- Retry behaviour.
- Poison-message handling.
- Recovery after dependency failure.

**Load tests**
- Repeatable simulated delivery/order workload.
- Throughput and latency measurement.
- Resource usage and scaling behaviour.

### Evidence rule

For each phase, retain proof such as:

- Automated test output.
- A repeatable test command.
- Benchmark configuration and results.
- Screenshots or dashboard exports where useful.
- A short explanation of what the result does and does not prove.

Do not invent benchmark numbers. Measure them on the actual environment and record the machine/configuration used.

---

## 15. DevOps, monitoring, and observability

### Containers

- Dockerize services.
- Use Docker Compose for local development.
- Keep configuration outside source code.
- Do not commit secrets.

### CI/CD

GitHub Actions is planned.

The intended pipeline should eventually build and test the project and support the agreed deployment workflow. Exact workflow triggers, environments, registries, and deployment targets are **UNDECIDED**.

### Metrics and dashboards

Prometheus and Grafana are planned.

Potential metrics to expose and monitor include:

- Request count and latency.
- Error rates.
- Kafka consumer lag.
- Message processing throughput.
- Retry and dead-letter counts.
- Assignment success/failure counts.
- Worker activity.
- ML prediction latency.
- Service health.

These are candidate metrics; the final set should be based on implemented behaviour.

### Distributed tracing

OpenTelemetry and Jaeger are planned to trace requests and event-driven workflows across service boundaries.

The exact instrumentation, sampling, trace propagation, and retention configuration are **UNDECIDED**.

---

## 16. Frontend scope

The frontend is secondary and planned after the core backend, ML/AI, and infrastructure milestones.

### Planned technology

- React.
- Vite.
- JavaScript.
- Leaflet as a candidate map library.

### Planned screens/capabilities

- Order list.
- Live delivery/driver map.
- Alerts panel.

Exact page structure, user roles, visual design, and frontend API contracts are **UNDECIDED**.

Do not start expanding frontend scope before the backend milestones are working.

---

## 17. Development roadmap

The following is the current 18-week plan. It assumes substantial, near-full-time effort. It is an estimate, not a promise or fixed deadline. The order and completion evidence matter more than the calendar.

### Week 0 — Design

**Work:**

- Use a monorepo.
- Plan a Maven parent POM.
- Plan one root `docker-compose.yml`.
- Define service boundaries and responsibilities.
- Define database ownership/schema boundaries per service.
- Define initial event schemas, including `OrderCreated` and `DriverAssigned`.
- Define the order/delivery state machine.
- Record important design decisions in `docs/decisions.md`.

**Completion evidence:**

A written design that makes ownership, communication, and state transitions clear before implementation begins.

**Not yet completed:** Week 0 design. This is the next planned step.

### Phase 1 — Weeks 1–2: Auth, Gateway, Order Service

**Work:**

- Implement authentication and JWT.
- Implement the API Gateway.
- Implement order CRUD and validation.
- Add Flyway migrations.
- Run the local environment through Docker Compose.

**Done when:**

- The order flow works through the Gateway.
- Testcontainers integration tests pass.

### Phase 2 — Weeks 3–4: Fleet and Assignment

**Work:**

- Implement drivers.
- Implement vehicles.
- Implement availability.
- Implement atomic driver assignment.

**Done when:**

- A test makes 100 concurrent assignment attempts against one driver.
- Exactly one attempt wins.
- The database has no conflicting active assignment.

### Phase 3 — Weeks 5–6: Kafka

**Work:**

- Integrate Kafka.
- Implement the outbox pattern.
- Make `OrderCreated` trigger assignment processing.
- Implement idempotent consumers.
- Implement a dead-letter topic.

**Done when:**

- Replaying the same event twice does not repeat the business effect.
- A poison message reaches the DLQ.

### Phase 4 — Week 7: Tracking and Notification

**Work:**

- Simulate driver location pings.
- Process tracking/status updates.
- Generate delay alerts.
- Implement notification workers.

### Phase 5 — Weeks 8–9: Redis and Fault Tolerance

**Work:**

- Add caching where justified.
- Add retries.
- Add circuit breakers.
- Add failure/chaos tests.

**Done when:**

- A consumer can be killed mid-run.
- The system recovers.
- The defined business effects are not lost or duplicated.

### Week 10 — First finished-version checkpoint

**Deliverables:**

- Clean README.
- Architecture diagram.
- Demonstration video.
- Short benchmark with measured numbers.

This checkpoint protects against allowing later ML, AI, Kubernetes, and frontend work to delay the first usable project version.

After this checkpoint, FleetFlow can be represented on a resume as a working project, with claims limited to features that are actually implemented and demonstrated.

### Phase 6 — Weeks 11–12: ML ETA Service

**Work:**

- Prepare datasets.
- Train and evaluate a model.
- Serve predictions through FastAPI.
- Call the ML service from Tracking.

### Phase 7 — Week 13: Ollama Assistant

**Work:**

- Integrate Ollama.
- Implement tool/API calling against FleetFlow data.
- Keep the initial assistant scope small and grounded.

### Phase 8 — Weeks 14–15: Docker Polish and Kubernetes

**Work:**

- Finalize Dockerfiles.
- Create Kubernetes manifests.
- Deploy to kind or minikube.
- Demonstrate HPA locally.
- Document the local-demo limitation.

### Phase 9 — Week 16: CI/CD and Monitoring

**Work:**

- Implement GitHub Actions.
- Configure Prometheus and Grafana.
- Add distributed tracing with OpenTelemetry and Jaeger.

### Phase 10 — Weeks 17–18: React Dashboard

**Work:**

- Build the order list.
- Build the live map.
- Build the alerts panel.

---

## 18. Repository and documentation practices

### Monorepo

The agreed direction is a monorepo with a Maven parent POM and a root Docker Compose file.

The exact directory structure is **UNDECIDED**. Design it during Week 0 rather than assuming a structure.

### Decision log

Maintain `docs/decisions.md`.

Record decisions such as:

- Why Kafka was selected.
- Why the outbox pattern is used.
- Why a service owns a particular database/table.
- Why a particular concurrency-control strategy was selected.
- Why a specific event key/partition strategy was selected.
- Why a particular retry or idempotency strategy was selected.

Each entry should capture the context, decision, alternatives considered, and consequences.

### Git habits

- Commit small and often.
- Use meaningful commit messages.
- Keep implementation and documentation synchronized.
- Do not claim a feature is complete until its relevant tests/evidence exist.

### README honesty

Clearly label:

- Simulated data.
- External datasets.
- Locally hosted components.
- Local Kubernetes demonstrations.
- Actual benchmark environment and results.
- Implemented versus planned features.

---

## 19. Explicit non-goals for the initial version

Do not expand the first version into an unnecessarily broad logistics product.

The following are explicitly out of the initial scope:

- Real payment integration.
- A real driver mobile application.
- Complex warehouse management.
- Multi-country logistics.
- Claims of production-scale operation without evidence.

Drivers and delivery events can initially be simulated.

Additional features should only be introduced after discussing their value and getting agreement.

---

## 20. Open decisions — do not assume these are settled

These questions remain open and should be resolved deliberately during design:

1. Exact monorepo directory structure.
2. Whether local PostgreSQL uses separate databases or separate schemas/credentials for each service.
3. Final service boundaries and which service owns driver availability and assignment records.
4. Exact database tables, fields, indexes, constraints, and relationships.
5. Exact order/delivery state machine and allowed transitions.
6. Exact roles and authorization matrix.
7. API endpoints and request/response contracts.
8. Event payload schemas, versions, keys, and compatibility rules.
9. Outbox implementation strategy.
10. Kafka topic names, partition counts, retention, and retry/DLQ policy.
11. Assignment eligibility and selection algorithm.
12. Location-ping frequency, storage, and retention.
13. Notification channels.
14. Redis cache use cases, keys, TTLs, and invalidation.
15. ML model, prediction targets, datasets, and evaluation metrics.
16. Ollama model and tool-calling design.
17. Kubernetes HPA metrics and scaling configuration.
18. CI/CD deployment target.
19. Frontend screens beyond the initial order list, map, and alerts panel.

When helping with one of these, ask only the clarification needed for the current decision. Do not silently make it a permanent design choice.

---

## 21. Working instructions for an AI assistant

When this document is attached, follow these instructions:

### Understand the project first

- Treat this document as the primary project context.
- The user is building FleetFlow as a new, backend-focused portfolio project.
- Do not confuse FleetFlow with the user's earlier CupFlow ERP project.
- Respect the current roadmap and the order of phases.

### Be accurate about project status

- Do not describe planned features as implemented.
- Do not claim tests pass unless test output has been provided or observed.
- Do not invent benchmark results, performance numbers, dataset contents, or deployment status.
- Treat all items in the Open Decisions section as undecided until the user confirms a decision.

### Keep scope controlled

- Do not redesign the architecture without explaining why and asking first.
- Do not add services, modules, fields, dependencies, or infrastructure without asking first.
- Do not add a technology just to make the project sound more advanced.
- Prefer the smallest implementation that satisfies the current phase.
- Do not jump ahead to later phases unless the user asks.

### Implementation assistance

When asked to implement something:

1. Identify the current phase and the specific task.
2. Check whether the relevant design decision has already been made.
3. If it has not, ask the smallest necessary question or clearly present a proposal for approval.
4. Explain the relevant files and changes.
5. Provide code consistent with the confirmed stack and repository structure.
6. Include appropriate tests, especially for concurrency and failure-sensitive behaviour.
7. Explain how to run and verify the change.
8. Do not claim success until the user runs it or actual execution evidence is available.

### Teaching style

The user has Java/Spring Boot experience but is learning several distributed-systems and DevOps concepts.

- Explain unfamiliar concepts from first principles when asked.
- Use practical FleetFlow examples.
- Explain why a technology or pattern is needed.
- Use step-by-step implementation guidance.
- Prefer concrete examples and testable outcomes over abstract descriptions.
- Do not over-explain topics the user already understands unless asked.

### Conversation workflow

- Work sequentially through the roadmap.
- Keep track of confirmed decisions and completed milestones when the user provides updates.
- Ask before introducing new scope.
- Answer the specific follow-up question rather than adding unrelated suggestions.
- Be honest and prioritize correctness over agreement.

---

## 22. Current project status at the time this document was created

| Item | Status |
|---|---|
| Project name selected | Complete |
| Logistics domain selected | Complete |
| Backend-first priority selected | Complete |
| Main technology direction selected | Complete |
| Initial service candidates identified | Draft |
| Learning prerequisites listed | Complete |
| 18-week roadmap drafted | Complete |
| Week 0 architecture design | Not started |
| Final service boundaries | Undecided |
| Database schemas | Undecided |
| Event contracts | Undecided |
| Order state machine | Undecided |
| Repository implementation | Not started |
| Backend implementation | Not started |
| ML implementation | Not started |
| AI implementation | Not started |
| Docker/Kubernetes implementation | Not started |
| Frontend implementation | Not started |

**Next planned activity:** Week 0 — Design. Finalize service boundaries, data ownership, event contracts, and the order/delivery state machine before beginning Phase 1 implementation.

---

## 23. Short project summary for quick context

FleetFlow is a backend-focused, event-driven logistics and fleet management platform. It is planned as a Java 21 and Spring Boot microservices system using PostgreSQL, Kafka, Redis, Docker, and later Kubernetes. Its core workflow covers delivery-order creation, driver/fleet management, concurrency-safe driver assignment, shipment tracking, and asynchronous notifications. Kafka consumers act as background workers. A Python FastAPI service using scikit-learn will predict delivery ETA and delay probability. An Ollama-powered assistant will answer operational questions using actual FleetFlow APIs/data. The project will include automated integration, concurrency, failure-recovery, and load tests, plus Prometheus/Grafana monitoring, OpenTelemetry tracing, GitHub Actions CI/CD, and a later React/Vite dashboard. Most operational data will initially be simulated and must be labelled honestly. The project is currently at the design stage: Week 0 decisions are not yet finalized, and no implementation should be assumed complete.
