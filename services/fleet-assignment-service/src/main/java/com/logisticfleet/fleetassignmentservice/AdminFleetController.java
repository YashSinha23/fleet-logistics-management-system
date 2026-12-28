package com.logisticfleet.fleetassignmentservice;

import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/fleet")
class AdminFleetController {

    private final FleetSnapshotReader snapshots;
    private final AdminTripReader trips;

    AdminFleetController(FleetSnapshotReader snapshots, AdminTripReader trips) {
        this.trips = trips;
        this.snapshots = snapshots;
    }

    @GetMapping
    ResponseEntity<FleetSnapshotReader.Snapshot> snapshot() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(snapshots.read());
    }

    @GetMapping("/drivers/{id}")
    ResponseEntity<FleetSnapshotReader.Details> driver(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(snapshots.details(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @GetMapping("/drivers/{id}/trip")
    ResponseEntity<AdminTripReader.Trip> trip(@PathVariable UUID id,
            @RequestHeader("Authorization") String authorization) {
        var trip = trips.read(id, authorization);
        if (trip == null) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(trip);
    }

    @GetMapping("/access")
    ResponseEntity<Map<String, Boolean>> access() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("allowed", true));
    }
}
