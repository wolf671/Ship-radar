package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.AisProvider;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.ProviderHealth;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Live AIS around Finland. One worker thread loads the current state over REST, connects, and converts messages. The
 * MQTT thread only puts messages in a queue.
 */
@Component
class DigitrafficProvider implements AisProvider {

    private static final Logger log = LoggerFactory.getLogger(DigitrafficProvider.class);

    // The status topic sends every few seconds, which keeps the connection from being closed as idle
    private static final String[] TOPICS = {"vessels-v2/+/location", "vessels-v2/+/metadata", "vessels-v2/status"};
    private static final int QUEUE_CAPACITY = 10_000;
    private static final Duration SILENCE = Duration.ofSeconds(60);

    private record Raw(String topic, byte[] payload) {
    }

    private final IngestProperties.Digitraffic properties;
    private final DigitrafficApi api;
    private final JsonMapper json;
    private final ReplayRecorder recorder;
    private final BlockingQueue<Raw> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private final AtomicLong dropped = new AtomicLong();
    private final ReconnectDelay delay = new ReconnectDelay();

    private Thread worker;
    private MqttClient client;
    private Instant nextAttempt = Instant.MIN;
    private volatile Instant lastMessageAt;
    private volatile String lastError;
    private volatile Instant lastErrorAt;

    DigitrafficProvider(IngestProperties properties, DigitrafficApi api, JsonMapper json, ReplayRecorder recorder) {
        this.properties = properties.digitraffic();
        this.api = api;
        this.json = json;
        this.recorder = recorder;
    }

    @Override
    public String name() {
        return IngestProperties.DIGITRAFFIC;
    }

    @Override
    public void start(AisSink sink) {
        worker = Thread.ofPlatform().daemon().name("digitraffic").start(() -> run(sink));
    }

    private void run(AisSink sink) {
        loadCurrentState(sink);
        try {
            while (!Thread.currentThread().isInterrupted()) {
                connectIfNeeded();
                Raw raw = queue.poll(1, TimeUnit.SECONDS);
                if (raw != null) {
                    delay.reset();
                    convert(raw, sink);
                }
                long lost = dropped.getAndSet(0);
                if (lost > 0) {
                    log.warn("Dropped {} MQTT messages: the queue was full", lost);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close();
            recorder.close();
        }
    }

    /** MQTT sends only changes, so ships at rest would stay unknown for minutes. Live data works without this. */
    private void loadCurrentState(AisSink sink) {
        try {
            int vessels = 0;
            for (JsonNode vessel : api.get("/api/ais/v1/vessels")) {
                vessels += convertOne(() -> sink.vessel(DigitrafficMessages.fromRestVessel(vessel)));
            }
            int positions = 0;
            for (JsonNode feature : api.get("/api/ais/v1/locations").path("features")) {
                positions += convertOne(() -> sink.position(DigitrafficMessages.fromRestLocation(feature)));
            }
            log.info("Loaded {} vessels and {} positions from Digitraffic", vessels, positions);
        } catch (RestClientException | JacksonException e) {
            failed("Could not load the current state", e);
        }
    }

    private static int convertOne(Runnable conversion) {
        try {
            conversion.run();
            return 1;
        } catch (IllegalArgumentException | JacksonException e) {
            log.debug("Skipped a record: {}", e.getMessage());
            return 0;
        }
    }

    private void connectIfNeeded() {
        if (client != null && client.isConnected() || Instant.now().isBefore(nextAttempt)) {
            return;
        }
        close();
        nextAttempt = Instant.now().plus(delay.next());
        try {
            // The broker expects "<application>; <unique id>"
            client = new MqttClient(properties.mqttUrl().toString(), properties.user() + "; " + UUID.randomUUID(),
                    new MemoryPersistence());
            client.setTimeToWait(15_000);
            client.setCallback(new Handoff());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
            options.setCleanSession(true);
            // Paho's own reconnect starts after one second, which breaks the limit
            options.setAutomaticReconnect(false);
            options.setConnectionTimeout(10);
            options.setKeepAliveInterval(30);
            client.connect(options);
            client.subscribe(TOPICS, new int[TOPICS.length]);
            log.info("Connected to Digitraffic MQTT");
        } catch (MqttException e) {
            failed("MQTT connection failed, next attempt at " + nextAttempt, e);
            close();
        }
    }

    private void convert(Raw raw, AisSink sink) {
        try {
            JsonNode payload = json.readTree(raw.payload());
            DigitrafficMessages.fromMqtt(raw.topic(), payload, DataOrigin.LIVE_DIGITRAFFIC).ifPresent(message -> {
                switch (message) {
                    case PositionReport position -> sink.position(position);
                    case VesselStatic vessel -> sink.vessel(vessel);
                }
                recorder.record(raw.topic(), payload);
            });
        } catch (IllegalArgumentException | JacksonException e) {
            log.debug("Skipped a message on {}: {}", raw.topic(), e.getMessage());
        }
    }

    private void failed(String what, Exception e) {
        log.warn("{}: {}", what, e.toString());
        lastError = what + ": " + e.getMessage();
        lastErrorAt = Instant.now();
    }

    private void close() {
        if (client == null) {
            return;
        }
        try {
            if (client.isConnected()) {
                client.disconnectForcibly(1_000, 1_000);
            }
            client.close(true);
        } catch (MqttException e) {
            log.debug("Closing the MQTT client failed", e);
        }
        client = null;
    }

    @Override
    public void stop() {
        if (worker == null) {
            return;
        }
        worker.interrupt();
        try {
            worker.join(Duration.ofSeconds(5));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public ProviderHealth health() {
        Instant last = lastMessageAt;
        return new ProviderHealth(last != null && last.isAfter(Instant.now().minus(SILENCE)), lastError, lastErrorAt);
    }

    /** Runs on the MQTT thread, so it must never block. */
    private final class Handoff implements MqttCallback {

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            lastMessageAt = Instant.now();
            if (!queue.offer(new Raw(topic, message.getPayload()))) {
                dropped.incrementAndGet();
            }
        }

        @Override
        public void connectionLost(Throwable cause) {
            log.warn("Digitraffic MQTT connection lost: {}", cause.toString());
            lastError = "Connection lost: " + cause.getMessage();
            lastErrorAt = Instant.now();
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // We never publish
        }
    }
}
