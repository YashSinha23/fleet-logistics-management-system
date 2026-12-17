package com.logisticfleet.fleetassignmentservice.assignment;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"fleet-demo", "test"})
@RequestMapping("/api/v1/fleet/assignments")
public class AssignmentController {

    private final AssignmentService assignmentService;

    public AssignmentController(
            AssignmentService assignmentService
    ) {
        this.assignmentService = assignmentService;
    }

    @PostMapping
    public AssignmentResponse assignDriver(
            @Valid @RequestBody AssignmentRequest request
    ) {

        return assignmentService.assignDriver(
                        request.orderId(),
                        request.pickupLatitude().doubleValue(),
                        request.pickupLongitude().doubleValue()
                )
                .map(AssignmentResponse::assigned)
                .orElseGet(() ->
                        AssignmentResponse.noDriverAvailable(
                                request.orderId()
                        )
                );
    }
}