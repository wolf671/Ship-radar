package com.shipradar.ingest.domain;

import java.util.List;
import java.util.stream.IntStream;

/** A box in degrees that does not cross the 180 degree meridian. */
public record Area(String id, String name, double minLat, double minLon, double maxLat, double maxLon) {

    /** Where Open Waters AIS is asked for ships. */
    public static final List<Area> WATCHED = List.of(
            new Area("india-west", "India west", 8, 66, 24, 78),
            new Area("india-east", "India east and Sri Lanka", 5, 78, 23, 92),
            new Area("malacca", "Malacca and Singapore", 0, 95, 8, 106),
            new Area("hormuz", "Hormuz and Gulf", 22, 48, 30, 60),
            new Area("aden", "Aden and Bab el-Mandeb", 10, 38, 20, 52),
            new Area("suez", "Suez and north Red Sea", 20, 32, 32, 40));

    /** Digitraffic covers it. */
    public static final Area BALTIC = new Area("baltic", "Baltic", 53.5, 15, 66, 31);

    public boolean contains(double lat, double lon) {
        return lat >= minLat && lat <= maxLat && lon >= minLon && lon <= maxLon;
    }

    /** Equal strips across the longer side, each with at most this many square degrees. */
    public List<Area> split(double maxSquareDegrees) {
        double height = maxLat - minLat;
        double width = maxLon - minLon;
        int parts = (int) Math.ceil(height * width / maxSquareDegrees);
        return IntStream.range(0, parts).mapToObj(i -> width >= height
                ? new Area(id, name, minLat, minLon + width * i / parts, maxLat, minLon + width * (i + 1) / parts)
                : new Area(id, name, minLat + height * i / parts, minLon, minLat + height * (i + 1) / parts, maxLon))
                .toList();
    }
}
