package com.shipradar.vessel.api;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;
import java.util.List;

/** GeoJSON feature. A line has no times of its own, so they are in the properties. */
public record TrackFeature(String type, LineString geometry, TrackProperties properties) {

    public static TrackFeature of(int mmsi, List<Position> points) {
        // GeoJSON does not allow a line with a single point
        List<Position> line = points.size() < 2 ? List.of() : points;
        return new TrackFeature("Feature",
                line.isEmpty() ? null : new LineString("LineString",
                        line.stream().map(p -> List.of(p.lon(), p.lat())).toList()),
                new TrackProperties(mmsi, line.stream().map(Position::ts).toList(),
                        line.stream().map(Position::sog).toList(),
                        line.stream().map(Position::dataOrigin).max(DataOrigin::compareTo).orElse(null)));
    }

    public record LineString(String type, List<List<Double>> coordinates) {
    }

    public record TrackProperties(int mmsi, List<Instant> times, List<Double> speeds, DataOrigin dataOrigin) {
    }
}
