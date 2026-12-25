package com.shipradar.ingest.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DestinationMatcherTest {

    private final DestinationMatcher matcher = new DestinationMatcher(
            Map.of("INNSA", List.of("NHAVA SHEVA", "JNPT"), "FIHEL", List.of("HELSINKI")));

    @Test
    void matchesLocodesAndSpellings() {
        assertThat(matcher.match("INNSA")).isEqualTo("INNSA");
        assertThat(matcher.match("in nsa")).isEqualTo("INNSA");
        assertThat(matcher.match("NHAVA-SHEVA ")).isEqualTo("INNSA");
        assertThat(matcher.match("JNPT")).isEqualTo("INNSA");
        assertThat(matcher.match("NLRTM>FIHEL")).isEqualTo("FIHEL");
    }

    @Test
    void neverGuesses() {
        assertThat(matcher.match(null)).isNull();
        assertThat(matcher.match("")).isNull();
        assertThat(matcher.match("FOR ORDERS")).isNull();
        assertThat(matcher.match("HELSINKI ROADS")).isNull();
        assertThat(matcher.match("EETLL<>FIHEL")).isNull();
    }
}
