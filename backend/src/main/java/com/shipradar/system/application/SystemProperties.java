package com.shipradar.system.application;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param demoMode shown in the system status, changes nothing yet */
@Validated
@ConfigurationProperties("shipradar.system")
public record SystemProperties(@NotBlank String demoMode) {
}
