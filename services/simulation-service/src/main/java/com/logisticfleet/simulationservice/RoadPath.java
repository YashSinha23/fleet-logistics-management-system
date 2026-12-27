package com.logisticfleet.simulationservice;

import java.util.Arrays;
import java.util.List;

final class RoadPath {
    final OsrmClient.Leg leg;
    private final List<Point> points;
    private final double[] meters;
    private final double seconds;

    RoadPath(OsrmClient.Leg leg) {
        this(leg, 0);
    }

    RoadPath(OsrmClient.Leg leg, int delaySeconds) {
        this.leg = leg;
        points = leg.geometry();
        seconds = leg.durationSeconds() + delaySeconds;
        meters = new double[points.size()];
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1), b = points.get(i);
            // Local equirectangular distance for short NYC road segments.
            double dx = Math.toRadians(b.longitude() - a.longitude())
                    * Math.cos(Math.toRadians((a.latitude() + b.latitude()) / 2));
            double dy = Math.toRadians(b.latitude() - a.latitude());
            meters[i] = meters[i - 1] + 6371000 * Math.hypot(dx, dy);
        }
    }

    boolean arrived(double elapsed) {
        return elapsed >= seconds;
    }

    double fraction(double elapsed) {
        return arrived(elapsed) ? 1 : Math.max(0, elapsed / seconds);
    }

    Point at(double elapsed) {
        if (arrived(elapsed)) return points.getLast();
        if (elapsed <= 0) return points.getFirst();
        double target = meters[meters.length - 1] * fraction(elapsed);
        int index = Arrays.binarySearch(meters, target);
        if (index >= 0) return points.get(index);
        int next = -index - 1;
        double fraction = (target - meters[next - 1]) / (meters[next] - meters[next - 1]);
        Point a = points.get(next - 1), b = points.get(next);
        return new Point(a.latitude() + fraction * (b.latitude() - a.latitude()),
                a.longitude() + fraction * (b.longitude() - a.longitude()));
    }
}
