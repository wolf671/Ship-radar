package com.shipradar.ingest.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class IngestPropertiesTest {

    @Test
    void acceptsKnownProviders() {
        assertThat(properties("simulator", " digitraffic").providers()).containsExactly("simulator", "digitraffic");
    }

    @Test
    void rejectsUnknownProvidersAndReplayWithLiveData() {
        assertThatThrownBy(() -> properties("aisstream")).hasMessageContaining("Unknown AIS_PROVIDER 'aisstream'");
        assertThatThrownBy(() -> properties("replay", "digitraffic")).hasMessageContaining("cannot combine");
    }

    @Test
    void liveModeRunsAllFreeSources() {
        assertThat(properties("live", List.of("replay")).providers())
                .containsExactly("digitraffic", "openwaters", "simulator");
        assertThat(properties("offline", List.of("simulator")).providers()).containsExactly("simulator");
    }

    @Test
    void openWatersNeedsAContactThatFitsInAHeader() {
        assertThat(openWaters("", "someone@example.org").problem()).isEmpty();
        assertThat(openWaters("", " https://example.org/ships ").problem()).isEmpty();
        assertThat(openWaters("", "").problem()).hasValueSatisfying(text -> assertThat(text).contains("is not set"));
        for (String contact : List.of("someone", "a@b.org\r\nX: y", "a@b.org) other/1 (")) {
            assertThat(openWaters("", contact).problem()).as(contact).isPresent();
        }
        assertThat(openWaters("secret", "a@b.org").toString()).doesNotContain("secret").doesNotContain("a@b.org");
    }

    private static IngestProperties.OpenWaters openWaters(String token, String contact) {
        return new IngestProperties.OpenWaters(token, contact, URI.create("http://localhost"));
    }

    private static IngestProperties properties(String... providers) {
        return properties("auto", List.of(providers));
    }

    private static IngestProperties properties(String demoMode, List<String> providers) {
        return new IngestProperties(providers, demoMode, 100, 5, ".", new IngestProperties.Simulator(10, 42),
                new IngestProperties.Replay(1, false),
                new IngestProperties.Digitraffic("test", URI.create("http://localhost"), URI.create("ws://localhost")),
                new IngestProperties.Datalastic(""), openWaters("", ""));
    }
}
