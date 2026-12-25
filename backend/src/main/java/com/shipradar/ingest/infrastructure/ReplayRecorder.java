package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.IngestProperties;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Writes live messages to a file that the replay provider can read. Used by one thread only. */
@Component
class ReplayRecorder {

    /** About seven hours of Digitraffic. Recording stops there, so that it cannot fill the disk. */
    static final long MAX_CHARS = 200_000_000;

    private static final Logger log = LoggerFactory.getLogger(ReplayRecorder.class);

    private final Path directory;
    private boolean enabled;
    private Writer writer;
    private long written;

    ReplayRecorder(IngestProperties properties) {
        this.directory = Path.of(properties.dataDir());
        this.enabled = properties.replay().record();
    }

    void record(String topic, JsonNode payload) {
        if (!enabled) {
            return;
        }
        try {
            if (writer == null) {
                Path file = directory.resolve("recorded-" + Instant.now().getEpochSecond() + ".jsonl");
                writer = Files.newBufferedWriter(file);
                log.info("Recording live messages to {}", file);
            }
            // The topic matched our pattern, so it needs no escaping
            String line = "{\"topic\": \"" + topic + "\", \"payload\": " + payload + "}\n";
            writer.write(line);
            written += line.length();
            if (written > MAX_CHARS) {
                log.warn("Recording stopped: the file has reached its size limit");
                close();
            }
        } catch (IOException e) {
            log.error("Recording stopped", e);
            close();
        }
    }

    void close() {
        enabled = false;
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException e) {
                log.warn("Closing the recording failed", e);
            }
            writer = null;
        }
    }
}
