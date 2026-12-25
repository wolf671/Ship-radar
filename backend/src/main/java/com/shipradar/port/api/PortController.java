package com.shipradar.port.api;

import com.shipradar.port.application.PortQueries;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class PortController {

    private static final String LOCODE = "^[A-Z]{2}[A-Z2-9]{3}$";

    private final PortQueries ports;

    PortController(PortQueries ports) {
        this.ports = ports;
    }

    @GetMapping("/ports")
    List<Port> ports() {
        return ports.ports();
    }

    @GetMapping("/ports/{locode}")
    PortDetail port(@PathVariable @Pattern(regexp = LOCODE) String locode) {
        return new PortDetail(find(locode), ports.waitingVessels(locode));
    }

    @GetMapping("/ports/{locode}/congestion")
    List<CongestionDay> congestion(@PathVariable @Pattern(regexp = LOCODE) String locode,
            @RequestParam(defaultValue = "14") @Min(1) @Max(90) int days) {
        find(locode);
        return ports.congestion(locode, days);
    }

    @GetMapping("/chokepoints")
    List<Chokepoint> chokepoints() {
        return ports.chokepoints();
    }

    private Port find(String locode) {
        return ports.port(locode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown port"));
    }
}
