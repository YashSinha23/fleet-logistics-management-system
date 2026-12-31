package com.logisticfleet.trackingservice;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Profile("trip-workers")
class SimulationReceipts {
    private final JdbcClient db;
    private final ArrivalValidator validator;

    SimulationReceipts(JdbcClient db, ArrivalValidator validator) {
        this.validator = validator;
        this.db = db;
    }

    @GetMapping("/internal/v1/simulation-receipts/{assignmentId}/recovery")
    ArrivalValidator.Recovery recovery(@PathVariable UUID assignmentId) {
        var milestones = db.sql("SELECT milestone FROM trip_milestones WHERE assignment_id = ?")
                .param(assignmentId).query(String.class).list();
        if (milestones.contains("DeliveryReached")) return null;
        return validator.recovery(assignmentId, milestones.contains("PickupReached"));
    }

    @GetMapping("/internal/v1/simulation-receipts/{assignmentId}")
    List<UUID> accepted(@PathVariable UUID assignmentId) {
        return db.sql("SELECT event_id FROM trip_milestones WHERE assignment_id = ?")
                .param(assignmentId).query(UUID.class).list();
    }
}
