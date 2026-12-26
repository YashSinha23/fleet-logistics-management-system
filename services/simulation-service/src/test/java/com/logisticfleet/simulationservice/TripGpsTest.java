package com.logisticfleet.simulationservice;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.logisticfleet.events.FleetEvents.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TripGpsTest {
    @Test
    @SuppressWarnings("unchecked")
    void assignedOfflineHidesRouteAndQueuesBothArrivalsUntilFirstFreshReport() {
        var driver = UUID.randomUUID();
        var order = UUID.randomUUID();
        var assignment = UUID.randomUUID();
        var json = JsonMapper.builder().build();
        var map = new TripMap();
        var roaming = mock(RoamingFleet.class);
        var roads = mock(OsrmClient.class);
        var catalog = mock(FleetCatalog.class);
        var gps = mock(GpsOutages.class);
        var reports = mock(DriverReports.class);
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        var rules = new SimulationRules(5, 30, 10, 0, 0, 0, 0, 0);
        var worker = new TripWorker(map, catalog, roads, json, kafka, rules, roaming, reports, gps);
        Point a = new Point(40.75, -73.98), b = new Point(40.751, -73.98), c = new Point(40.752, -73.98);
        var event = new DriverAssigned(UUID.randomUUID(), DRIVER_ASSIGNED, V1, Instant.now(), order,
                assignment, driver, coordinates(a), coordinates(b), coordinates(c), BigDecimal.TEN);
        when(catalog.activeAssignments()).thenReturn(Map.of(driver, assignment));
        when(roaming.claim(driver)).thenReturn(a);
        // Tiny positive durations let both physical legs finish without sleeping.
        when(roads.route(a, b, c)).thenReturn(new OsrmClient.Plan(new OsrmClient.Snap(a, 0),
                new OsrmClient.Snap(b, 0), new OsrmClient.Snap(c, 0),
                new OsrmClient.Leg(100, 1e-9, List.of(a,b)), new OsrmClient.Leg(100, 1e-9, List.of(b,c))));
        worker.assign(new ConsumerRecord<>(FLEET_TOPIC, 0, 1L, order.toString(), json.writeValueAsString(event)));
        assertNull(map.find(order));
        worker.tick();
        worker.tick();
        worker.tick();
        assertNull(map.find(order));
        verifyNoInteractions(kafka, reports);
        verify(roaming, never()).release(any(), any(), anyBoolean());

        Instant reconnect = Instant.now();
        when(gps.online(driver)).thenReturn(true);
        doReturn(CompletableFuture.completedFuture(null)).when(reports).send(eq(driver), eq(c), any());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        worker.tick();
        worker.tick();
        var payload = ArgumentCaptor.forClass(String.class);
        verify(kafka, times(2)).send(eq(SIMULATION_TOPIC), eq(order.toString()), payload.capture());
        var pickup = json.readValue(payload.getAllValues().getFirst(), PickupReached.class);
        var delivery = json.readValue(payload.getAllValues().getLast(), DeliveryReached.class);
        assertEquals(PICKUP_REACHED, pickup.eventType());
        assertEquals(DELIVERY_REACHED, delivery.eventType());
        assertFalse(delivery.reachedAt().isAfter(reconnect));
        assertEquals(c, map.find(order).position());
        assertEquals(2, map.find(order).progress());
        verify(roaming).release(driver, c, true);
    }

    private Coordinates coordinates(Point p) {
        return new Coordinates(BigDecimal.valueOf(p.latitude()), BigDecimal.valueOf(p.longitude()));
    }
}
