package com.logisticfleet.fleetassignmentservice.catalog;

import com.logisticfleet.fleetassignmentservice.assignment.AssignmentRepository;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FleetDemoSeederTests {
    private final FleetCatalogRepository catalog = mock(FleetCatalogRepository.class);
    private final DriverStateRepository state = mock(DriverStateRepository.class);
    private final AssignmentRepository assignments = mock(AssignmentRepository.class);
    private final DemoRoads roads = mock(DemoRoads.class);
    private final MockEnvironment environment = new MockEnvironment();
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final TransactionStatus transaction = mock(TransactionStatus.class);
    private final OffsetDateTime time = OffsetDateTime.now().minusHours(1);
    private final FleetDemoSeeder seeder = new FleetDemoSeeder(catalog, state, assignments,
            new TransactionTemplate(manager), roads, environment, 42);
    private UUID idle;

    private void existingFleet() {
        environment.setActiveProfiles("fleet-demo");
        environment.setProperty("spring.main.web-application-type", "none");
        when(manager.getTransaction(any())).thenReturn(transaction);
        when(catalog.demoLocations(anySet())).thenAnswer(call -> {
            Set<UUID> ids = call.getArgument(0);
            idle = ids.iterator().next();
            return ids.stream().map(id -> new FleetCatalogRepository.DemoLocation(
                    id, true, 40.75, -73.98, time, id.equals(idle))).toList();
        });
    }

    @Test
    void normalRestartKeepsAllLocationsWithoutRouting() {
        existingFleet();
        seeder.run(new DefaultApplicationArguments());
        verifyNoInteractions(roads, assignments, state);
    }

    @Test
    void maintenanceRequiresStandaloneMode() {
        assertThrows(IllegalArgumentException.class,
                () -> seeder.run(new DefaultApplicationArguments("--redistribute-idle")));
        verifyNoInteractions(roads, catalog, state);
    }

    @Test
    void onlyIdleDriverIsMovedAfterLocking() {
        existingFleet();
        when(roads.toMidtown(any())).thenAnswer(call -> Optional.of(call.getArgument(0, ManhattanLayout.Position.class)));
        when(assignments.lockAvailableDriver(any())).thenAnswer(call ->
                Optional.of(new AssignmentRepository.LockedDriver(idle, 40.75, -73.98, time)));
        when(state.recordLocation(any(), anyDouble(), anyDouble(), any())).thenReturn(true);
        seeder.run(new DefaultApplicationArguments("--redistribute-idle"));
        verify(assignments).lockAvailableDriver(idle);
        verify(state).recordLocation(eq(idle), anyDouble(), anyDouble(), any());
        verifyNoMoreInteractions(state, assignments);
        verify(manager).commit(transaction);
    }

    @Test
    void concurrentClaimAbortsRedistribution() {
        existingFleet();
        when(roads.toMidtown(any())).thenAnswer(call -> Optional.of(call.getArgument(0, ManhattanLayout.Position.class)));
        when(assignments.lockAvailableDriver(any())).thenReturn(Optional.empty());
        assertThrows(IllegalStateException.class,
                () -> seeder.run(new DefaultApplicationArguments("--redistribute-idle")));
        verify(manager).rollback(transaction);
        verifyNoInteractions(state);
    }
}
