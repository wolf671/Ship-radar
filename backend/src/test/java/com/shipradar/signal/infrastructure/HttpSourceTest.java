package com.shipradar.signal.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.status;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.application.SignalSourceException;
import com.shipradar.system.application.SystemProperties;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What every source must do when the other side is slow, broken or busy. */
abstract class HttpSourceTest {

    static final JsonMapper JSON = JsonMapper.shared();
    static WireMockServer server;

    @BeforeAll
    static void startServer() {
        server = new WireMockServer(wireMockConfig().dynamicPort().http2PlainDisabled(true));
        server.start();
    }

    @AfterAll
    static void stopServer() {
        server.stop();
    }

    @BeforeEach
    void resetServer() {
        server.resetAll();
    }

    abstract SignalProvider provider(SignalHttp http, SignalProperties properties);

    /** Real answers, taken from the fixture. */
    abstract void stubAnswers();

    abstract Instant now();

    @Test
    void timeoutIsRetriedTwiceAndThenReported() {
        server.stubFor(any(anyUrl()).willReturn(okJson("{}").withFixedDelay(1500)));

        assertThatThrownBy(() -> provider("auto", Duration.ofMillis(250)).fetch(now()))
                .isInstanceOf(SignalSourceException.class).hasMessageContaining("did not answer in time");
        server.verify(3, anyRequestedFor(anyUrl()));
    }

    @Test
    void worksAfterTwoServerErrors() {
        stubAnswers();
        failOnce(Scenario.STARTED, "second");
        failOnce("second", "works");

        assertThat(provider("auto", Duration.ofSeconds(10)).fetch(now()).events()).isNotEmpty();
    }

    private static void failOnce(String state, String next) {
        server.stubFor(any(anyUrl()).atPriority(1).inScenario("errors").whenScenarioStateIs(state)
                .willReturn(status(503)).willSetStateTo(next));
    }

    @Test
    void refusalIsNotRetried() {
        server.stubFor(any(anyUrl()).willReturn(status(429).withBody("Please limit requests")));

        assertThatThrownBy(() -> provider("auto", Duration.ofSeconds(10)).fetch(now()))
                .isInstanceOf(SignalSourceException.class).hasMessageContaining("429");
        server.verify(1, anyRequestedFor(anyUrl()));
    }

    @Test
    void textInsteadOfJsonIsReported() {
        server.stubFor(any(anyUrl()).willReturn(status(200).withBody("<html>")));

        assertThatThrownBy(() -> provider("auto", Duration.ofSeconds(10)).fetch(now()))
                .isInstanceOf(SignalSourceException.class).hasMessageContaining("did not send JSON");
    }

    @Test
    void offlineNothingIsSent() {
        stubAnswers();

        assertThatThrownBy(() -> provider("offline", Duration.ofSeconds(10)).fetch(now()))
                .isInstanceOf(IllegalStateException.class);
        server.verify(0, anyRequestedFor(anyUrl()));
    }

    SignalProvider provider() {
        return provider("auto", Duration.ofSeconds(10));
    }

    private SignalProvider provider(String demoMode, Duration timeout) {
        URI url = URI.create(server.baseUrl());
        SignalProperties properties = new SignalProperties(true, "unused", timeout, Duration.ofMillis(1),
                new SignalProperties.Weather(url.resolve("/marine"), url.resolve("/wind")),
                new SignalProperties.Gdacs(url.resolve("/gdacs")), new SignalProperties.Gdelt(url.resolve("/gdelt"),
                        timeout, Duration.ofMillis(1)), new SignalProperties.Portwatch(url));
        return provider(new SignalHttp(RestClient.builder(), JSON, properties, new SystemProperties(demoMode)),
                properties);
    }

    static JsonNode fixture(String name) {
        return JSON.readTree(Path.of("../data/fixtures/" + name + ".json").toFile());
    }

    static Instant recordedAt(JsonNode fixture) {
        return Instant.parse(fixture.path("recordedAt").asString());
    }
}
