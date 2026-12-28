package com.shipradar.vessel.api;

import com.shipradar.common.api.Bbox;
import com.shipradar.common.api.PageResponse;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.vessel.application.ExplanationService;
import com.shipradar.vessel.application.VesselDetails;
import com.shipradar.vessel.application.VesselFilter;
import com.shipradar.vessel.application.VesselQueries;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/vessels")
class VesselController {

    private final VesselQueries vessels;
    private final VesselDetails details;
    private final ExplanationService explanations;

    VesselController(VesselQueries vessels, VesselDetails details, ExplanationService explanations) {
        this.vessels = vessels;
        this.details = details;
        this.explanations = explanations;
    }

    @GetMapping
    PageResponse<VesselSummary> list(@RequestParam(required = false) @Bbox List<Double> bbox,
            @RequestParam(required = false) @Size(min = 1, max = 50) String q,
            @RequestParam(required = false) DataOrigin origin,
            @RequestParam(required = false) RiskLevel riskLevel,
            @RequestParam(defaultValue = "500") @Min(1) @Max(2000) int limit,
            @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return vessels.list(new VesselFilter(bbox, q, origin, riskLevel), limit, offset);
    }

    @GetMapping("/map")
    List<MapVessel> map(@RequestParam(required = false) @Bbox List<Double> bbox) {
        return vessels.map(bbox);
    }

    @GetMapping("/{mmsi}")
    VesselDetail detail(@PathVariable @Min(1) @Max(999_999_999) int mmsi) {
        return details.open(mmsi).orElseThrow(VesselController::unknownVessel);
    }

    @GetMapping("/{mmsi}/track")
    TrackFeature track(@PathVariable @Min(1) @Max(999_999_999) int mmsi,
            @RequestParam(defaultValue = "6") @Min(1) @Max(48) int hours) {
        requireVessel(mmsi);
        return TrackFeature.of(mmsi, vessels.track(mmsi, hours));
    }

    @GetMapping("/{mmsi}/scores")
    List<RiskScore> scores(@PathVariable @Min(1) @Max(999_999_999) int mmsi,
            @RequestParam(defaultValue = "24") @Min(1) @Max(168) int hours) {
        requireVessel(mmsi);
        return vessels.scores(mmsi, hours);
    }

    @GetMapping("/{mmsi}/explanation")
    Explanation explanation(@PathVariable @Min(1) @Max(999_999_999) int mmsi) {
        VesselDetail vessel = vessels.detail(mmsi).orElseThrow(VesselController::unknownVessel);
        return explanations.explain(vessel).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "This vessel has no score yet"));
    }

    private void requireVessel(int mmsi) {
        if (!vessels.exists(mmsi)) {
            throw unknownVessel();
        }
    }

    private static ResponseStatusException unknownVessel() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown vessel");
    }
}
