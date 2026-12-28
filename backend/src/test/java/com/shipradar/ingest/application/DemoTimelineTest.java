package com.shipradar.ingest.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.ingest.application.DemoTimeline.Trigger;
import com.shipradar.system.application.SystemProperties;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class DemoTimelineTest {

    private static final Instant START = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void theStoryHappensAtMinutes1And3And5() {
        DemoTimeline timeline = timeline("../data/replay", "offline", "simulator", "replay");
        assertThat(timeline.active()).as("not before the start").isFalse();
        timeline.begin(START);
        assertThat(timeline.at(Trigger.STRAIT_SLOWDOWN)).contains(START.plusSeconds(60));
        assertThat(timeline.at(Trigger.PORT_QUEUE)).contains(START.plusSeconds(180));
        assertThat(timeline.at(Trigger.CYCLONE)).contains(START.plusSeconds(300));
        assertThat(timeline.reached(Trigger.CYCLONE, START.plusSeconds(299))).isFalse();
        assertThat(timeline.reached(Trigger.CYCLONE, START.plusSeconds(300))).isTrue();
    }

    @Test
    void onlyForTheOfflineSimulator() {
        for (DemoTimeline timeline : List.of(timeline("../data/replay", "auto", "simulator"),
                timeline("../data/replay", "offline", "replay"))) {
            timeline.begin(START);
            assertThat(timeline.active()).isFalse();
            assertThat(timeline.reached(Trigger.CYCLONE, START.plusSeconds(9999))).isFalse();
        }
    }

    @Test
    void aBadFileMeansNoStory(@TempDir Path dir) throws IOException {
        for (String text : List.of("nonsense", "{}", "{\"events\": [{\"minute\": 1, \"trigger\": \"CYCLONE\"}]}",
                "{\"events\": [{\"minute\": 1, \"trigger\": \"TSUNAMI\"}]}")) {
            Files.writeString(dir.resolve(DemoTimeline.FILE), text);
            DemoTimeline timeline = timeline(dir.toString(), "offline", "simulator");
            timeline.begin(START);
            assertThat(timeline.active()).as(text).isFalse();
        }
    }

    private static DemoTimeline timeline(String dataDir, String mode, String... providers) {
        IngestProperties ingest = new IngestProperties(List.of(providers), mode, 100, 5, dataDir,
                new IngestProperties.Simulator(10, 42), new IngestProperties.Replay(1, false),
                new IngestProperties.Digitraffic("test", URI.create("http://localhost"), URI.create("ws://localhost")),
                new IngestProperties.Datalastic(""), new IngestProperties.OpenWaters("", "", URI.create("http://localhost")));
        return new DemoTimeline(ingest, new SystemProperties(mode), new JsonMapper(), event -> { });
    }
}
