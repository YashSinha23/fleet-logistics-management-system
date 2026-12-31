package com.logisticfleet.simulationservice;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.Set;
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
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @SuppressWarnings("unchecked")
    void lostCheckpointRecoversOnlyVerifiedActiveLegOnce(boolean pickedUp) throws Exception {
        var json = JsonMapper.builder().build();
        store = new SimulationStore(json, directory.toString());
        var catalog = mock(FleetCatalog.class);
        var roads = mock(OsrmClient.class);
        var roaming = mock(RoamingFleet.class);
        var receipts = mock(TrackingReceipts.class);
        var rules = new SimulationRules(5, 30, 1, 0, 0, 0, 0, 0);
        var worker = new TripWorker(new TripMap(), catalog, roads, json, mock(KafkaTemplate.class),
                rules, roaming, mock(DriverReports.class), mock(GpsOutages.class), store, receipts);
        var driver = UUID.randomUUID();
        var assignment = UUID.randomUUID();
        var order = UUID.randomUUID();
        Point a = new Point(40.75, -73.98), b = new Point(40.76, -73.98), c = new Point(40.77, -73.98);
        when(catalog.activeAssignments()).thenReturn(Map.of(driver, assignment));
        when(catalog.currentDrivers()).thenReturn(Map.of(driver, new FleetCatalog.Driver(driver, a, false, false)));
        if (pickedUp) store.save("trips-v1.json", new TripWorker.State(List.of(), Set.of(assignment), Map.of()));
        worker.restore();
        worker.recoverMissing();
        verify(receipts, never()).recovery(assignment);
        worker.recoverMissing();
        verify(roaming, never()).claim(driver);
        when(receipts.recovery(assignment)).thenReturn(new TrackingReceipts.Recovery(
                assignment, order, driver, Instant.now(), 40.76, -73.98, 40.77, -73.98, pickedUp));
        var via = pickedUp ? a : b;
        when(roads.route(a, via, c)).thenReturn(new OsrmClient.Plan(new OsrmClient.Snap(a, 0),
                new OsrmClient.Snap(via, 0), new OsrmClient.Snap(c, 0),
                new OsrmClient.Leg(100, 100, List.of(a,via)), new OsrmClient.Leg(100, 100, List.of(via,c))));
        worker.recoverMissing();
        worker.recoverMissing();
        verify(roaming).claim(driver);
        var saved = store.read("trips-v1.json", TripWorker.State.class);
        assertEquals(1, saved.trips().size());
        var journey = saved.trips().getFirst();
        assertEquals(order, journey.event().orderId());
        assertEquals(pickedUp, journey.pickedUp());
        assertNull(journey.tripId());
        when(catalog.activeAssignments()).thenReturn(Map.of());
        worker.tick();
        verify(roaming).release(driver, a, false);
    }

    @TempDir Path directory;
    private SimulationStore store;

    @org.junit.jupiter.api.AfterEach
    void close() throws Exception {
        if (store != null) store.close();
    }

    @Test
    @SuppressWarnings("unchecked")
    void assignedOfflineHidesRouteAndQueuesBothArrivalsUntilFirstFreshReport() throws Exception {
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
        store = new SimulationStore(json, directory.toString());
        var receipts = mock(TrackingReceipts.class);
        var worker = new TripWorker(map, catalog, roads, json, kafka, rules, roaming, reports, gps,
                store, receipts);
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

        var saved = store.read("trips-v1.json", TripWorker.State.class);
        var queued = saved.trips().getFirst();
        assertEquals(2, queued.pending().size());
        store.close();
        store = new SimulationStore(json, directory.toString());
        map = new TripMap();
        worker = new TripWorker(map, catalog, roads, json, kafka, rules, roaming, reports, gps, store, receipts);
        worker.restore();
        worker.tick();
        assertNull(map.find(order));
        verifyNoInteractions(kafka, reports);
        Instant reconnect = Instant.now();
        when(gps.online(driver)).thenReturn(true);
        doReturn(CompletableFuture.completedFuture(null)).when(reports).send(eq(driver), eq(c), any());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        worker.tick();
        worker.tick();
        var payload = ArgumentCaptor.forClass(String.class);
        verify(kafka, times(2)).send(eq(SIMULATION_TOPIC), eq(order.toString()), payload.capture());
        assertEquals(queued.pending(), payload.getAllValues());
        var pickup = json.readValue(payload.getAllValues().getFirst(), PickupReached.class);
        var delivery = json.readValue(payload.getAllValues().getLast(), DeliveryReached.class);
        assertEquals(PICKUP_REACHED, pickup.eventType());
        assertEquals(DELIVERY_REACHED, delivery.eventType());
        assertFalse(delivery.reachedAt().isAfter(reconnect));
        assertEquals(c, map.find(order).position());
        assertEquals(2, map.find(order).progress());
        assertNull(worker.activeMap(driver, assignment, order));
        verify(roaming).release(driver, c, true);

        // Reopen the pre-acknowledgement checkpoint. Tracking already accepted pickup.
        store.save("trips-v1.json", saved);
        when(receipts.accepted(assignment)).thenReturn(Set.of(pickup.eventId()));
        var retry = new TripWorker(new TripMap(), catalog, roads, json, kafka, rules, roaming, reports, gps,
                store, receipts);
        retry.restore();
        retry.tick();
        verify(kafka, times(2)).send(SIMULATION_TOPIC, order.toString(), queued.pending().getLast());
        verify(kafka).send(SIMULATION_TOPIC, order.toString(), queued.pending().getFirst());

        // Fleet has released this driver. Do not revive the obsolete assignment.
        store.save("trips-v1.json", saved);
        when(catalog.activeAssignments()).thenReturn(Map.of());
        var stale = new TripWorker(new TripMap(), catalog, roads, json, kafka, rules, roaming, reports, gps,
                store, receipts);
        stale.restore();
        stale.tick();
        assertTrue(store.read("trips-v1.json", TripWorker.State.class).trips().isEmpty());
        verify(kafka, times(3)).send(anyString(), anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void midLegRestartPreservesTheLastVisibleFixAndAdvancesFromPrivateProgress() throws Exception {
        var json = JsonMapper.builder().build();
        store = new SimulationStore(json, directory.toString());
        var catalog = mock(FleetCatalog.class);
        var roads = mock(OsrmClient.class);
        var roaming = mock(RoamingFleet.class);
        var reports = mock(DriverReports.class);
        var gps = mock(GpsOutages.class);
        var receipts = mock(TrackingReceipts.class);
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        var rules = new SimulationRules(5, 30, 1, 0, 0, 0, 0, 0);
        var order = UUID.randomUUID();
        var driver = UUID.randomUUID();
        var assignment = UUID.randomUUID();
        when(catalog.activeAssignments()).thenReturn(Map.of(driver, assignment));
        Point a = new Point(40.75, -73.98), b = new Point(40.76, -73.98), c = new Point(40.77, -73.98);
        var event = new DriverAssigned(UUID.randomUUID(), DRIVER_ASSIGNED, V1, Instant.now(), order,
                assignment, driver, coordinates(a), coordinates(b), coordinates(c), BigDecimal.TEN);
        var plan = new OsrmClient.Plan(new OsrmClient.Snap(a, 0), new OsrmClient.Snap(b, 0),
                new OsrmClient.Snap(c, 0), new OsrmClient.Leg(1000, 100, List.of(a,b)),
                new OsrmClient.Leg(1000, 100, List.of(b,c)));
        var visible = new TripMap.Snapshot(List.of(a,b), List.of(b,c), 2000, b, 1, Instant.now());
        var journey = new TripWorker.Journey(event, plan, new TripTiming(0,0,0),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), new Point(40.765, -73.98),
                1.5, true, false, 150, 50, List.of(), visible);
        store.save("trips-v1.json", new TripWorker.State(List.of(journey), Set.of(), Map.of()));
        var map = new TripMap();
        var worker = new TripWorker(map, catalog, roads, json, kafka, rules, roaming, reports, gps, store, receipts);
        worker.restore();
        worker.assign(new ConsumerRecord<>(FLEET_TOPIC, 0, 1L, order.toString(), json.writeValueAsString(event)));
        worker.tick();
        assertEquals(visible, map.find(order));
        assertEquals(visible, worker.activeMap(driver, assignment, order));
        assertNull(worker.activeMap(driver, UUID.randomUUID(), order));
        assertNull(worker.activeMap(driver, assignment, UUID.randomUUID()));
        assertNull(worker.activeMap(UUID.randomUUID(), assignment, order));
        when(gps.online(driver)).thenReturn(true);
        doReturn(CompletableFuture.completedFuture(null)).when(reports).send(eq(driver), any(), any());
        worker.tick();
        assertTrue(map.find(order).progress() >= 1.5);
        assertTrue(map.find(order).position().latitude() >= 40.765);
        verifyNoInteractions(roads, kafka);
        verify(roaming).claim(driver);
    }

    private Coordinates coordinates(Point p) {
        return new Coordinates(BigDecimal.valueOf(p.latitude()), BigDecimal.valueOf(p.longitude()));
    }
}
