package com.shipradar.signal.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param enabled false stops all sources, used by tests
 * @param fixtureDir a String, because Spring resolves a relative Path inside the web app
 * @param timeout per request, connecting included
 * @param retryDelay before the first retry, doubled before the second
 */
@Validated
@ConfigurationProperties("shipradar.signals")
public record SignalProperties(boolean enabled, @NotBlank String fixtureDir, @NotNull Duration timeout,
        @NotNull Duration retryDelay, @Valid @NotNull Weather weather, @Valid @NotNull Gdacs gdacs,
        @Valid @NotNull Gdelt gdelt, @Valid @NotNull Portwatch portwatch) {

    public record Weather(@NotNull URI marineUrl, @NotNull URI windUrl) {
    }

    public record Gdacs(@NotNull URI url) {
    }

    /**
     * @param timeout longer than for the others: an answer takes 15 to 20 seconds, most of it for the TLS handshake
     * @param retryDelay at least 10 seconds, so that requests are never closer together
     */
    public record Gdelt(@NotNull URI url, @NotNull Duration timeout, @NotNull Duration retryDelay) {
    }

    public record Portwatch(@NotNull URI url) {
    }
}
