package com.shipradar.ingest.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param providers names from AIS_PROVIDER, separated by commas. Empty means no ingest.
 * @param dataDir a String, because Spring looks up a relative Path inside the web application instead of on disk
 */
@Validated
@ConfigurationProperties("shipradar.ingest")
public record IngestProperties(@NotNull List<String> providers, @Min(100) int queueCapacity,
        @Positive double arrivalRadiusKm, @NotBlank String dataDir, @Valid @NotNull Simulator simulator,
        @Valid @NotNull Replay replay, @Valid @NotNull Digitraffic digitraffic, @NotNull Datalastic datalastic) {

    public static final String SIMULATOR = "simulator";
    public static final String REPLAY = "replay";
    public static final String DIGITRAFFIC = "digitraffic";
    public static final String DATALASTIC = "datalastic";

    private static final Set<String> KNOWN = Set.of(SIMULATOR, REPLAY, DIGITRAFFIC, DATALASTIC);

    public IngestProperties {
        providers = providers == null ? List.of() : providers.stream().map(String::strip).distinct().toList();
        for (String provider : providers) {
            if (!KNOWN.contains(provider)) {
                throw new IllegalArgumentException("Unknown AIS_PROVIDER '" + provider + "'. Use one of " + KNOWN);
            }
        }
        if (providers.contains(REPLAY) && providers.contains(DIGITRAFFIC)) {
            throw new IllegalArgumentException(
                    "AIS_PROVIDER cannot combine replay and digitraffic: both write positions for the same real vessels");
        }
    }

    /** @param speedup how much faster than reported the simulated vessels move */
    public record Simulator(@Min(1) @Max(60) int speedup, long seed) {
    }

    /** @param record whether to write live Digitraffic messages to {@code dataDir} */
    public record Replay(@Positive double speed, boolean record) {
    }

    /** @param user application name for the Digitraffic-User header, without personal data */
    public record Digitraffic(@NotBlank String user, @NotNull URI apiUrl, @NotNull URI mqttUrl) {
    }

    public record Datalastic(String apiKey) {
    }
}
