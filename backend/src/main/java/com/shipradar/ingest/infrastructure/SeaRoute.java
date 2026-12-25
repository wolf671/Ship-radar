package com.shipradar.ingest.infrastructure;

import java.util.List;

/** A line of waypoints. Distances are in nautical miles from the first point. */
final class SeaRoute {

    private static final double EARTH_RADIUS_NM = 3440.065;

    /** @param bearing direction of travel towards the last point, in degrees */
    record Place(double lat, double lon, double bearing) {
    }

    private final double[][] points;
    private final double[] distances;

    /** @param lonLat waypoints as [lon, lat] */
    SeaRoute(List<double[]> lonLat) {
        if (lonLat.size() < 2) {
            throw new IllegalArgumentException("A route needs at least two points");
        }
        points = lonLat.toArray(double[][]::new);
        distances = new double[points.length];
        for (int i = 1; i < points.length; i++) {
            distances[i] = distances[i - 1] + distance(points[i - 1], points[i]);
        }
    }

    double length() {
        return distances[distances.length - 1];
    }

    Place at(double distance) {
        double target = Math.clamp(distance, 0, length());
        int i = 1;
        while (i < points.length - 1 && distances[i] < target) {
            i++;
        }
        double[] a = points[i - 1];
        double[] b = points[i];
        double part = distances[i] == distances[i - 1] ? 0 : (target - distances[i - 1]) / (distances[i] - distances[i - 1]);
        return new Place(a[1] + part * (b[1] - a[1]), a[0] + part * (b[0] - a[0]), bearing(a, b));
    }

    /** Distance along the route to its waypoint closest to a place. */
    double closestTo(double lat, double lon) {
        int best = 0;
        for (int i = 1; i < points.length; i++) {
            if (distance(points[i], new double[] {lon, lat}) < distance(points[best], new double[] {lon, lat})) {
                best = i;
            }
        }
        return distances[best];
    }

    static double distance(double[] a, double[] b) {
        double lat1 = Math.toRadians(a[1]);
        double lat2 = Math.toRadians(b[1]);
        double h = Math.pow(Math.sin((lat2 - lat1) / 2), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(Math.toRadians(b[0] - a[0]) / 2), 2);
        return 2 * EARTH_RADIUS_NM * Math.asin(Math.sqrt(h));
    }

    private static double bearing(double[] a, double[] b) {
        double lat1 = Math.toRadians(a[1]);
        double lat2 = Math.toRadians(b[1]);
        double lon = Math.toRadians(b[0] - a[0]);
        double y = Math.sin(lon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(lon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }
}
