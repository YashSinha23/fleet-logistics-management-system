package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents.OrderCreated;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OrderCreatedHandler {

    private final OrderAssignmentRequestRepository requests;
    private final AssignmentService assignments;

    OrderCreatedHandler(OrderAssignmentRequestRepository requests, AssignmentService assignments) {
        this.requests = requests;
        this.assignments = assignments;
    }

    @Transactional
    public void handle(OrderCreated event, String payload) {
        if (!requests.insert(event.orderId(), event.eventId(), payload)) {
            return;
        }

        assignments.assignDriver(
                        event.orderId(),
                        event.pickup().latitude().doubleValue(),
                        event.pickup().longitude().doubleValue())
                .ifPresent(assignment -> requests.recordAssignment(event.orderId(), assignment.id()));
    }
}
