package com.shipradar.stream.application;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The open streams. Every client has its own queue and thread, so a slow one cannot hold up the others. */
@Component
public class StreamHub {

    static final int MAX_CLIENTS = 50;

    /** About 30 seconds of events. A client that falls further behind is disconnected. */
    static final int QUEUE_CAPACITY = 16;

    private static final Logger log = LoggerFactory.getLogger(StreamHub.class);

    private final Set<Client> clients = ConcurrentHashMap.newKeySet();
    private final Semaphore slots = new Semaphore(MAX_CLIENTS);

    public SseEmitter connect(SseEmitter emitter) {
        if (!slots.tryAcquire()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Too many open streams");
        }
        Client client = new Client(emitter);
        clients.add(client);
        // The first event makes the server send the headers, so the browser knows that the stream is open
        client.queue.add(new Event("heartbeat", "{}"));
        client.worker.start();
        return emitter;
    }

    /** Never waits. */
    void broadcast(String name, String json) {
        Event event = new Event(name, json);
        for (Client client : clients) {
            if (!client.queue.offer(event)) {
                log.info("Closing a stream that cannot keep up");
                client.close();
            }
        }
    }

    boolean hasClients() {
        return !clients.isEmpty();
    }

    /** Open streams would otherwise hold up the shutdown. */
    @EventListener(ContextClosedEvent.class)
    void closeAll() {
        clients.forEach(Client::close);
    }

    private record Event(String name, String json) {
    }

    private final class Client {

        private final SseEmitter emitter;
        private final BlockingQueue<Event> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
        private final AtomicBoolean open = new AtomicBoolean(true);
        private final Thread worker = Thread.ofVirtual().name("stream-client").unstarted(this::sendEvents);

        private Client(SseEmitter emitter) {
            this.emitter = emitter;
            emitter.onCompletion(this::close);
            emitter.onError(e -> close());
        }

        private void sendEvents() {
            try {
                while (open.get()) {
                    Event event = queue.take();
                    emitter.send(SseEmitter.event().name(event.name()).data(event.json(), MediaType.APPLICATION_JSON));
                }
            } catch (InterruptedException | IOException | IllegalStateException e) {
                log.debug("Stream closed: {}", e.toString());
            } finally {
                close();
                Thread.interrupted();
                emitter.complete();
            }
        }

        /** Does not touch the emitter: its lock is taken while a slow client blocks a send. */
        private void close() {
            if (open.compareAndSet(true, false)) {
                clients.remove(this);
                slots.release();
                worker.interrupt();
            }
        }
    }
}
