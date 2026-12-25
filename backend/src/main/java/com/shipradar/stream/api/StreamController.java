package com.shipradar.stream.api;

import com.shipradar.stream.application.StreamHub;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class StreamController {

    private final StreamHub hub;

    StreamController(StreamHub hub) {
        this.hub = hub;
    }

    @GetMapping(path = "/api/v1/stream/vessels", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter vessels() {
        return hub.connect(new SseEmitter(0L));
    }
}
