package com.shipradar.risk.api;

import com.shipradar.vessel.api.VesselSummary;
import com.shipradar.vessel.application.VesselQueries;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/risk")
class RiskController {

    private final VesselQueries vessels;

    RiskController(VesselQueries vessels) {
        this.vessels = vessels;
    }

    @GetMapping("/top")
    List<VesselSummary> top(@RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
            @RequestParam(required = false) @Pattern(regexp = "^[A-Z]{2}[A-Z2-9]{3}$") String locode) {
        return vessels.topRisk(limit, locode);
    }
}
