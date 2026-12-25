package com.shipradar.system.api;

import com.shipradar.system.application.SystemStatusService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
class SystemController {

    private final SystemStatusService service;

    SystemController(SystemStatusService service) {
        this.service = service;
    }

    @GetMapping("/ping")
    PingResponse ping() {
        return new PingResponse("ok");
    }

    @GetMapping("/status")
    SystemStatusResponse status() {
        return service.status();
    }
}
