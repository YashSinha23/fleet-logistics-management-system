package com.logisticfleet.orderservice.location;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

// Single Order Service instance. Keep only timestamps beyond the one-second burst window.
final class LookupBudget {
    private record Attempt(String customer, Instant at) {}
    private final Deque<Attempt> recent = new ArrayDeque<>();
    private final Deque<Instant> day = new ArrayDeque<>();

    synchronized boolean acquire(String customer, Instant now) {
        while (!recent.isEmpty() && !recent.getFirst().at().isAfter(now.minusSeconds(1))) {
            recent.removeFirst();
        }
        while (!day.isEmpty() && !day.getFirst().isAfter(now.minusSeconds(86400))) {
            day.removeFirst();
        }
        if (recent.size() >= 3 || day.size() >= 2000) return false;
        for (var attempt : recent) {
            if (attempt.customer().equals(customer) && attempt.at().plusMillis(350).isAfter(now)) {
                return false;
            }
        }
        recent.addLast(new Attempt(customer, now));
        day.addLast(now);
        return true;
    }
}
