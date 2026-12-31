# Fleet product requirements

Round 13 approved the roadmap on 2026-12-28. Planning is complete. Stage 7.3 includes Auth and React automatic sign-in (R34). Stage 7.6 routes customer authentication through Home to /book (R35, R76). Stage 7.4 supports name edits through the API (R38). Stage 7.7 includes responsive navigation, the basic order list, read-only identity and sign-out (R73–R75, R151–R152). Stage 7.8 integrates inline editing and read-only email (R38, R153). Stage 7.5 enforces R26 at order creation. Stage 7.8 implements the booking-time prompt and draft preservation (R154). The mobile 7.7A sheet is implemented (R155–R156). Stage 7.9 adds frontend tests and builds to CI (R139). Stage 8.1 configures Geoapify in Order Service under R11 and R134. Stage 8.2 implements the customer autocomplete API for both stops (R08, R11). Stage 8.3 applies R10 to autocomplete and both stops at order creation. Stage 8.4 adds the reverse geocoding API for R15. Stage 8.5 implements the random stop pair API and local dataset (R09, R12). Stage 8.6 implements the road preview API for R13. Stage 8.7 connects address selection, Shuffle, Swap, static markers, route previews and booking (R06–R13). Stage 8.8 adds draggable booking pins, reverse lookup and route validation on drop (R14–R15). Stage 8.9 synchronizes confirmed stops, pins and driving previews after edits (R16). The approved palette is applied to existing screens (R157). Stage 8.10 adds failure and integration coverage for existing booking requirements. Stage 9.1 adds storage for delivery details and initial quote snapshots. Stage 9.2 implements verified sender and SELF or OTHER recipient snapshots in Order Service (R22, R23, R29–R31, R39). Stage 9.3 adds optional unit and instruction handling at each stop in Order Service (R32, R33). Stage 9.4 configures the approved USD rates (R41, R42). Stage 9.5 implements internal pickup-to-delivery mileage charges and cent rounding (R41–R44). Stage 9.6 implements the approved component-based initial ETA for R46. Stage 9.7 validates customer quotes and returns server-calculated fees and ETA (R41–R46, R50). Stage 9.8A adds sender, recipient and optional stop fields to /book. Stage 9.8B shows the server fee breakdown and estimated delivery range before booking (R45–R46), preserving the mobile sheet gestures (R155–R156). Stage 9.8C keeps reviewed stops and quotes synchronized, guards pending submissions across customer navigation and fixes the Login and My Orders headers during scrolling. The approved pre-9.9 correction preserves activity colours with a separate stale GPS badge and recovers verified interrupted simulated assignments without releasing work based on GPS age. Stage 9.8D keeps the reviewed total visible during scrolling and preserves the mobile map and sheet gestures across responsive layouts (R45, R155–R156). Stage 9.9 recalculates and stores the initial booking estimate and records accepted milestones separately (R41–R46, R50). Stage 9.10 adds calculation, revalidation and outcome replay tests for those decisions. Stage 9.10A strengthens frontend CI synchronization and failure diagnostics under R139. Price locking remains in Stage 10. Ask before frontend edits and before adding interview cases.

Use this register for decisions, the [handoff](Logistics_Fleet_Management_System_Handoff.md) for stage sequencing and checks, and the [implementation guide](Fleet_Implementation_Guide.md) for working behavior. Stage numbers indicate delivery targets. Locked means agreed scope. Only implementation evidence confirms delivery. Deferred items remain on the roadmap. Revised rows show the current rule. Superseded rows preserve history only. Append future decisions with stable IDs and link any replaced rule.

## Release boundaries

- **MVP through 13** — Book a custom delivery, track it, handle cancellation or completion, and review notices and history. Admins can inspect orders and alerts. Demonstrate from a clean local Compose environment.
- **AI V1 through 16** — Start after Stage 9.10A under R159. Ground answers in approved policies. Keep operational data outside the assistant.
- **Portfolio V1 through 20** — Benchmark retrieval first. Measure the stack, exercise Redis, then demonstrate remotely for zero spend. The scheduled demo fallback still requires access control and a recording.
- **After Portfolio V1** — Live AI tools, saved addresses, dispatcher operations, analytics, traffic pricing, ML, workflows, Kubernetes and final presentation.

Provider names, hardware sizing, sample traffic multipliers and specific Shuffle distance limits remain implementation choices. Geoapify is locked for address search. No paid fallback is authorized.

## Product direction

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R01 | 14 | Superseded by R159 | Finish the customer and admin MVP before starting AI. |
| R02 | 14–16 | Locked | RAG and pgvector are mandatory. |
| R03 | 14 | Locked | Begin AI immediately after the Stage 13 acceptance test. |
| R04 | 7 | Superseded by R76 | Temporary Home button only. |
| R05 | 31 | Deferred | Owner decides the final Home design later. |
| R06 | 8 | Locked | Provide a dedicated Book Delivery page. |
| R07 | 8 | Locked | Accept custom pickup and drop-off addresses. |
| R08 | 8 | Locked | Autocomplete both addresses. |
| R09 | 8 | Locked | Shuffle selects both addresses randomly. |

## Locations

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R10 | 8 | Locked | Both stops must be inside Manhattan. |
| R11 | 8 | Locked | Use Geoapify for autocomplete. |
| R12 | 8 | Locked | Use a local address dataset for Shuffle. |
| R13 | 8 | Locked | Preview the road route and distance. |
| R14 | 8 | Locked | Allow dragging both pins. |
| R15 | 8 | Locked | Reverse geocode moved pins into addresses. |
| R16 | 8 | Locked | Recalculate the route when a stop changes. |
| R17 | 9 | Locked | One parcel per booking. |
| R18 | 9 | Locked | Immediate delivery only. |

## Delivery scope

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R19 | 9 | Locked | Do not collect parcel type, dimensions or weight. |
| R20 | 9 | Locked | Cars only for the MVP. |
| R21 | 9 | Locked | Omit vehicle selection. |
| R22 | 9 | Locked | The authenticated customer is the sender. |
| R23 | 9 | Locked | Read sender details from their profile. |
| R24 | 7 | Locked | Collect onboarding details at registration. |

## Onboarding and contacts

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R25 | 7 | Revised by R39 | Require full name, email and password. Original mobile requirement removed. |
| R26 | 7 | Locked | Existing customers may sign in. Require missing profile details before booking. |
| R27 | 7 | Locked | Leave admin and dispatcher onboarding unchanged. |
| R28 | 7 | Superseded by R39 | Validate mobile number format. |
| R29 | 9 | Locked | Offer self or another recipient. |
| R30 | 9 | Locked | For self, reuse the customer’s name. |
| R31 | 9 | Revised by R39 | For another recipient, require full name only. Original phone requirement removed. |
| R32 | 9 | Locked | Optional apartment, suite or floor at either stop. |
| R33 | 9 | Locked | Optional instructions at each stop. |

## Account and identity

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R34 | 7 | Locked | Automatically sign in after registration. |
| R35 | 7 | Locked | Open Home after registration, following R76. |
| R36 | 7 | Locked | Use email and password for login. |
| R37 | 7 | Revised by R74 | Dedicated Account page via desktop header or mobile bottom bar. |
| R38 | 7 | Locked | Allow editing the customer’s name. |
| R39 | 7–9 | Locked | Exclude mobile numbers from registration, profiles and delivery contacts. |
| R40 | Later | Deferred | Defer password recovery. |

## Pricing and ETA

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R41 | 9 | Locked | Base charge is USD 5. |
| R42 | 9 | Locked | Add USD 2 per OSRM road mile from pickup to delivery. |
| R43 | 9 | Locked | Round the USD total to cents. |
| R44 | 9 | Locked | Exclude travel to pickup from charges. |
| R45 | 9 | Locked | Show the fee breakdown before confirmation. |
| R46 | 9 | Locked | Show an estimated delivery time range before booking. From confirmation to delivery use OSRM driving time plus assignment (0–180 s), pickup travel (120–360 s), collection (30–90 s) and additional pickup and delivery delays (0–60 s and 0–90 s). Round up to seconds internally and minutes for display, independent of simulation speed. |
| R47 | 11 | Locked | Refine ETA after driver assignment. |
| R48 | 10 | Locked | Lock the price on confirmation. |
| R49 | 8–9 | Locked | Keep the draft on routing failure. |
| R50 | 8–10 | Locked | Require a valid route to confirm. |
| R51 | 25 | Deferred | Introduce traffic-based pricing later. ML and multiplier values remain open. |

## Booking and simulated payments

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R52 | 10 | Locked | Simulate payment at booking. |
| R53 | 10 | Locked | Collect no card data or real money. |
| R54 | 10 | Locked | One booking review screen. |
| R55 | 10 | Locked | Display the total on the confirmation button. |
| R56 | 10 | Locked | Reuse the booking reference on retries. |
| R57 | 10 | Locked | Prevent duplicate orders and simulated charges. |
| R58 | 10 | Locked | Open live tracking immediately after confirmation. |
| R59 | 10 | Locked | Support multiple independent active deliveries. |
| R60 | 12 | Locked | Reopen individual deliveries from My Orders. |

## Cancellation and exceptions

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R61 | 11 | Locked | Allow cancellation until pickup confirmation. |
| R62 | 11 | Locked | First accepted pickup or cancellation wins. |
| R63 | 11 | Locked | Fully refund eligible cancellations. |
| R64 | 11 | Locked | Release the assigned driver on successful cancellation. |
| R65 | 11 | Locked | Show “Still looking” after an unsuccessful initial search. |
| R66 | 11 | Locked | Retry assignment every 30 seconds. |
| R67 | 11 | Locked | Cancel and refund after three minutes total without assignment, including the initial search. |
| R68 | 11 | Locked | Warn after 30 seconds without GPS updates. |
| R69 | 11 | Locked | Before pickup retain the assignment and allow free cancellation during GPS loss. |
| R70 | 11 | Locked | After pickup freeze the last known marker and show its timestamp during GPS loss. |
| R71 | 11 | Locked | Pause ETA and alert operations during post-pickup GPS loss. |
| R72 | 11 | Locked | Resume tracking automatically on recovery. |

## Customer navigation, orders and inbox

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R73 | 7 | Locked | Desktop header has Home, Book Delivery, Account and My Orders. |
| R74 | 7 | Locked | Mobile uses the same four destinations in a fixed bottom bar. |
| R75 | 7 | Locked | No duplicate mobile top navigation. |
| R76 | 7 | Locked | Home temporarily redirects to Book Delivery. |
| R77 | 31 | Deferred | Final Home design comes later. |
| R78 | 12 | Locked | My Orders has Active and History tabs. |
| R79 | 12 | Locked | Newest bookings first. |
| R80 | 12 | Locked | History includes delivered and cancelled orders. |
| R81 | 12 | Locked | Show prior booking, available route and charge or refund. |
| R82 | 12 | Locked | Repeat delivery opens a new draft with the same stops. |
| R83 | 12 | Locked | Require a fresh quote for repeat deliveries. |
| R84 | 22 | Deferred | Defer saved addresses until after AI V1. |
| R85 | 12 | Locked | In-app notices for assignment, pickup, delivery, cancellation including timeout, and refunds. |
| R86 | 12 | Locked | Track unread notification count. |
| R87 | 12 | Locked | Keep temporary search and GPS warnings on tracking. |

## Admin and dispatcher

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R88 | 12 | Locked | Top-corner bell on every signed-in customer screen on desktop and mobile. |
| R89 | 12 | Locked | Show unread count on the bell. |
| R90 | 13 | Locked | Read-only admin orders page. |
| R91 | 13 | Locked | Search by order ID and filter by status. |
| R92 | 13 | Locked | Show driver, timeline and payment or refund details. |
| R93 | 13 | Locked | Dedicated admin Alerts page. |
| R94 | 13 | Locked | Open and Resolved tabs with automatic resolution. |
| R95 | 13 | Locked | Link incidents to driver and order. |
| R96 | 13 | Existing | Keep automatic assignment. |
| R97 | 23 | Deferred | Defer dispatcher dashboard and manual assignment. |
| R98 | 13 | Locked | Count pending, assigned, in-transit, delivered and cancelled orders. |
| R99 | 24 | Deferred | Defer charts and financial analytics. |

## Ask Fleet scope

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R100 | 16 | Locked | Ask Fleet V1 answers policy questions only. |
| R101 | 14–15 | Locked | Implement RAG with PostgreSQL and pgvector. |
| R102 | 13–15 | Locked | Only approved customer policies and FAQs enter the corpus. |
| R103 | 16 | Locked | Open Ask Fleet from My Orders, tracking and order details. |
| R104 | 14 | Locked | No paid inference or embedding APIs. |
| R105 | 14 | Locked | Prefer remotely deployable models and providers. |
| R106 | 16 | Locked | Remember follow-ups only within the current chat. |
| R107 | 16 | Locked | Clear chat on close or sign-out. |
| R108 | 21/28 | Deferred | Defer live data and transactional AI. |

## AI architecture

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R109 | 14 | Locked | Use free hosted inference with a provider-enforced daily cap. |
| R110 | 14 | Locked | Offer local inference for development. |
| R111 | 14 | Locked | Make inference providers configurable. |
| R112 | 14–16 | Locked | Send only the policy question, needed chat context and relevant public passages. Warn against entering personal data. Never attach customer or order records. |
| R113 | 14 | Locked | Dedicated Python FastAPI service. |
| R114 | 14 | Locked | Route AI requests through Gateway. |
| R115 | 13–15 | Locked | Version the Markdown knowledge base in Git. |
| R116 | 15 | Locked | Provide a repeatable import command. |
| R117 | 15 | Locked | Refresh changed embeddings and remove obsolete passages. |
| R118 | 16 | Locked | Cite supporting policy sections. |
| R119 | 16 | Locked | Decline unsupported claims and direct users to the appropriate screen. |
| R120 | 16 | Locked | Offer keyword FAQ search when inference or embeddings are unavailable. |

## Retrieval and evaluation

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R121 | 15 | Locked | Combine semantic and keyword results in V1. |
| R122 | 15 | Locked | Use pgvector similarity search. |
| R123 | 15 | Locked | Use PostgreSQL full-text search. |
| R124 | 14 | Locked | Signed-in customers only. |
| R125 | 14 | Locked | Enforce access at Gateway and AI service. |
| R126 | 16 | Locked | Opening chat never automatically sends order context or ID. |
| R127 | 16 | Locked | No application-level per-user limits or shared daily budget during student development. |
| R128 | 14–16 | Locked | Respect provider free-tier limits. No paid overflow. |
| R129 | 16 | Locked | Use 20 reviewed evaluation questions initially. |
| R130 | 16 | Locked | Block release for wrong prices, refund or cancellation terms, or invented live order facts. |
| R131 | 17 | Locked | Prioritize retrieval experiments, reranking and benchmarks immediately after V1. |

## Infrastructure

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R132 | 13 | Locked | Deliver reproducible local Compose deployment first. |
| R133 | 20 | Locked | Demonstrate remotely after AI V1. |
| R134 | 7–32 | Locked | Zero spending across the entire project. |
| R135 | 19 | Locked | Complete a Redis learning exercise even for a small measured gain. |
| R136 | 18–19 | Locked | Benchmark before and after caching. |
| R137 | 10–19 | Locked | PostgreSQL remains authoritative for bookings, assignments and refunds. |
| R138 | 7–20 | Locked | Expand CI incrementally. |
| R139 | 7 | Locked | Add frontend tests and builds to CI. |
| R140 | 14–15 | Locked | Add Python tests and offline retrieval CI. |
| R141 | 16 | Locked | Run hosted evaluation separately from regular CI. |
| R142 | 7–13 | Locked | Include basic timing and error logs during MVP work. |
| R143 | 18 | Locked | Add observability and load tests after retrieval benchmarks. |
| R144 | 13–20 | Locked | Keep Docker Compose as the main deployment environment. |
| R145 | 30 | Deferred | Defer Kubernetes until after Portfolio V1. |

## Final release decisions

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R146 | 13 | Superseded by R159 | Gate AI on a complete customer journey, read-only admin orders and alerts, and a clean Compose demo. |
| R147 | 17–20 | Locked | Portfolio V1 includes advanced retrieval benchmarks, observability, Redis and zero-spend remote demonstration. Live order AI, ML and dispatcher work follow. |
| R148 | 20 | Locked | If free hosting cannot fit the stack, accept a scheduled access-controlled self-hosted demo plus a recorded walkthrough. |
| R149 | Docs | Locked | Maintain both existing guides and a single decision register. Wait for explicit implementation approval. |

## Approved Stage 7 frontend decisions

| ID | Stage | Decision status | Requirement |
| --- | --- | --- | --- |
| R150 | 7.6 | Locked | Use React Router with role-specific routes, separate login and registration URLs, and in-memory authentication. Refresh requires sign-in. |
| R151 | 7.7 | Locked | Preserve the Fleet visual identity and admin dashboard. Order the customer destinations Home, Book Delivery, My Orders, Account. Use customer initials and an active indicator. |
| R152 | 7.7–12 | Locked | Reuse the current order list and tracker with individual delivery routes. Full Active and History functionality remains in Stage 12. |
| R153 | 7.8 | Locked | Center the Account page, allow inline name editing, keep email read-only and include sign-out. |
| R154 | 7.8 | Locked | Prompt for a missing name when booking with a desktop dialog or mobile bottom sheet. Preserve the draft, allow dismissal and retain access to existing orders. |
| R155 | 7.7A | Locked | Use split, full-map and expanded-detail states on mobile booking and tracking screens. Hide both bars for full map. Retain bottom navigation in expanded details. Preserve admin and authentication behavior. |
| R156 | 7.7A | Locked | Only the sheet heading and handle resize the card by dragging. Keep body scrolling independent. Support vertical map swipes and restore split view on a stop or assigned-driver tap without exposing nearby driver details. |

## Approved Stage 8 frontend decisions

| ID | Stage | Status | Requirement |
|---|---|---|---|
| R157 | 8 | Locked | Use continuous muted sage grey #A5A79B across pages and navigation without navbar separation. Use warm beige #E8D2B5 sparingly and reserve deep burgundy #590907 for highlights. Supporting neutrals are ivory #FAF8F5, white #FFFFFF and charcoal #292824. This updates the visual identity in R151 while preserving navigation and dashboard behaviour. |
| R158 | 8 | Locked | Use warm beige for My Orders cards and Account panels, including sign-out. Hide scrollbar indicators throughout Fleet while preserving native scrolling and keyboard access. |

## Phase 2 sequencing

| ID | Stage | Status | Requirement |
|---|---|---|---|
| R159 | 14-17 | Locked | Start policy AI after 9.10A. Prepare the Stage 13.8 customer knowledge base in S14P0 using implemented features only. Return to Stages 10-13 after this AI phase, refresh the policies and retain the clean Compose MVP acceptance checks. This replaces the sequencing gates in R01 and R146. |
