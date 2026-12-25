package com.shipradar.stream.application;

import com.shipradar.stream.api.Alert;
import com.shipradar.stream.api.VesselUpdate;
import java.util.Collection;
import java.util.List;

public interface StreamQueries {

    List<VesselUpdate> latest(Collection<Integer> mmsis);

    /** Id of the newest score, 0 without scores. */
    long newestScoreId();

    /** Scores added after the one with this id, oldest first. */
    List<NewScore> scoresAfter(long id);

    /** @param turnedHigh whether this score is HIGH and the previous one of the vessel was not */
    record NewScore(Alert alert, boolean turnedHigh) {
    }
}
