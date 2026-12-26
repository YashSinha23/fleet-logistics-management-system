package com.logisticfleet.simulationservice;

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
    private final RoamingFleet roaming;
    private final DriverReports reports;
    private final GpsOutages gps;
    private final Map<UUID, Trip> trips = new HashMap<>();
    private final Set<UUID> finished = new HashSet<>();

    TripWorker(TripMap map, FleetCatalog catalog, OsrmClient roads, JsonMapper json,
               KafkaTemplate<String, String> kafka, SimulationRules rules, RoamingFleet roaming,
               DriverReports reports, GpsOutages gps) {
        this.gps = gps;
        this.roaming = roaming;
        this.reports = reports;
        this.rules = rules;
        this.map = map;
        this.catalog = catalog;
        this.roads = roads;
        this.json = json;
        this.kafka = kafka;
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
        Point start = roaming.claim(e.driverId());
        if (existing != null) {
            start = existing.last;
            trips.remove(e.driverId());
            map.remove(existing.event.orderId(), false);
        }
        OsrmClient.Plan route;
        try {
            route = roads.route(start, point(e.pickup()), point(e.delivery()));
            trips.put(e.driverId(), new Trip(e, route, rules));
        } catch (RuntimeException failure) {
            roaming.release(e.driverId(), start, false);
            throw failure;
        }
        // The map receives its first point only after a successful GPS publication.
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
                roaming.release(driver, trip.last, false);
                iterator.remove();
                continue;
            }
            try {
                if (advance(trip, now)) {
                    map.remove(trip.event.orderId(), true);
                    finished.add(trip.event.assignmentId());
                    roaming.release(driver, trip.last, true);
                    iterator.remove();
                }
            } catch (RuntimeException ex) {
                log.warn("Retrying simulated assignment {} on next tick", trip.event.assignmentId(), ex);
            }
        }
    }

    private boolean advance(Trip trip, long now) {
        var e = trip.event;
        if (!trip.delivered) move(trip, now);
        if (!gps.online(e.driverId())) return false;

        Instant recorded = Instant.now();
        reports.send(e.driverId(), trip.last, recorded).orTimeout(10, TimeUnit.SECONDS).join();
        map.observe(e.orderId(), trip.plan, trip.last, trip.progress, recorded);
        // Only two milestones can accumulate. Preserve physical arrival times and stable
        // event IDs across an outage or a broker retry. Never replay stale GPS points.
        while (!trip.pending.isEmpty()) {
            Object arrival = trip.pending.getFirst();
            kafka.send(SIMULATION_TOPIC, e.orderId().toString(), json.writeValueAsString(arrival))
                    .orTimeout(10, TimeUnit.SECONDS).join();
            trip.pending.removeFirst();
            log.info("Reported {} for order {}", arrival instanceof PickupReached ? PICKUP_REACHED : DELIVERY_REACHED,
                    e.orderId());
        }
        return trip.delivered;
    }

    private void move(Trip trip, long now) {
        var e = trip.event;
        double elapsed = rules.deliverySeconds(now - trip.started);
        RoadPath road = trip.pickedUp ? trip.delivery : trip.pickup;
        Point position = road.at(elapsed);
        trip.last = position;
        trip.progress = (trip.pickedUp ? 1 : 0) + road.fraction(elapsed);
        if (!road.arrived(elapsed)) return;

        Instant reached = Instant.now();
        BigDecimal lat = BigDecimal.valueOf(position.latitude()), lon = BigDecimal.valueOf(position.longitude());
        Object arrival = trip.pickedUp
                ? new DeliveryReached(trip.deliveryId, DELIVERY_REACHED, V1, reached, e.orderId(),
                        e.assignmentId(), e.driverId(), reached, lat, lon,
                        trip.timing.measurements(trip.tripId, trip.plan, rules.deliverySeconds(now - trip.departure)))
                : new PickupReached(trip.pickupId, PICKUP_REACHED, V1, reached, e.orderId(),
                        e.assignmentId(), e.driverId(), reached, lat, lon);
        trip.pending.addLast(arrival);
        if (trip.pickedUp) {
            trip.delivered = true;
        } else {
            trip.pickedUp = true;
            trip.started = now + rules.realWaitNanos(trip.timing.waitSeconds());
        }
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
        Point last;
        final Deque<Object> pending = new ArrayDeque<>(2);
        double progress;
        boolean pickedUp, delivered;

        Trip(DriverAssigned event, OsrmClient.Plan route, SimulationRules rules) {
            this.event = event;
            plan = route;
            last = route.driverStart().location();
            timing = TripTiming.forAssignment(event.assignmentId(), route, rules);
            pickup = new RoadPath(route.toPickup(), timing.pickupDelaySeconds());
            delivery = new RoadPath(route.toDelivery(), timing.deliveryDelaySeconds());
        }
    }
}
