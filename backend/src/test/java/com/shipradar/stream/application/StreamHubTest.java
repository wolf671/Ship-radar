package com.shipradar.stream.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

@Timeout(10)
class StreamHubTest {

    private static final long WAIT_MS = 2000;

    private final StreamHub hub = new StreamHub();

    @Test
    void refusesClient51AndFreesTheSlotOfALostClient() throws Exception {
        SseEmitter lost = mock();
        CountDownLatch disconnect = new CountDownLatch(1);
        doAnswer(call -> {
            disconnect.await();
            throw new IOException("Broken pipe");
        }).when(lost).send(any(SseEventBuilder.class));
        hub.connect(lost);
        for (int i = 1; i < StreamHub.MAX_CLIENTS; i++) {
            hub.connect(mock());
        }
        assertThatThrownBy(() -> hub.connect(mock())).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503");

        disconnect.countDown();
        verify(lost, timeout(WAIT_MS)).complete();
        hub.connect(mock());
        assertThatThrownBy(() -> hub.connect(mock())).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void aBlockedClientIsClosedWithoutHoldingUpTheOthers() throws Exception {
        SseEmitter blocked = mock();
        doAnswer(call -> {
            new CountDownLatch(1).await();
            return null;
        }).when(blocked).send(any(SseEventBuilder.class));
        SseEmitter healthy = mock();
        hub.connect(blocked);
        hub.connect(healthy);

        for (int i = 1; i <= StreamHub.QUEUE_CAPACITY + 2; i++) {
            hub.broadcast("positions", "[]");
            // The first event is the heartbeat on connect
            verify(healthy, timeout(WAIT_MS).times(i + 1)).send(any(SseEventBuilder.class));
        }

        verify(blocked, timeout(WAIT_MS)).complete();
        assertThat(hub.hasClients()).isTrue();
    }

    @Test
    void shutdownClosesEveryStream() throws Exception {
        SseEmitter emitter = mock();
        hub.connect(emitter);

        hub.closeAll();

        verify(emitter, timeout(WAIT_MS)).complete();
        assertThat(hub.hasClients()).isFalse();
    }
}
