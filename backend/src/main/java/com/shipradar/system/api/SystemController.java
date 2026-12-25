package com.shipradar.system.api;

import com.shipradar.system.application.MlHealthPort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
class SystemController {

    private final MlHealthPort mlHealth;

    SystemController(MlHealthPort mlHealth) {
        this.mlHealth = mlHealth;
    }

    @GetMapping("/ping")
    PingResponse ping() {
        return new PingResponse("ok");
    }

    @GetMapping("/status")
    SystemStatusResponse status() {
        return new SystemStatusResponse(mlHealth.isAvailable());
    }
}
