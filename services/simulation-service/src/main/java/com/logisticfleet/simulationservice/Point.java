package com.logisticfleet.simulationservice;

record Point(Double latitude, Double longitude) {
    Point {
        if (latitude == null || longitude == null || !(Math.abs(latitude) <= 90)
                || !(Math.abs(longitude) <= 180)) {
            throw new IllegalArgumentException("Invalid coordinates");
        }
    }

    String osrm() {
        return longitude + "," + latitude;
    }
}
