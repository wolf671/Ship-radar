package com.shipradar.report.api;

import com.shipradar.port.api.CongestionDay;
import com.shipradar.port.application.PortQueries;
import com.shipradar.report.application.ReportQueries;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/reports")
class ReportController {

    private static final String LOCODE = "^[A-Z]{2}[A-Z2-9]{3}$";

    private final ReportQueries reports;
    private final PortQueries ports;

    ReportController(ReportQueries reports, PortQueries ports) {
        this.reports = reports;
        this.ports = ports;
    }

    @GetMapping("/summary")
    ReportSummary summary() {
        return reports.summary();
    }

    @GetMapping("/ports-at-risk")
    List<PortRisk> portsAtRisk() {
        return reports.portsAtRisk();
    }

    @GetMapping("/late-ships")
    List<LateShip> lateShips(@RequestParam @Pattern(regexp = LOCODE) String locode) {
        return reports.lateShips(known(locode));
    }

    @GetMapping("/congestion-trend")
    List<CongestionDay> congestionTrend(@RequestParam @Pattern(regexp = LOCODE) String locode,
            @RequestParam(defaultValue = "30") @Min(1) @Max(90) int days) {
        return ports.congestion(known(locode), days);
    }

    @GetMapping("/delay-by-route")
    List<DelayGroup> delayByRoute() {
        return reports.delayByRoute();
    }

    @GetMapping("/eta-accuracy")
    List<EtaAccuracy> etaAccuracy() {
        return reports.etaAccuracy();
    }

    @GetMapping("/score-history")
    List<ScoreDay> scoreHistory(@RequestParam(required = false) @Pattern(regexp = LOCODE) String locode,
            @RequestParam(defaultValue = "30") @Min(1) @Max(365) int days) {
        return reports.scoreHistory(locode == null ? null : known(locode), days);
    }

    @GetMapping(path = "/{view}.csv", produces = "text/csv")
    ResponseEntity<String> csv(@PathVariable @Pattern(regexp = "^v_[a-z_]{1,40}$") String view) {
        String csv = reports.csv(view)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown view"));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + view + ".csv\"")
                .body(csv);
    }

    private String known(String locode) {
        if (ports.port(locode).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown port");
        }
        return locode;
    }
}
