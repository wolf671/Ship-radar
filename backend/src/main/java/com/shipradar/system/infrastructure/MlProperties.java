package com.shipradar.system.infrastructure;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param languageTimeout for texts and SQL. ml itself stops after 10 seconds */
@Validated
@ConfigurationProperties("shipradar.ml")
public record MlProperties(@NotNull URI baseUrl, @NotNull Duration healthTimeout,
        @NotNull Duration languageTimeout) {
}
