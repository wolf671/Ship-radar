package com.shipradar.system.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param demoMode auto, or offline for recorded signals and a web app that uses only its bundled map */
@Validated
@ConfigurationProperties("shipradar.system")
public record SystemProperties(@NotNull @Pattern(regexp = "auto|offline") String demoMode) {

    /** No request may leave this computer, except to other parts of the stack. */
    public boolean offline() {
        return "offline".equals(demoMode);
    }
}
