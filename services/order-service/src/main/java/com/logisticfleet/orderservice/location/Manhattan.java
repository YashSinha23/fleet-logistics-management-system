package com.logisticfleet.orderservice.location;

import tools.jackson.databind.json.JsonMapper;

import java.awt.geom.Path2D;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

// NYC DCP Borough Boundaries (water excluded), Manhattan. See the implementation guide for provenance.
public final class Manhattan {
    private record Geometry(String type, double[][][][] coordinates) {}
    private static final List<Path2D.Double> LAND = load();

    private Manhattan() {}

    private static List<Path2D.Double> load() {
        try (var input = Manhattan.class.getResourceAsStream("/manhattan.geojson")) {
            if (input == null) throw new IllegalStateException("Missing Manhattan boundary");
            Geometry geometry = JsonMapper.builder().build().readValue(input, Geometry.class);
            if (!"MultiPolygon".equals(geometry.type()) || geometry.coordinates().length == 0) {
                throw new IllegalStateException("Invalid Manhattan boundary");
            }
            return Arrays.stream(geometry.coordinates()).map(Manhattan::polygon).toList();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read Manhattan boundary", failure);
        }
    }

    private static Path2D.Double polygon(double[][][] rings) {
        // GeoJSON orders longitude before latitude. Even-odd winding excludes interior holes.
        var path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        for (double[][] ring : rings) {
            path.moveTo(ring[0][0], ring[0][1]);
            for (int i = 1; i < ring.length; i++) path.lineTo(ring[i][0], ring[i][1]);
            path.closePath();
        }
        return path;
    }

    public static boolean covers(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)) return false;
        // Include points exactly on the shoreline, well below the storage precision of 1e-6 degrees.
        double epsilon = 1e-10;
        for (var land : LAND) {
            if (land.intersects(longitude - epsilon, latitude - epsilon, 2 * epsilon, 2 * epsilon)) {
                return true;
            }
        }
        return false;
    }
}
