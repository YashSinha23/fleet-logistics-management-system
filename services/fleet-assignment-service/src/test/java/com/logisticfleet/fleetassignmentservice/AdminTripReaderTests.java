package com.logisticfleet.fleetassignmentservice;

import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader;
import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader.Assignment;
import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader.Details;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminTripReaderTests {
    private final UUID driver = UUID.randomUUID();
    private final FleetSnapshotReader fleet = mock(FleetSnapshotReader.class);
    private HttpServer orders;
    private AdminTripReader reader;

    @BeforeEach
    void start() throws IOException {
        orders = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        orders.start();
        String url = "http://127.0.0.1:" + orders.getAddress().getPort();
        reader = new AdminTripReader(fleet, url, url, "test-key");
    }

    @AfterEach
    void stop() {
        orders.stop(0);
    }

    private void respond(int status) {
        orders.createContext("/internal/v1/admin/assignments/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(status, -1);
            }
        });
    }

    private Optional<Details> assigned() {
        var work = new Assignment(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), null);
        return Optional.of(new Details(Instant.now(), null, null, false, null, work));
    }

    @Test
    void reassignmentDuringLookupDiscardsOldResponse() {
        respond(204);
        when(fleet.details(driver)).thenReturn(assigned()).thenReturn(assigned());
        var error = assertThrows(ResponseStatusException.class, () -> reader.read(driver, "Bearer test"));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void orderProjectionCanLagTheFleetClaim() {
        respond(204);
        when(fleet.details(driver)).thenReturn(assigned());
        var trip = reader.read(driver, "Bearer test");
        assertEquals(AdminTripReader.RouteStatus.PENDING, trip.routeStatus());
        assertNull(trip.stops());
        assertNull(trip.route());
    }

    @Test
    void failedOrderReadIsNotAnIdleDriver() {
        respond(500);
        when(fleet.details(driver)).thenReturn(assigned());
        var error = assertThrows(ResponseStatusException.class, () -> reader.read(driver, "Bearer test"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }
}
