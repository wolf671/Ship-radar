package com.shipradar.system.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class MlHealthClientTest {

    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void availableWhenMlAnswersOk() {
        respond(200, "{\"status\":\"ok\",\"model_loaded\":false}", 0);
        assertThat(client().isAvailable()).isTrue();
    }

    @Test
    void unavailableWhenMlFails() {
        respond(500, "{}", 0);
        assertThat(client().isAvailable()).isFalse();
    }

    @Test
    void unavailableWhenBodyIsNotJson() {
        respond(200, "<html>", 0);
        assertThat(client().isAvailable()).isFalse();
    }

    @Test
    void unavailableWhenMlIsSlowerThanTheTimeout() {
        respond(200, "{\"status\":\"ok\"}", 2000);
        assertThat(client(Duration.ofMillis(200)).isAvailable()).isFalse();
    }

    @Test
    void unavailableWhenNothingListens() {
        MlHealthClient client = client();
        server.stop(0);
        assertThat(client.isAvailable()).isFalse();
    }

    private MlHealthClient client() {
        return client(Duration.ofSeconds(2));
    }

    private MlHealthClient client(Duration timeout) {
        URI baseUrl = URI.create("http://localhost:" + server.getAddress().getPort());
        return new MlHealthClient(RestClient.builder(), new MlProperties(baseUrl, timeout, timeout));
    }

    private void respond(int status, String body, long delayMillis) {
        server.createContext("/health", exchange -> {
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }
}
