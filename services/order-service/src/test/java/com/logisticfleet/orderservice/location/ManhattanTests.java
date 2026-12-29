package com.logisticfleet.orderservice.location;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ManhattanTests {
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "Times Square,40.758,-73.9855,true",
            "Empire State Building,40.7484,-73.9857,true",
            "Central Park,40.7812,-73.9665,true",
            "Wall Street,40.7075,-74.0113,true",
            "Roosevelt Island,40.7614,-73.9495,true",
            "Marble Hill,40.876,-73.911,true",
            "Shoreline vertex,40.684491,-74.010928,true",
            "Queens,40.7447,-73.9485,false",
            "Brooklyn,40.702,-73.99,false",
            "New Jersey,40.744,-74.032,false",
            "Bronx,40.827,-73.926,false",
            "Hudson River,40.75,-74.015,false",
            "Interior water,40.742,-74.0097,false",
            "Reversed coordinates,-73.9857,40.7484,false",
            "Invalid,NaN,-73.9857,false"
    })
    void boroughCoverage(String label, double latitude, double longitude, boolean expected) {
        assertEquals(expected, Manhattan.covers(latitude, longitude), label);
    }
}
