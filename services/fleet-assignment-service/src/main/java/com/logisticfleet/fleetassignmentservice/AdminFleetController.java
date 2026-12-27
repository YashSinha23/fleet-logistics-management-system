package com.logisticfleet.fleetassignmentservice;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/fleet")
class AdminFleetController {

    @GetMapping("/access")
    ResponseEntity<Map<String, Boolean>> access() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("allowed", true));
    }
}
