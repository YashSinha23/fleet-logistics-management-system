package com.logisticfleet.trackingservice;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryTest {
    @Test
    void requiresMatchingOrderDriverAssignmentAndPickupPhase() {
        var id = UUID.randomUUID();
        var driver = UUID.randomUUID();
        var now = OffsetDateTime.now();
        var active = new ArrivalValidator.ActiveAssignment(id, UUID.randomUUID(), driver, now);
        var order = new ArrivalValidator.Order("ASSIGNED", UUID.randomUUID(), id, driver, 1, 2, 3, 4, now);
        assertEquals(active.orderId(), ArrivalValidator.match(active, order, false).orderId());
        assertNull(ArrivalValidator.match(active, order, true));
        assertNull(ArrivalValidator.match(active, null, false));
        for (String status : new String[]{"CANCELLED", "DELIVERED", "PENDING"}) {
            var terminal = new ArrivalValidator.Order(status, order.customerId(), id, driver, 1, 2, 3, 4, now);
            assertNull(ArrivalValidator.match(active, terminal, false));
        }
        var transit = new ArrivalValidator.Order("IN_TRANSIT", order.customerId(), id, driver, 1, 2, 3, 4, now);
        assertTrue(ArrivalValidator.match(active, transit, true).pickedUp());
        assertNull(ArrivalValidator.match(active, transit, false));
        assertNull(ArrivalValidator.match(new ArrivalValidator.ActiveAssignment(
                UUID.randomUUID(), active.orderId(), driver, now), order, false));
        assertNull(ArrivalValidator.match(new ArrivalValidator.ActiveAssignment(
                id, active.orderId(), UUID.randomUUID(), now), order, false));
    }
}
