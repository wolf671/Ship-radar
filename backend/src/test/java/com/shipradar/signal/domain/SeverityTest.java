package com.shipradar.signal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SeverityTest {

    @ParameterizedTest
    @CsvSource({"0, 0", "2, 0", "4, 0.5", "6, 1", "12, 1"})
    void wavesCountFromTwoToSixMetres(double metres, double severity) {
        assertThat(Severity.weather(metres)).isEqualTo(severity);
    }

    @Test
    void alertLevels() {
        assertThat(Severity.disaster("Red")).isEqualTo(1.0);
        assertThat(Severity.disaster("Orange")).isEqualTo(0.6);
        assertThat(Severity.disaster("Green")).isEqualTo(0.2);
        assertThatThrownBy(() -> Severity.disaster("Purple")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"Dockers STRIKE again, 0.3", "Ships delayed, 0.3", "Port congestion, 0.3", "New crane arrives, 0.1"})
    void newsByKeyword(String title, double severity) {
        assertThat(Severity.news(title)).isEqualTo(severity);
    }

    @Test
    void chokepointsCompareWithLastMonthAndLastYear() {
        assertThat(Severity.chokepoint(100, 100, 100.0)).isZero();
        assertThat(Severity.chokepoint(75, 100, null)).isEqualTo(0.5);
        assertThat(Severity.chokepoint(120, 100, 90.0)).isZero();
        // Closed for months: last month looks normal, last year does not
        assertThat(Severity.chokepoint(4, 3, 53.0)).isEqualTo(1);
        assertThat(Severity.chokepoint(0, 0, 0.0)).isZero();
    }

    @Test
    void congestionIsRelativeToTheUsualCountButAtLeastThree() {
        assertThat(Severity.congestion(0, null)).isZero();
        assertThat(Severity.congestion(1, null)).isCloseTo(0.333, within(0.001));
        assertThat(Severity.congestion(5, 10.0)).isEqualTo(0.5);
        assertThat(Severity.congestion(30, 10.0)).isEqualTo(1);
    }
}
