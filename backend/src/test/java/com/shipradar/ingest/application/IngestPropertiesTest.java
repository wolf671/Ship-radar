package com.shipradar.ingest.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.nio.file.Path;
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

    private static IngestProperties properties(String... providers) {
        return new IngestProperties(List.of(providers), 100, 5, Path.of("."), new IngestProperties.Simulator(10, 42),
                new IngestProperties.Replay(1, false),
                new IngestProperties.Digitraffic("test", URI.create("http://localhost"), URI.create("ws://localhost")),
                new IngestProperties.Datalastic(""));
    }
}
