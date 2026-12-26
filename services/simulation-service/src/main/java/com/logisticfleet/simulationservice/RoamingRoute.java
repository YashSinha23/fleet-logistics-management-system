package com.logisticfleet.simulationservice;

import java.awt.geom.Path2D;
import java.util.SplittableRandom;

final class RoamingRoute {
    // Approximate Manhattan island for this demo. OSRM still determines usable roads.
    private static final Path2D AREA = island();

    private static Path2D island() {
        var p = new Path2D.Double();
        p.moveTo(-74.018, 40.700);
        p.lineTo(-74.011, 40.747);
        p.lineTo(-73.983, 40.787);
        p.lineTo(-73.960, 40.818);
        p.lineTo(-73.936, 40.852);
        p.lineTo(-73.933, 40.870);
        p.lineTo(-73.918, 40.878);
        p.lineTo(-73.910, 40.871);
        p.lineTo(-73.930, 40.835);
        p.lineTo(-73.933, 40.803);
        p.lineTo(-73.941, 40.781);
        p.lineTo(-73.966, 40.749);
        p.lineTo(-73.973, 40.735);
        p.lineTo(-73.973, 40.710);
        p.lineTo(-74.010, 40.700);
        p.closePath();
        return p;
    }

    static boolean inside(Point p) {
        return AREA.contains(p.longitude(), p.latitude());
    }

    static Point destination(Point start, SplittableRandom random, boolean reposition) {
        for (int i = 0; i < 48; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            // Reserve 100 m at both ends of the target range for destination snapping.
            double radius = reposition ? random.nextDouble(2100, 3900) : random.nextDouble(600, 1900);
            var end = new Point(start.latitude() + radius * Math.cos(angle) / 111_200,
                    start.longitude() + radius * Math.sin(angle) / 84_200);
            if (inside(end)) return end;
        }
        return null;
    }

    static boolean usable(Point start, OsrmClient.Leg leg, boolean reposition) {
        var geometry = leg.geometry();
        double displacement = metres(start, geometry.getLast());
        return displacement >= (reposition ? 2000 : 500) && displacement <= (reposition ? 4000 : 2000)
                && metres(start, geometry.getFirst()) <= 10
                && leg.distanceMeters() <= (reposition ? 7500 : 4500)
                && geometry.stream().allMatch(RoamingRoute::inside);
    }

    private static double metres(Point a, Point b) {
        return Math.hypot((a.latitude() - b.latitude()) * 111_200,
                (a.longitude() - b.longitude()) * 84_200);
    }
}
