package com.logisticfleet.fleetassignmentservice;

import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/fleet")
class AdminFleetController {

    private final FleetSnapshotReader snapshots;

    AdminFleetController(FleetSnapshotReader snapshots) {
        this.snapshots = snapshots;
    }

    @GetMapping
    ResponseEntity<FleetSnapshotReader.Snapshot> snapshot() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(snapshots.read());
    }

    @GetMapping("/access")
    ResponseEntity<Map<String, Boolean>> access() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("allowed", true));
    }
}
