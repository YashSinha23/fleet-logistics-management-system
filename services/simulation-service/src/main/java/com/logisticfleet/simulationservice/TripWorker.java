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
    private static final String FILE = "trips-v1.json";
    private final SimulationStore store;
    private final TrackingReceipts receipts;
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
    private final Set<UUID> missingLastScan = new HashSet<>();

    TripWorker(TripMap map, FleetCatalog catalog, OsrmClient roads, JsonMapper json,
               KafkaTemplate<String, String> kafka, SimulationRules rules, RoamingFleet roaming,
               DriverReports reports, GpsOutages gps, SimulationStore store, TrackingReceipts receipts) {
        this.store = store;
        this.receipts = receipts;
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

    record State(List<Journey> trips, Set<UUID> finished, Map<UUID, TripMap.Snapshot> history) {}
    record Journey(DriverAssigned event, OsrmClient.Plan plan, TripTiming timing,
                   UUID pickupId, UUID deliveryId, UUID tripId, Point last, double progress,
                   boolean pickedUp, boolean delivered, double elapsed, double legElapsed,
                   List<String> pending, TripMap.Snapshot visible) {}

    @PostConstruct
    void restore() {
        State saved = store.read(FILE, State.class);
        if (saved != null) {
            var active = catalog.activeAssignments();
            map.restoreHistory(saved.history);
            finished.addAll(saved.finished);
            finished.retainAll(active.values());
            for (Journey row : saved.trips) {
                var event = row.event;
                UUID id = event.assignmentId();
                if (!id.equals(active.get(event.driverId()))) {
                    // A completed claim may have been released between publication and our last save.
                    if (row.delivered && row.visible != null && row.visible.progress() == 2) {
                        map.restore(event.orderId(), row.visible);
                        map.remove(event.orderId(), true);
                    }
                    continue;
                }
                Trip trip = new Trip(row, rules);
                var accepted = receipts.accepted(id);
                trip.pending.removeIf(payload -> accepted.contains(
                        UUID.fromString(json.readTree(payload).path("eventId").asString())));
                roaming.claim(event.driverId());
                map.restore(event.orderId(), row.visible);
                trips.put(event.driverId(), trip);
                log.info("Resumed assignment {} at progress {} with {} accepted milestones",
                        id, trip.progress, accepted.size());
            }
            checkpoint();
        }
        roaming.start();
    }

    private void checkpoint() {
        var journeys = trips.values().stream().map(trip -> new Journey(trip.event, trip.plan, trip.timing,
                trip.pickupId, trip.deliveryId, trip.tripId, trip.last, trip.progress,
                trip.pickedUp, trip.delivered, trip.elapsed, trip.legElapsed,
                List.copyOf(trip.pending), map.find(trip.event.orderId()))).toList();
        store.save(FILE, new State(journeys, Set.copyOf(finished), map.history()));
    }

    // Only published positions are visible. Never fall back to completed map history.
    synchronized TripMap.Snapshot activeMap(UUID driver, UUID assignment, UUID order) {
        Trip trip = trips.get(driver);
        if (trip == null || !assignment.equals(trip.event.assignmentId()) || !order.equals(trip.event.orderId()))
            return null;
        return map.active(order);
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
        start(e, existing, false, null);
    }

    // Kafka may have committed the event before local state was lost. Never infer work from GPS age.
    @Scheduled(fixedDelay = 30000, initialDelay = 10000)
    void recoverMissing() {
        var active = catalog.activeAssignments();
        synchronized (this) {
            missingLastScan.retainAll(active.values());
        }
        active.forEach((driver, assignment) -> {
            synchronized (this) {
                if (trips.containsKey(driver)) {
                    missingLastScan.remove(assignment);
                    return;
                }
                // Give normal Kafka handoff and terminal projections a full scan to arrive.
                if (missingLastScan.add(assignment)) return;
            }
            try {
                var row = receipts.recovery(assignment);
                if (row == null || !driver.equals(row.driverId()) || !assignment.equals(row.assignmentId())) return;
                var location = catalog.currentDrivers().get(driver).location();
                var event = new DriverAssigned(UUID.randomUUID(), DRIVER_ASSIGNED, V1, row.assignedAt(),
                        row.orderId(), assignment, driver, coordinates(location.latitude(), location.longitude()),
                        coordinates(row.pickupLatitude(), row.pickupLongitude()),
                        coordinates(row.deliveryLatitude(), row.deliveryLongitude()), BigDecimal.ZERO);
                synchronized (this) {
                    if (trips.containsKey(driver) || !missingLastScan.contains(assignment)
                            || !assignment.equals(catalog.activeAssignments().get(driver))) return;
                    // A broker acknowledgement alone does not prove Tracking accepted delivery.
                    boolean published = finished.remove(assignment);
                    try {
                        start(event, null, row.pickedUp(), location);
                    } catch (RuntimeException failure) {
                        if (published) finished.add(assignment);
                        throw failure;
                    }
                }
            } catch (RuntimeException ex) {
                log.warn("Recovery deferred for simulated assignment {}: {}", assignment, ex.getMessage());
            }
        });
    }

    private static Coordinates coordinates(double latitude, double longitude) {
        return new Coordinates(BigDecimal.valueOf(latitude), BigDecimal.valueOf(longitude));
    }

    private void start(DriverAssigned e, Trip existing, boolean pickedUp, Point recovered) {
        Point start = roaming.claim(e.driverId());
        if (recovered != null) start = recovered;
        if (existing != null) {
            start = existing.last;
            trips.remove(e.driverId());
            map.remove(existing.event.orderId(), false);
        }
        OsrmClient.Plan route;
        try {
            route = roads.route(start, pickedUp ? start : point(e.pickup()), point(e.delivery()));
            Trip trip = new Trip(e, route, rules, recovered != null);
            if (recovered != null) {
                trip.pickedUp = pickedUp;
                trip.progress = pickedUp ? 1 : 0;
            }
            missingLastScan.remove(e.assignmentId());
            trips.put(e.driverId(), trip);
            // The Kafka listener cannot commit the assignment offset before durable ownership.
            checkpoint();
        } catch (RuntimeException failure) {
            trips.remove(e.driverId());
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
        boolean changed = finished.retainAll(active.values()) || !trips.isEmpty();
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
        if (changed) checkpoint();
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
            // Persist the exact envelope before sending. A crash before removal reuses its ID.
            checkpoint();
            String arrival = trip.pending.getFirst();
            kafka.send(SIMULATION_TOPIC, e.orderId().toString(), arrival)
                    .orTimeout(10, TimeUnit.SECONDS).join();
            trip.pending.removeFirst();
            log.info("Reported {} for order {}", json.readTree(arrival).path("eventType").asString(),
                    e.orderId());
        }
        return trip.delivered;
    }

    private void move(Trip trip, long now) {
        var e = trip.event;
        double elapsed = rules.deliverySeconds(now - trip.started);
        trip.elapsed = rules.deliverySeconds(now - trip.departure);
        trip.legElapsed = elapsed;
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
                        trip.tripId == null ? null : trip.timing.measurements(
                                trip.tripId, trip.plan, rules.deliverySeconds(now - trip.departure)))
                : new PickupReached(trip.pickupId, PICKUP_REACHED, V1, reached, e.orderId(),
                        e.assignmentId(), e.driverId(), reached, lat, lon);
        trip.pending.addLast(json.writeValueAsString(arrival));
        if (trip.pickedUp) {
            trip.delivered = true;
        } else {
            trip.pickedUp = true;
            trip.started = now + rules.realWaitNanos(trip.timing.waitSeconds());
            trip.legElapsed = -trip.timing.waitSeconds();
        }
    }

    private static final class Trip {
        final DriverAssigned event;
        final RoadPath pickup, delivery;
        final UUID pickupId, deliveryId, tripId;
        final OsrmClient.Plan plan;
        final TripTiming timing;
        final long departure;
        long started;
        double elapsed, legElapsed;
        Point last;
        final Deque<String> pending = new ArrayDeque<>(2);
        double progress;
        boolean pickedUp, delivered;

        Trip(Journey row, SimulationRules rules) {
            event = row.event;
            plan = row.plan;
            timing = row.timing;
            pickupId = row.pickupId;
            deliveryId = row.deliveryId;
            tripId = row.tripId;
            pickup = new RoadPath(plan.toPickup(), timing.pickupDelaySeconds());
            delivery = new RoadPath(plan.toDelivery(), timing.deliveryDelaySeconds());
            last = row.last;
            progress = row.progress;
            pickedUp = row.pickedUp;
            delivered = row.delivered;
            pending.addAll(row.pending);
            // Rebase simulated seconds, never the previous process's nanoTime epoch.
            elapsed = row.elapsed;
            legElapsed = row.legElapsed;
            long now = System.nanoTime();
            departure = now - Math.round(elapsed * 1e9 / rules.deliverySpeed());
            started = now - Math.round(legElapsed * 1e9 / rules.deliverySpeed());
        }

        Trip(DriverAssigned event, OsrmClient.Plan route, SimulationRules rules, boolean recovered) {
            departure = started = System.nanoTime();
            pickupId = UUID.randomUUID();
            deliveryId = UUID.randomUUID();
            // A reconstructed route lacks complete elapsed time. Exclude it from training data.
            tripId = recovered ? null : UUID.randomUUID();
            this.event = event;
            plan = route;
            last = route.driverStart().location();
            timing = TripTiming.forAssignment(event.assignmentId(), route, rules);
            pickup = new RoadPath(route.toPickup(), timing.pickupDelaySeconds());
            delivery = new RoadPath(route.toDelivery(), timing.deliveryDelaySeconds());
        }
    }
}
