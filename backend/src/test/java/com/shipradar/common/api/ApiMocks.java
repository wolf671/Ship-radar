package com.shipradar.common.api;

import com.shipradar.ask.application.AskService;
import com.shipradar.ingest.application.CoverageQueries;
import com.shipradar.port.application.PortQueries;
import com.shipradar.report.application.ReportQueries;
import com.shipradar.risk.application.ModelRegistry;
import com.shipradar.signal.application.SignalQueries;
import com.shipradar.stream.application.StreamHub;
import com.shipradar.system.application.SystemStatusService;
import com.shipradar.vessel.application.ExplanationService;
import com.shipradar.vessel.application.VesselDetails;
import com.shipradar.vessel.application.VesselParticulars;
import com.shipradar.vessel.application.VesselQueries;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** All controllers without a database: everything behind them is a mock. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@WebMvcTest
@MockitoBean(types = {VesselQueries.class, PortQueries.class, SignalQueries.class, StreamHub.class,
        SystemStatusService.class, ModelRegistry.class, ExplanationService.class, AskService.class,
        ReportQueries.class, CoverageQueries.class, VesselParticulars.class})
@Import(VesselDetails.class)
@interface ApiMocks {
}
