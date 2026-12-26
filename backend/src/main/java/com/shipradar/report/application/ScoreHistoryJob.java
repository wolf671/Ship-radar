package com.shipradar.report.application;

import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ScoreHistoryJob {

    private static final Logger log = LoggerFactory.getLogger(ScoreHistoryJob.class);

    private final ReportQueries reports;

    ScoreHistoryJob(ReportQueries reports) {
        this.reports = reports;
    }

    // The first scores arrive half a minute after the start
    @Scheduled(initialDelay = 90, fixedRate = 600, timeUnit = TimeUnit.SECONDS)
    void run() {
        try {
            reports.recordScores();
        } catch (DataAccessException e) {
            log.warn("The daily scores were not updated: {}", e.getMessage());
        }
    }
}
