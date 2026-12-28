package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ReplayProviderTest {

    private static final Path SAMPLE = Path.of("../data/replay/digitraffic-sample.jsonl");

    private final JsonMapper json = new JsonMapper();
    private final List<PositionReport> positions = new ArrayList<>();
    private final List<VesselStatic> vessels = new ArrayList<>();
    private final AisSink sink = new AisSink() {
        @Override
        public void position(PositionReport report) {
            positions.add(report);
        }

        @Override
        public void vessel(VesselStatic vessel) {
            vessels.add(vessel);
        }
    };

    @Test
    void playsTheSampleWithCurrentTimesAndTheReplayOrigin() throws Exception {
        Instant start = Instant.now();
        new ReplayProvider(properties(SAMPLE.getParent(), 100, false), json).play(SAMPLE, sink);

        assertThat(positions).hasSizeGreaterThan(100).allSatisfy(p -> {
            assertThat(p.origin()).isEqualTo(DataOrigin.REPLAY);
            assertThat(p.ts()).isBetween(start.minusSeconds(60), Instant.now().plusSeconds(1));
        });
        assertThat(vessels).hasSizeGreaterThan(40).allSatisfy(v -> assertThat(v.origin()).isEqualTo(DataOrigin.REPLAY));
        // 75 recorded seconds at speed 100
        assertThat(Duration.between(start, Instant.now())).isBetween(Duration.ofMillis(500), Duration.ofSeconds(20));
    }

    @Test
    void aRecordingCanBeReplayed(@TempDir Path directory) throws Exception {
        ReplayRecorder recorder = new ReplayRecorder(properties(directory, 1, true));
        for (String line : Files.readAllLines(SAMPLE).subList(0, 5)) {
            JsonNode entry = json.readTree(line);
            recorder.record(entry.path("topic").asString(), entry.path("payload"));
        }
        recorder.close();

        try (var files = Files.list(directory)) {
            new ReplayProvider(properties(directory, 100, false), json).play(files.findFirst().orElseThrow(), sink);
        }
        assertThat(positions.size() + vessels.size()).isEqualTo(5);
    }

    private static IngestProperties properties(Path directory, double speed, boolean record) {
        return new IngestProperties(List.of(), "auto", 100, 5, directory.toString(), new IngestProperties.Simulator(10, 42),
                new IngestProperties.Replay(speed, record),
                new IngestProperties.Digitraffic("test", URI.create("http://localhost"), URI.create("ws://localhost")),
                new IngestProperties.Datalastic(""),
                new IngestProperties.OpenWaters("", "", URI.create("http://localhost")));
    }
}
