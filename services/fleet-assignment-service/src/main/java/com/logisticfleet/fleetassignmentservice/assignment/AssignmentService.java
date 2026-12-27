package com.logisticfleet.fleetassignmentservice.assignment;

import com.logisticfleet.fleetassignmentservice.driver.DriverRankingService;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Service
public class AssignmentService {

    private final AssignmentRepository assignments;
    private final DriverRankingService ranking;
    private final DriverStateRepository driverState;

    public AssignmentService(
            AssignmentRepository assignments,
            DriverRankingService ranking,
            DriverStateRepository driverState
    ) {
        this.assignments = assignments;
        this.ranking = ranking;
        this.driverState = driverState;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<Assignment> assignDriver(
            UUID orderId,
            double pickupLatitude,
            double pickupLongitude
    ) {
        assignments.lockOrder(orderId);
        if (assignments.isCancelled(orderId) || assignments.isSearching(orderId)) {
            return Optional.empty();
        }

        var existing = assignments.findActiveByOrderId(orderId);

        if (existing.isPresent()) {
            return existing;
        }

        var candidates = ranking.rankDrivers(
                pickupLatitude,
                pickupLongitude,
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        for (var candidate : candidates) {

            var locked = assignments.lockAvailableDriver(
                    candidate.driverId()
            );

            if (locked.isEmpty()) {
                continue;
            }

            var driver = locked.get();

            var distance = ranking.eligibleDistance(
                    pickupLatitude,
                    pickupLongitude,
                    driver.latitude(),
                    driver.longitude(),
                    driver.recordedAt(),
                    OffsetDateTime.now(ZoneOffset.UTC)
            );

            if (distance.isEmpty()) {
                continue;
            }

            Assignment assignment = assignments.create(
                    orderId,
                    driver,
                    distance.getAsDouble()
            );

            driverState.setAvailable(driver.driverId(), false);

            return Optional.of(assignment);
        }

        return Optional.empty();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelOrder(UUID orderId, UUID eventId, OffsetDateTime cancelledAt) {
        assignments.lockOrder(orderId);
        if (assignments.recordCancellation(orderId, eventId, cancelledAt)) {
            assignments.releaseActiveDriver(orderId)
                    .ifPresent(driverId -> driverState.setAvailable(driverId, true));
        }
    }
}
