package com.shipradar.ingest.domain;

import static com.shipradar.ingest.domain.VoyageState.Action.ABANDON;
import static com.shipradar.ingest.domain.VoyageState.Action.ABANDON_AND_OPEN;
import static com.shipradar.ingest.domain.VoyageState.Action.ARRIVE;
import static com.shipradar.ingest.domain.VoyageState.Action.NONE;
import static com.shipradar.ingest.domain.VoyageState.Action.OPEN;
import static com.shipradar.ingest.domain.VoyageState.Action.UPDATE_ETA;
import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.vessel.domain.VoyageStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VoyageStateTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Instant ETA = NOW.plusSeconds(3600);

    @Test
    void aKnownDestinationOpensAVoyage() {
        assertThat(state(12.0, ETA, null).next("FIHEL", false)).isEqualTo(OPEN);
        assertThat(state(12.0, ETA, null).next(null, false)).isEqualTo(NONE);
    }

    @Test
    void aVesselAlreadyLyingInPortHasNoVoyage() {
        assertThat(state(0.1, ETA, null).next("FIHEL", true)).isEqualTo(NONE);
    }

    @Test
    void arrivesOnlyWhenStoppedInsideThePort() {
        VoyageState.Voyage voyage = voyage("FIHEL", VoyageStatus.UNDERWAY, ETA, null);
        assertThat(state(0.4, ETA, voyage).next("FIHEL", true)).isEqualTo(ARRIVE);
        assertThat(state(0.5, ETA, voyage).next("FIHEL", true)).isEqualTo(NONE);
        assertThat(state(0.4, ETA, voyage).next("FIHEL", false)).isEqualTo(NONE);
        assertThat(state(null, ETA, voyage).next("FIHEL", true)).isEqualTo(NONE);
    }

    @Test
    void aChangedDestinationEndsTheVoyage() {
        VoyageState.Voyage voyage = voyage("FIHEL", VoyageStatus.UNDERWAY, ETA, null);
        assertThat(state(12.0, ETA, voyage).next("FIKTK", false)).isEqualTo(ABANDON_AND_OPEN);
        assertThat(state(12.0, ETA, voyage).next(null, false)).isEqualTo(ABANDON);
        assertThat(state(12.0, ETA.plusSeconds(60), voyage).next("FIHEL", false)).isEqualTo(UPDATE_ETA);
    }

    @Test
    void sailingOnWithAnOldDestinationIsNotANewVoyage() {
        VoyageState.Voyage arrived = voyage("FIHEL", VoyageStatus.ARRIVED, ETA, NOW);
        assertThat(state(12.0, ETA, arrived).next("FIHEL", false)).isEqualTo(NONE);
        assertThat(state(12.0, ETA.plusSeconds(86_400), arrived).next("FIHEL", false)).isEqualTo(OPEN);
    }

    private static VoyageState state(Double sog, Instant eta, VoyageState.Voyage latest) {
        return new VoyageState(1, "text", eta, DataOrigin.SIMULATED, NOW, 60.0, 25.0, sog, latest);
    }

    private static VoyageState.Voyage voyage(String locode, VoyageStatus status, Instant eta, Instant arrival) {
        return new VoyageState.Voyage(new UUID(0, 1), locode, status, eta, arrival);
    }
}
