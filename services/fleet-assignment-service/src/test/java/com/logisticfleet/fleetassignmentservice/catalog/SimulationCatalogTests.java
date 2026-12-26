package com.logisticfleet.fleetassignmentservice.catalog;

import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentRepository;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "SIMULATION_CATALOG_KEY=catalog-test-only")
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class SimulationCatalogTests {
    private static final String URL = "/internal/v1/simulated-drivers";

    @Autowired MockMvc mvc;
    @Autowired FleetCatalogRepository catalog;
    @Autowired DriverStateRepository state;

    @Test
    void requiresCatalogKey() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("X-Simulation-Key", "wrong")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyReturnsLocatedSimulatedDrivers() throws Exception {
        UUID demo = UUID.randomUUID();
        UUID real = UUID.randomUUID();
        catalog.insertDriver(demo, "Simulated example", true);
        catalog.insertDriver(real, "Real example", false);
        state.initializeLocation(demo, 40.75, -73.98, OffsetDateTime.now());
        state.initializeLocation(real, 40.75, -73.98, OffsetDateTime.now());
        mvc.perform(get(URL).header("X-Simulation-Key", "catalog-test-only"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(demo.toString())))
                .andExpect(content().string(not(containsString(real.toString()))))
                .andExpect(content().string(not(containsString("Simulated example"))));
    }

    @Autowired AssignmentService service;
    @Autowired AssignmentRepository assignments;
    @Autowired JdbcClient jdbc;

    @Test
    void breakRequiresServiceKeyAndExpiresWithoutOverridingOtherRestrictions() throws Exception {
        UUID id = UUID.randomUUID();
        catalog.insertDriver(id, "Break test", true);
        state.initializeLocation(id, 20, 20, OffsetDateTime.now().minusSeconds(1));
        state.setAvailable(id, true);
        String endpoint = URL + "/" + id + "/break";
        mvc.perform(post(endpoint)).andExpect(status().isUnauthorized());
        mvc.perform(post(endpoint).header("X-Simulation-Key", "wrong")).andExpect(status().isUnauthorized());
        mvc.perform(post(endpoint).header("X-Simulation-Key", "catalog-test-only"))
                .andExpect(status().isOk()).andExpect(content().string("true"));
        mvc.perform(post(endpoint).header("X-Simulation-Key", "catalog-test-only"))
                .andExpect(content().string("false"));
        assertTrue(assignments.lockAvailableDriver(id).isEmpty());
        assertTrue(service.assignDriver(UUID.randomUUID(), 20, 20).isEmpty());
        assertFalse(catalog.demoLocations(java.util.Set.of(id)).getFirst().idle());
        state.setAvailable(id, false);
        jdbc.sql("UPDATE drivers SET break_until=now()-interval '1 second' WHERE id=?").param(id).update();
        assertTrue(assignments.lockAvailableDriver(id).isEmpty());
        state.setAvailable(id, true);
        assertEquals(id, service.assignDriver(UUID.randomUUID(), 20, 20).orElseThrow().driverId());
        mvc.perform(post(endpoint).header("X-Simulation-Key", "catalog-test-only"))
                .andExpect(content().string("false"));
    }
}
