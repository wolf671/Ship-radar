package com.shipradar.ingest.api;

import com.shipradar.ingest.application.CoverageQueries;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CoverageController {

    private final CoverageQueries coverage;

    CoverageController(CoverageQueries coverage) {
        this.coverage = coverage;
    }

    @GetMapping("/api/v1/coverage")
    List<CoverageArea> coverage() {
        return coverage.areas();
    }
}
