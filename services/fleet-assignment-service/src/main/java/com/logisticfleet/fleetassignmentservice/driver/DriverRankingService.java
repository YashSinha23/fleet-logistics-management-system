package com.logisticfleet.fleetassignmentservice.driver;

import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class DriverRankingService {

    private static final long MAX_LOCATION_AGE_SECONDS = 90;
    private static final double MAX_PICKUP_DISTANCE_KM = 5.0;
    private static final double EARTH_RADIUS_KM = 6371.0088;

    private final DriverStateRepository driverState;

    public DriverRankingService(DriverStateRepository driverState) {
        this.driverState = driverState;
    }

    public List<RankedDriver> rankDrivers(
            double pickupLatitude, double pickupLongitude, OffsetDateTime asOf
    ) {
        if (!(pickupLatitude >= -90 && pickupLatitude <= 90
                && pickupLongitude >= -180 && pickupLongitude <= 180)) {
            throw new IllegalArgumentException("Invalid pickup coordinates");
        }

        OffsetDateTime earliest = asOf.minusSeconds(MAX_LOCATION_AGE_SECONDS);

        return driverState.findAvailableWithLocationBetween(earliest, asOf).stream()
                .map(driver -> new RankedDriver(
                        driver.driverId(),
                        distanceKm(
                                pickupLatitude, pickupLongitude,
                                driver.latitude(), driver.longitude())))
                .filter(driver -> driver.distanceKm() <= MAX_PICKUP_DISTANCE_KM)
                .sorted(Comparator.comparingDouble(RankedDriver::distanceKm)
                        .thenComparing(RankedDriver::driverId))
                .toList();
    }

    private static double distanceKm(
            double fromLatitude, double fromLongitude,
            double toLatitude, double toLongitude
    ) {
        double latitudeDelta = Math.toRadians(toLatitude - fromLatitude);
        double longitudeDelta = Math.toRadians(toLongitude - fromLongitude);
        double latitudeSine = Math.sin(latitudeDelta / 2);
        double longitudeSine = Math.sin(longitudeDelta / 2);

        double haversine = latitudeSine * latitudeSine
                + Math.cos(Math.toRadians(fromLatitude))
                * Math.cos(Math.toRadians(toLatitude))
                * longitudeSine * longitudeSine;

        return 2 * EARTH_RADIUS_KM
                * Math.asin(Math.sqrt(Math.min(1.0, haversine)));
    }

    public record RankedDriver(UUID driverId, double distanceKm) {
    }
}
