package com.shipradar.signal.api;

import com.shipradar.common.api.PageResponse;
import com.shipradar.signal.application.SignalQueries;
import com.shipradar.signal.domain.SignalType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/signals")
class SignalController {

    private final SignalQueries signals;

    SignalController(SignalQueries signals) {
        this.signals = signals;
    }

    @GetMapping
    PageResponse<Signal> list(@RequestParam(required = false) SignalType type,
            @RequestParam(required = false) Instant since,
            @RequestParam(defaultValue = "false") boolean active,
            @RequestParam(defaultValue = "200") @Min(1) @Max(1000) int limit,
            @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return signals.list(type, since, active, limit, offset);
    }
}
