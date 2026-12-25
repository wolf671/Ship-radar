package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.AisProvider;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.ProviderHealth;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plays recorded Digitraffic messages in a loop, with their original spacing divided by the replay speed. Messages get
 * the time at which they are played: with their old time they would be purged, and no view of the last hours shows them.
 */
@Component
class ReplayProvider implements AisProvider {

    private static final Logger log = LoggerFactory.getLogger(ReplayProvider.class);

    /** Between two rounds, also so that an empty file cannot cause a busy loop. */
    private static final Duration PAUSE = Duration.ofSeconds(5);

    private final Path directory;
    private final double speed;
    private final JsonMapper json;
    private Thread worker;
    private volatile ProviderHealth health = new ProviderHealth(false, null, null);

    ReplayProvider(IngestProperties properties, JsonMapper json) {
        this.directory = Path.of(properties.dataDir());
        this.speed = properties.replay().speed();
        this.json = json;
    }

    @Override
    public String name() {
        return IngestProperties.REPLAY;
    }

    @Override
    public void start(AisSink sink) {
        worker = Thread.ofPlatform().daemon().name("replay").start(() -> run(sink));
    }

    private void run(AisSink sink) {
        try {
            List<Path> files = files();
            if (files.isEmpty()) {
                throw new IOException("No *.jsonl files in " + directory.toAbsolutePath());
            }
            log.info("Replaying {}", files);
            health = new ProviderHealth(true, null, null);
            while (true) {
                for (Path file : files) {
                    play(file, sink);
                }
                Thread.sleep(PAUSE);
            }
        } catch (IOException e) {
            log.error("Replay stopped", e);
            health = new ProviderHealth(false, e.getMessage(), Instant.now());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".jsonl")).sorted().toList();
        }
    }

    void play(Path file, AisSink sink) throws IOException, InterruptedException {
        Instant started = Instant.now();
        Instant first = null;
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                try {
                    JsonNode entry = json.readTree(line);
                    String topic = entry.path("topic").asString();
                    JsonNode payload = entry.path("payload");
                    Instant recorded = DigitrafficMessages.mqttTime(topic, payload);
                    first = first == null ? recorded : first;
                    Instant due = started.plusMillis((long) (Duration.between(first, recorded).toMillis() / speed));
                    Duration wait = Duration.between(Instant.now(), due);
                    if (wait.isPositive()) {
                        Thread.sleep(wait);
                    }
                    send(topic, payload, Duration.between(recorded, due), sink);
                } catch (JacksonException | IllegalArgumentException e) {
                    log.warn("Skipped a line of {}: {}", file.getFileName(), e.getMessage());
                }
            }
        }
    }

    private static void send(String topic, JsonNode payload, Duration shift, AisSink sink) {
        DigitrafficMessages.fromMqtt(topic, payload, DataOrigin.REPLAY).ifPresent(message -> {
            switch (message) {
                case PositionReport p -> sink.position(new PositionReport(p.mmsi(), p.ts().plus(shift), p.lat(),
                        p.lon(), p.sog(), p.cog(), p.heading(), p.navStatus(), p.origin()));
                // The ETA moves along, so that it stays as far away as it was
                case VesselStatic v -> sink.vessel(new VesselStatic(v.mmsi(), v.imo(), v.name(), v.callSign(),
                        v.shipType(), v.lengthM(), v.widthM(), v.draughtM(), v.destination(),
                        v.reportedEta() == null ? null : v.reportedEta().plus(shift), v.origin()));
            }
        });
    }

    @Override
    public void stop() {
        if (worker != null) {
            worker.interrupt();
        }
    }

    @Override
    public ProviderHealth health() {
        return health;
    }
}
