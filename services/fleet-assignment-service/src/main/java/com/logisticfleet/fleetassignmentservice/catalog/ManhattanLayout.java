package com.logisticfleet.fleetassignmentservice.catalog;

import com.logisticfleet.fleetassignmentservice.driver.DriverRankingService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Function;

final class ManhattanLayout {
    static final double MIN_SPACING_KM = 0.150;
    private static final int MAX_ATTEMPTS = 80;

    record Position(double latitude, double longitude) {}

    // Interior sampling windows, not administrative neighbourhood boundaries.
    private record Zone(String name, int count, double south, double north, double west, double east) {
        Position sample(SplittableRandom random) {
            return new Position(random.nextDouble(south, north), random.nextDouble(west, east));
        }

        boolean contains(Position p) {
            return p.latitude >= south && p.latitude <= north && p.longitude >= west && p.longitude <= east;
        }
    }

    private static final List<Zone> ZONES = List.of(
            new Zone("Inwood", 3, 40.862, 40.868, -73.928, -73.921),
            new Zone("Washington Heights", 4, 40.839, 40.849, -73.941, -73.936),
            new Zone("Harlem", 5, 40.806, 40.818, -73.951, -73.941),
            new Zone("Upper West Side", 10, 40.782, 40.796, -73.977, -73.971),
            new Zone("Upper East Side", 10, 40.769, 40.784, -73.961, -73.954),
            new Zone("Hell's Kitchen", 8, 40.758, 40.767, -73.994, -73.988),
            new Zone("Midtown", 18, 40.750, 40.762, -73.987, -73.974),
            new Zone("Chelsea", 8, 40.741, 40.749, -74.003, -73.994),
            new Zone("Greenwich Village", 8, 40.730, 40.739, -74.003, -73.994),
            new Zone("East Village", 8, 40.722, 40.731, -73.987, -73.978),
            new Zone("SoHo and Tribeca", 8, 40.718, 40.725, -74.008, -73.999),
            new Zone("Financial District", 10, 40.705, 40.714, -74.013, -74.005));

    static final int SIZE = ZONES.stream().mapToInt(Zone::count).sum();

    static Map<Integer, Position> plan(long seed, Set<Integer> slots, Collection<Position> retained,
                                       Function<Position, Optional<Position>> road) {
        var occupied = new ArrayList<>(retained);
        var result = new LinkedHashMap<Integer, Position>();
        int slot = 0;
        for (Zone zone : ZONES) {
            for (int i = 0; i < zone.count; i++) {
                slot++;
                if (!slots.contains(slot)) continue;
                var random = new SplittableRandom(seed + slot);
                var start = choose(zone, random, occupied, road);
                occupied.add(start);
                result.put(slot, start);
            }
        }
        return result;
    }

    private static Position choose(Zone zone, SplittableRandom random, List<Position> occupied,
                                   Function<Position, Optional<Position>> road) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            var snapped = road.apply(zone.sample(random)).filter(zone::contains);
            if (snapped.isEmpty()) continue;
            Position p = snapped.get();
            if (occupied.stream().noneMatch(other -> DriverRankingService.distanceKm(
                    p.latitude, p.longitude, other.latitude, other.longitude) < MIN_SPACING_KM)) {
                return p;
            }
        }
        throw new IllegalStateException("No separated, routable demo start in " + zone.name
                + " after " + MAX_ATTEMPTS + " attempts. Check the New York OSRM graph.");
    }
}
