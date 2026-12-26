package com.logisticfleet.simulationservice;

import jakarta.annotation.PostConstruct;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.logisticfleet.events.FleetEvents.*;

@Component
@EnableScheduling
@Profile("trip-workers")
class TripWorker {
    private static final Logger log = LoggerFactory.getLogger(TripWorker.class);
    private final SimulationRules rules;
    private final TripMap map;
    private final FleetCatalog catalog;
    private final OsrmClient roads;
    private final JsonMapper json;
    private final KafkaTemplate<String, String> kafka;
    private final Map<UUID, Point> positions = new HashMap<>();
    private final Map<UUID, Trip> trips = new HashMap<>();
    private final Set<UUID> finished = new HashSet<>();
    private long nextHeartbeat;

    TripWorker(TripMap map, FleetCatalog catalog, OsrmClient roads, JsonMapper json,
               KafkaTemplate<String, String> kafka, SimulationRules rules) {
        this.rules = rules;
        this.map = map;
        this.catalog = catalog;
        this.roads = roads;
        this.json = json;
        this.kafka = kafka;
    }

    @PostConstruct
    void initialize() {
        for (var driver : catalog.drivers().values()) {
            try {
                positions.put(driver.driverId(), roads.snap(driver.location()).location());
            } catch (org.springframework.web.server.ResponseStatusException ex) {
                if (ex.getStatusCode().value() != 422) throw ex;
                log.warn("Skipping unsnappable simulated driver {}", driver.driverId());
            }
        }
        if (positions.isEmpty()) throw new IllegalStateException("No road positions available");
        nextHeartbeat = System.nanoTime();
    }

    @KafkaListener(topics = FLEET_TOPIC, groupId = "simulation-trips-v1")
    public synchronized void assign(ConsumerRecord<String, String> record) {
        var e = json.readValue(record.value(), DriverAssigned.class);
        if (!DRIVER_ASSIGNED.equals(e.eventType()) || e.schemaVersion() != V1 || e.eventId() == null
                || e.orderId() == null || !e.orderId().toString().equals(record.key()) || e.driverId() == null
                || e.assignmentId() == null || e.occurredAt() == null)
            throw new IllegalArgumentException("Invalid DriverAssigned");
        Trip existing = trips.get(e.driverId());
        if (finished.contains(e.assignmentId())
                || (existing != null && existing.event.assignmentId().equals(e.assignmentId()))) return;
        if (!e.assignmentId().equals(catalog.activeAssignments().get(e.driverId()))) return;
        if (!positions.containsKey(e.driverId())) throw new IllegalArgumentException("Unknown simulated driver");
        var route = roads.route(point(e.driverStart()), point(e.pickup()), point(e.delivery()));
        if (existing != null) map.remove(existing.event.orderId(), false);
        trips.put(e.driverId(), new Trip(e, route, rules));
        map.observe(e.orderId(), route, route.driverStart().location(), 0, Instant.now());
        log.info("Started simulated assignment {} for order {}", e.assignmentId(), e.orderId());
    }

    private static Point point(Coordinates c) {
        return new Point(c.latitude().doubleValue(), c.longitude().doubleValue());
    }

    @Scheduled(fixedRateString = "${simulation.tick-seconds}", timeUnit = TimeUnit.SECONDS)
    public synchronized void tick() {
        var active = catalog.activeAssignments();
        long now = System.nanoTime();
        var iterator = trips.values().iterator();
        while (iterator.hasNext()) {
            Trip trip = iterator.next();
            UUID driver = trip.event.driverId();
            if (!trip.event.assignmentId().equals(active.get(driver))) {
                map.remove(trip.event.orderId(), false);
                iterator.remove();
                continue;
            }
            try {
                if (advance(trip, now)) {
                    map.remove(trip.event.orderId(), true);
                    finished.add(trip.event.assignmentId());
                    iterator.remove();
                }
            } catch (RuntimeException ex) {
                log.warn("Retrying simulated assignment {} on next tick", trip.event.assignmentId(), ex);
            }
        }
        if (now - nextHeartbeat >= 0) {
            var sends = positions.entrySet().stream().filter(row -> !active.containsKey(row.getKey()))
                    .map(row -> report(row.getKey(), row.getValue())).toArray(java.util.concurrent.CompletableFuture[]::new);
            java.util.concurrent.CompletableFuture.allOf(sends).orTimeout(10, TimeUnit.SECONDS).join();
            nextHeartbeat = now + TimeUnit.SECONDS.toNanos(rules.idleHeartbeatSeconds());
        }
    }

    private boolean advance(Trip trip, long now) {
        var e = trip.event;
        double elapsed = rules.deliverySeconds(now - trip.started);
        RoadPath road = trip.pickedUp ? trip.delivery : trip.pickup;
        Point position = road.at(elapsed);
        positions.put(e.driverId(), position);
        report(e.driverId(), position).orTimeout(10, TimeUnit.SECONDS).join();
        map.observe(e.orderId(), trip.plan, position, (trip.pickedUp ? 1 : 0) + road.fraction(elapsed), Instant.now());
        if (!road.arrived(elapsed)) return false;

        Instant reached = Instant.now();
        BigDecimal lat = BigDecimal.valueOf(position.latitude()), lon = BigDecimal.valueOf(position.longitude());
        Object arrival = trip.pickedUp
                ? new DeliveryReached(trip.deliveryId, DELIVERY_REACHED, V1, reached, e.orderId(),
                        e.assignmentId(), e.driverId(), reached, lat, lon,
                        trip.timing.measurements(trip.tripId, trip.plan, rules.deliverySeconds(now - trip.departure)))
                : new PickupReached(trip.pickupId, PICKUP_REACHED, V1, reached, e.orderId(),
                        e.assignmentId(), e.driverId(), reached, lat, lon);
        kafka.send(SIMULATION_TOPIC, e.orderId().toString(), json.writeValueAsString(arrival))
                .orTimeout(10, TimeUnit.SECONDS).join();
        log.info("Reported {} for order {}", trip.pickedUp ? DELIVERY_REACHED : PICKUP_REACHED, e.orderId());
        if (trip.pickedUp) return true;
        trip.pickedUp = true;
        trip.started = now + rules.realWaitNanos(trip.timing.waitSeconds());
        return false;
    }

    private java.util.concurrent.CompletableFuture<?> report(UUID driver, Point point) {
        Instant now = Instant.now();
        var report = new DriverLocationReported(UUID.randomUUID(), DRIVER_LOCATION_REPORTED, V1, now, driver,
                BigDecimal.valueOf(point.latitude()), BigDecimal.valueOf(point.longitude()), now);
        return kafka.send(SIMULATION_TOPIC, driver.toString(), json.writeValueAsString(report));
    }

    private static final class Trip {
        final DriverAssigned event;
        final RoadPath pickup, delivery;
        final UUID pickupId = UUID.randomUUID(), deliveryId = UUID.randomUUID();
        final UUID tripId = UUID.randomUUID();
        final OsrmClient.Plan plan;
        final TripTiming timing;
        final long departure = System.nanoTime();
        long started = departure;
        boolean pickedUp;

        Trip(DriverAssigned event, OsrmClient.Plan route, SimulationRules rules) {
            this.event = event;
            plan = route;
            timing = TripTiming.forAssignment(event.assignmentId(), route, rules);
            pickup = new RoadPath(route.toPickup(), timing.pickupDelaySeconds());
            delivery = new RoadPath(route.toDelivery(), timing.deliveryDelaySeconds());
        }
    }
}
