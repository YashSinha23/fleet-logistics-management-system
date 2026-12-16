package com.logisticfleet.fleetassignmentservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class FleetAssignmentServiceApplicationTests {

    @Autowired
    private JdbcClient jdbc;

    @Test
    void connectsToFleetDatabaseAsFleetApp() {
        assertEquals("fleet_assignment_db",
                jdbc.sql("SELECT current_database()").query(String.class).single());
        assertEquals("fleet_app",
                jdbc.sql("SELECT current_user").query(String.class).single());
    }
}