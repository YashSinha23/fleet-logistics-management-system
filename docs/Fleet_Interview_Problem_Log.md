# Fleet interview problem log

Ask the project owner before adding another case. Propose the symptom, the engineering lesson and the evidence first. Only record approved cases. Distinguish local tests from customer incidents.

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
