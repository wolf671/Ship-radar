package com.shipradar.risk.application;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param enabled false stops the job, used by tests
 * @param retryDelay before the only retry of a request to ml
 * @param openFor how long ml is left alone after repeated failures
 */
@Validated
@ConfigurationProperties("shipradar.risk")
public record RiskProperties(boolean enabled, @NotNull Duration connectTimeout, @NotNull Duration readTimeout,
        @NotNull Duration retryDelay, @NotNull Duration openFor) {
}
