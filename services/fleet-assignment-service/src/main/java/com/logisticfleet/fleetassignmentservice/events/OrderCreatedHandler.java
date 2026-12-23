package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.events.FleetEvents.OrderCreated;
import com.logisticfleet.fleetassignmentservice.assignment.Assignment;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentRepository;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.UUID;

@Service
class OrderCreatedHandler {

    private final OrderAssignmentRequestRepository requests;
    private final AssignmentService assignments;
    private final AssignmentRepository assignmentRepository;
    private final FleetOutboxRepository outbox;
    private final JsonMapper json;

    OrderCreatedHandler(
            OrderAssignmentRequestRepository requests, AssignmentService assignments,
            AssignmentRepository assignmentRepository, FleetOutboxRepository outbox, JsonMapper json
    ) {
        this.requests = requests;
        this.assignments = assignments;
        this.assignmentRepository = assignmentRepository;
        this.outbox = outbox;
        this.json = json;
    }

    @Transactional
    public void handle(OrderCreated event, String payload) {
        assignmentRepository.lockOrder(event.orderId());
        if (assignmentRepository.isCancelled(event.orderId())
                || !requests.insert(event.orderId(), event.eventId(), payload)) {
            return;
        }

        attemptAssignment(event);
    }

    @Transactional
    public void retryPending(UUID orderId) {
        assignmentRepository.lockOrder(orderId);
        if (!assignmentRepository.isCancelled(orderId)) {
            requests.findDuePayload(orderId)
                    .map(payload -> json.readValue(payload, OrderCreated.class))
                    .ifPresent(this::attemptAssignment);
        }
    }

    private void attemptAssignment(OrderCreated event) {
        assignments.assignDriver(
                        event.orderId(),
                        event.pickup().latitude().doubleValue(),
                        event.pickup().longitude().doubleValue())
                .ifPresentOrElse(assignment -> recordAssignment(event, assignment),
                        () -> requests.defer(event.orderId()));
    }

    private void recordAssignment(OrderCreated order, Assignment assignment) {
        requests.recordAssignment(order.orderId(), assignment.id());
        var event = new FleetEvents.DriverAssigned(
                UUID.randomUUID(), FleetEvents.DRIVER_ASSIGNED, FleetEvents.V1,
                assignment.assignedAt().toInstant(), order.orderId(), assignment.id(), assignment.driverId(),
                new FleetEvents.Coordinates(
                        BigDecimal.valueOf(assignment.driverStartLatitude()),
                        BigDecimal.valueOf(assignment.driverStartLongitude())),
                order.pickup(), order.delivery(),
                BigDecimal.valueOf(assignment.distanceKm()).movePointRight(3));

        outbox.append(event.eventId(), order.orderId(), assignment.id(), FleetEvents.FLEET_TOPIC,
                json.writeValueAsString(event));
    }
}
