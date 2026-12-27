package com.logisticfleet.fleetassignmentservice.driver;

import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.UUID;

@Service
public class DriverRankingService {

    private static final long MAX_LOCATION_AGE_SECONDS = 90;
    static final double MAX_PICKUP_DISTANCE_KM = 5.0;
    static final double EARTH_RADIUS_KM = 6371.0088;

    private final DriverStateRepository driverState;

    public DriverRankingService(DriverStateRepository driverState) {
        this.driverState = driverState;
    }

    public List<RankedDriver> rankDrivers(
            double pickupLatitude,
            double pickupLongitude,
            OffsetDateTime asOf
    ) {
        validatePickup(pickupLatitude, pickupLongitude);

        return rankDrivers(pickupLatitude, pickupLongitude, asOf,
                DriverCells.cover(pickupLatitude, pickupLongitude, DriverCells.RESOLUTION));
    }

    List<RankedDriver> rankDrivers(double pickupLatitude, double pickupLongitude,
                                   OffsetDateTime asOf, List<Long> cells) {
        OffsetDateTime earliest =
                asOf.minusSeconds(MAX_LOCATION_AGE_SECONDS);

        return driverState
                .findAvailableWithLocationBetween(earliest, asOf, cells)
                .stream()
                .map(driver -> new RankedDriver(
                        driver.driverId(), driver.latitude(), driver.longitude(),
                        distanceKm(
                                pickupLatitude,
                                pickupLongitude,
                                driver.latitude(),
                                driver.longitude()
                        )
                ))
                .filter(driver ->
                        driver.distanceKm() <= MAX_PICKUP_DISTANCE_KM)
                .sorted(Comparator
                        .comparingDouble(RankedDriver::distanceKm)
                        .thenComparing(RankedDriver::driverId))
                .toList();
    }

    public OptionalDouble eligibleDistance(
            double pickupLatitude,
            double pickupLongitude,
            double driverLatitude,
            double driverLongitude,
            OffsetDateTime recordedAt,
            OffsetDateTime asOf
    ) {
        validatePickup(pickupLatitude, pickupLongitude);

        if (recordedAt.isAfter(asOf)
                || recordedAt.isBefore(
                asOf.minusSeconds(MAX_LOCATION_AGE_SECONDS))) {
            return OptionalDouble.empty();
        }

        double distance = distanceKm(
                pickupLatitude,
                pickupLongitude,
                driverLatitude,
                driverLongitude
        );

        if (distance > MAX_PICKUP_DISTANCE_KM) {
            return OptionalDouble.empty();
        }

        return OptionalDouble.of(distance);
    }

    private static void validatePickup(
            double latitude,
            double longitude
    ) {
        if (!(latitude >= -90 && latitude <= 90
                && longitude >= -180 && longitude <= 180)) {
            throw new IllegalArgumentException(
                    "Invalid pickup coordinates"
            );
        }
    }

    public static double distanceKm(
            double fromLatitude,
            double fromLongitude,
            double toLatitude,
            double toLongitude
    ) {
        double latitudeDelta =
                Math.toRadians(toLatitude - fromLatitude);

        double longitudeDelta =
                Math.toRadians(toLongitude - fromLongitude);

        double latitudeSine = Math.sin(latitudeDelta / 2);
        double longitudeSine = Math.sin(longitudeDelta / 2);

        double haversine = latitudeSine * latitudeSine
                + Math.cos(Math.toRadians(fromLatitude))
                * Math.cos(Math.toRadians(toLatitude))
                * longitudeSine * longitudeSine;

        return 2 * EARTH_RADIUS_KM
                * Math.asin(Math.sqrt(Math.min(1.0, haversine)));
    }

    public record RankedDriver(
            UUID driverId, double latitude, double longitude,
            double distanceKm
    ) {
    }
}