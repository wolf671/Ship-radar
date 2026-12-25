package com.shipradar.risk.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.TrainedModel;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

record ModelRegistration(@NotNull @Pattern(regexp = "^[A-Za-z0-9._-]{1,100}$") String version,
        @NotNull @Pattern(regexp = "^[a-z0-9_]{1,50}$") String kind, @NotNull Instant trainedAt,
        @NotNull DataOrigin dataOrigin, @NotNull Map<String, Object> metrics,
        @NotNull @Size(min = 1, max = 200) List<@NotNull @Size(max = 100) String> featureList,
        @Size(max = 2000) String notes) {

    /** model_registry has no column for the provider that LIVE_OTHER needs. */
    @JsonIgnore
    @AssertTrue(message = "dataOrigin must not be LIVE_OTHER")
    boolean isOriginAllowed() {
        return dataOrigin != DataOrigin.LIVE_OTHER;
    }

    TrainedModel toModel() {
        return new TrainedModel(version, kind, trainedAt, dataOrigin, metrics, featureList, notes);
    }
}
