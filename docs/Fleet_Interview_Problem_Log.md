# Fleet interview problem log

Ask the project owner before adding another case. Propose the symptom, the engineering lesson and the evidence first. Only record approved cases. Distinguish local tests from customer incidents.

## Engineering challenges at a glance

For interview practice, cover the last column and answer each question aloud. Explain what could go wrong, which rule must hold, how Fleet enforces it and how you checked it. These are revision prompts drawn from the project. The detailed cases below distinguish observed bugs from design risks.

### Creating an order and assigning a driver

| Engineering challenge | Recall question | What to remember |
|---|---|---|
| Database concurrency | What if 100 requests compete for one driver? | Test distinct orders and retries separately. In the Stage 3 contention test, 100 distinct orders produced one successful claim and 99 empty results. For 100 requests for one order, every caller got the same assignment. |
| Transaction isolation and row locking | Two orders see the same nearest driver. Who gets them? | The candidate list reserves nobody. At claim time, lock the driver and recheck availability, active work, breaks, GPS freshness and distance. A locked nearest driver can be skipped for another eligible one. |
| Geospatial indexing | How do we find drivers near a pickup on a cell boundary? | H3 resolution 8 narrows the search to nearby cells. Apply the exact 5 km distance rule and rank the survivors. Compare boundary results against a full scan to catch missed candidates. |
| Transactional outbox | What if the database commits and Kafka is unavailable? | Save the pending order and its OrderCreated event in one transaction. A publisher can retry later. A retry can publish twice, which is why consumers also need deduplication. |
| Cancellation races | What if DriverAssigned arrives after cancellation? | Fleet records cancellation to prevent a future claim. If a claim already succeeded and cancellation won in Order, release the driver and keep the order cancelled. |

### Tracking a delivery across services

| Engineering challenge | Recall question | What to remember |
|---|---|---|
| Distributed consistency | Why could a pickup notice appear while Order still says ASSIGNED? | Tracking accepts the milestone and records the notice locally. Order advances after consuming the event. Separate transactions create a brief delay between views. |
| Idempotency | What prevents duplicate pickup or delivery notices? | Event receipts detect repeated event IDs. Unique assignment and milestone constraints guard the business action. Four replayed reports still left two milestones and two notices. |
| Fault recovery | What happens if Tracking stops before pickup? | Kafka retains the reports. Tracking consumes the backlog on restart. Check the final order, completed assignment and released driver. Simulation restart is a separate test of trip recovery. |
| GPS freshness and event ordering | Can a driver be delivering with stale GPS? | Yes. Activity describes work and freshness describes the last usable fix. Ignore older fixes. A fresh report resolves an open stale alert. See the Stage 6A Part 3 case below. |
| Data lifetime and ownership | Why does the customer keep a completed route when the admin loses it? | The customer follows an order. The admin inspects a driver's current assignment. Check driver, order and assignment IDs before showing the route. See Stage 6A Part 4. |

### Displaying a live fleet safely

| Engineering challenge | Recall question | What to remember |
|---|---|---|
| Role-based access control | Can a customer call the admin API directly? | Gateway and Fleet enforce ADMIN access. Anonymous reads returned 401 and customer and dispatcher reads returned 403. Denial during polling clears the dashboard. See Stage 6A Part 8. |
| Asynchronous request cancellation | What if Anna's trip arrives after the admin selects Ben? | Abort the previous request and check identity before rendering. In Chrome, hold Anna's response, select Ben and release it. See the Part 7 follow-up. |
| React and Leaflet lifecycle | Why did signing out crash only at certain zoom levels? | Restoring the zoom limit during cleanup triggered a zoom after map removal. Move the change to a live map update. Reproduce at 320 px and zoom 11. See Stage 6 Part 8F. |
| Mobile gesture handling | How can users scroll 100 drivers while keeping the map visible? | Only the handle and header resize the card. Its body scrolls independently. The touch test checks that the content moves, the header stays pinned and the card height stays fixed. |
| Performance measurement | What does the 32 ms result establish? | Five local HTTP samples for 100 drivers had a 32 ms median and 23,280 decoded bytes each. The UI held 100 rows and 98 markers because two positions were missing. Fixed positions and blank tiles leave rendering speed and production capacity unmeasured. |

For implementation details and repeatable tests, use the [implementation guide](Fleet_Implementation_Guide.md). For stage history and verification status, use the [handoff](Logistics_Fleet_Management_System_Handoff.md).

## Stage 6 Part 8F | Signing out on a narrow map crashed Leaflet

**Interview question.** Tell me about a bug that was hard to reproduce on your development machine.

**Short answer.** During responsive testing, signing out while searching for a driver could crash the map. I reproduced it on a 320 px viewport by zooming out before logout. I traced it to a React cleanup that changed Leaflet's minimum zoom after the map was removed. I moved that change into the update that fits a live map to its bounds. We repeated the logout flow at four widths and kept the case in the browser regression suite.

### Why the bug depended on zoom

1. Drivers on opposite edges of a 5 km pickup radius can be 10 km apart. On a narrow screen we allowed zoom 11 during search so both could fit. Other views normally start at a minimum of 12.
2. Logout tore down the map. Restoring the minimum to 12 in cleanup seemed harmless on desktop because a map already at 12 or above did not need to move.
3. At 11, raising the minimum triggered an immediate zoom. Leaflet needed the center of a map whose pane had already been removed. The error mentioned `_leaflet_pos`. The useful clue was the call path from `setMinZoom` through `setZoom` to `getCenter`.

### Fix and evidence

[FleetMap.jsx](../frontend/src/components/map/FleetMap/FleetMap.jsx) sets `map.setMinZoom(searchId ? 11 : 12)` before fitting bounds while the map is mounted. Cleanup releases resources such as listeners and animations. The next live view chooses its own zoom limits.

From `frontend`, run `npm ci`, `npm test` and `npm run test:search` with Chrome available. [The browser regression](../frontend/scripts/search-regression.mjs) covers 320, 390, 768 and 1440 px. At Part 8F all four widths, ten Node tests and the production build passed. Ten separate screenshot comparisons also matched unchanged views. Screenshots alone would miss a JavaScript exception during logout.

**Follow-up — why avoid a null check?** A map object can still exist after its DOM panes have gone. Updating zoom only while mounted removes that dependency on cleanup order and preserves the intended zoom limits.

## Stage 6A Part 3 | Counting work and GPS health separately

**Interview question.** How would you show a driver who is delivering a parcel when their GPS stops updating?

**Short answer.** I kept the driver's work and the age of their location separate. An accepted pickup tells us the driver is delivering. A GPS outage tells us only that the last position might be out of date. We return both facts, keep the last known point and count the driver once in each breakdown.

### The design challenge

During a Part 2 local simulation, four of 100 drivers had UNKNOWN activity. A missing idle label can occur between a break and a later report. It tells us nothing conclusive about whether coordinates are available. Likewise, replacing DELIVERING with STALE would undercount active deliveries. Adding stale drivers to a list of work categories could count a person twice.

### How we tested it

The Part 3 isolated API test in [admin-access.ps1](../infra/stage6-e2e/admin-access.ps1) used controlled PostgreSQL rows and real Auth, Gateway and Fleet services. This was a design exercise with reproducible fixtures, not a production incident.

| Driver fixture | Activity | GPS | API result |
| --- | --- | --- | --- |
| Accepted pickup, 45-second-old fix | DELIVERING | STALE | Keep the last point and work status |
| New fix with no idle label | UNKNOWN | FRESH | Keep the current point |
| Missing report or future timestamp | Varies | NO_POSITION | Return the driver with no marker position |

Run 41f0ae79bc returned 100 unique drivers. The work breakdown was 96 waiting, 2 unknown, 1 on break and 1 delivering. The GPS breakdown was 96 fresh, 2 stale and 2 without usable positions. Each independently summed to 100. We also tested the precise time boundaries.

**Follow-up — what if drivers move while the counts are calculated?** A single SQL statement reads the rows with one database timestamp. The service builds both sets of totals from the same rows it returns. Separate queries could otherwise see different fleet states during an update.

**Trade-off.** The snapshot describes the latest information Fleet received. A delayed event can make the GPS look stale even when the vehicle is moving. GPS age alone cannot diagnose the cause.

## Stage 6A Part 4 | One completed route, two different views

**Interview question.** How do you stop an admin from seeing a driver's previous delivery while still letting a customer see where their parcel was delivered?

**Short answer.** The customer follows an order. The administrator follows a driver whose assignment can change. I kept completed snapshots keyed by order for customer tracking and restricted the admin lookup to the driver's current assignment. I also checked the assignment again after fetching the addresses and route because the driver could finish or switch jobs during those calls.

**Why a driver ID alone is insufficient.** Suppose a request starts while a driver handles order A. The driver finishes A and receives B before the route response returns. A response for A might still contain valid coordinates but would put the wrong customer's stops on the selected driver's map.

**Implementation.** Fleet gets the current assignment, then Order and Simulation match driver, order and assignment together. Simulation returns only the active published GPS snapshot. Private movement during an outage and completed history stay out of this lookup. Fleet checks again after the network calls. A released driver returns 204. A changed assignment returns 409 so the caller can refresh. This avoids holding database locks during network requests. A response is still a point-in-time observation, so the UI must also ignore responses for a selection it has since abandoned.

**Evidence.** The isolated delivery run 3234eaa671 verified the route at pickup, during Simulation downtime and after recovery. When delivery finished, the admin trip returned 204 while the customer's completed map survived a second restart. A separate controlled test changed the assignment between Fleet reads and verified 409. Simulation tests rejected mismatched IDs. This was a lifecycle design challenge tested locally, not a reported production data leak.

### Part 7 follow-up | Switching drivers during a slow request

**What if the backend returns the correct trip but the user has already selected someone else?** The backend can confirm that a trip still belongs to Anna, but it cannot know the admin just selected Ben. Rendering whichever response finishes last could show Anna's addresses under Ben's name.

In React, useSelectedDriver scopes the timer and AbortController to the selected ID. Changing drivers aborts the previous request. After each awaited read the hook checks cancellation, and rendering also checks the current driver ID. A trip must match the driver's order and assignment IDs before the map can display it.

**Evidence.** In frontend/scripts/selection-regression.mjs we deliberately held Anna's trip response, selected Ben from the map and released the delayed response. Ben's registration and idle state stayed visible and Anna's destination was absent. This passed at 320, 390, 768 and 1440 px. The test reproduces a timing risk in a controlled browser fixture.

## Stage 6A Part 8 | Access expires while a fleet refresh is in flight

**Problem.** Driver details and fleet positions refresh independently. The detail loop used to stop on a denial while the overview could continue showing driver locations. Clearing the screen alone would still let an older successful fleet response repopulate it.

**Fix.** Route any admin 401 or 403 through one handler. Abort the pending fleet fetch and clear the snapshot so the selected driver and route disappear. Check cancellation before starting another scheduled read and after awaiting the response. Keep temporary failures retryable. The services still authorize every request.

**Evidence.** Chrome held a snapshot while a driver read returned 401 on mobile and a trip read returned 403 on desktop. After releasing the snapshot, the dashboard stayed empty for longer than a polling interval with no new reads. A separate 503 in the same sequence recovered automatically. These were controlled browser tests.

## Before Stage 9 Part 9 | Five assignments, no orange cars

**Symptom.** An admin saw five assignments before making a booking. All five drivers had stale GPS. The map replaced activity colours with grey, hiding the distinction between an assigned driver and a roaming driver with an old fix.

**Investigation.** We matched Fleet claims to Order records, processed event IDs, Fleet outbox payloads, Tracking milestones and the simulation checkpoint. Two orders were missing. Three older orders said ASSIGNED but lacked both IDs. Their assignment events were already marked processed, so replay alone would do nothing. The local worker had no active journeys and one unmatched claim marked finished. These facts establish inconsistent state, without proving how the historical records were lost.

**Trade-off.** Releasing every stale driver risks double assignment during an ordinary GPS outage. Instead, the repair tool checks independent evidence and requires explicit IDs. The recurring worker checks two scans and validates the current assignment and pickup phase before resuming. A Kafka acknowledgement proves publication, not acceptance by Tracking. Partial timing data stays out of training samples.

**Evidence.** Three order links restored, two claims released, no repeat repair candidates. Tests cover both legs, missing evidence, repeated scans, cancellation, stale marker colours and disabled Follow. The live service restart and final delivery outcomes remain separate verification steps.
