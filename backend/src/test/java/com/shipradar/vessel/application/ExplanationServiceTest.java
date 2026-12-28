package com.shipradar.vessel.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.api.LanguageProvider;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.Sentence;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
import com.shipradar.vessel.api.Explanation;
import com.shipradar.vessel.api.VesselDetail;
import com.shipradar.vessel.api.VesselSummary;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExplanationServiceTest {

    private final LanguageModel ml = mock(LanguageModel.class);
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final ExplanationService service = new ExplanationService(ml, () -> now);

    private static VesselDetail vessel(RiskLevel level, String model) {
        RiskScore risk = new RiskScore(Instant.EPOCH, 72, level, Map.of(), "Storm", null, null, List.of(), null, false,
                List.of(), model, Scorer.ML, DataOrigin.SIMULATED);
        return new VesselDetail(new VesselSummary(7, "A", 70, 100.0, null, risk, DataOrigin.SIMULATED), null, null, null,
                null, "COLOMBO", null, null, null, null, null);
    }

    private void answers(LanguageProvider provider) {
        when(ml.explain(anyInt(), any(), any(), any())).thenReturn(new Sentence("Rough seas.", provider));
    }

    private void calls(int count) {
        verify(ml, times(count)).explain(anyInt(), any(), any(), any());
    }

    @Test
    void keepsAnLlmSentenceFor15MinutesPerModelAndLevel() {
        answers(LanguageProvider.ANTHROPIC);

        assertThat(service.explain(vessel(RiskLevel.HIGH, "v1"))).contains(
                new Explanation(7, "Rough seas.", LanguageProvider.ANTHROPIC, "v1", DataOrigin.SIMULATED));
        service.explain(vessel(RiskLevel.HIGH, "v1"));
        calls(1);
        service.explain(vessel(RiskLevel.MEDIUM, "v1"));
        service.explain(vessel(RiskLevel.HIGH, "v2"));
        calls(3);
        now = now.plusSeconds(15 * 60);
        service.explain(vessel(RiskLevel.HIGH, "v1"));
        calls(4);
    }

    @Test
    void doesNotKeepTemplates() {
        answers(LanguageProvider.TEMPLATE);
        service.explain(vessel(RiskLevel.HIGH, "v1"));
        service.explain(vessel(RiskLevel.HIGH, "v1"));
        calls(2);
    }

    @Test
    void usesTheMainReasonWhileMlIsDown() {
        when(ml.explain(anyInt(), any(), any(), any())).thenThrow(new MlUnavailableException("down", true));
        assertThat(service.explain(vessel(RiskLevel.HIGH, "v1"))).contains(
                new Explanation(7, "Storm", LanguageProvider.TEMPLATE, "v1", DataOrigin.SIMULATED));
    }

    @Test
    void hasNothingToExplainWithoutAScore() {
        VesselSummary summary = new VesselSummary(7, "A", 70, 100.0, null, null, DataOrigin.SIMULATED);
        assertThat(service.explain(new VesselDetail(summary, null, null, null, null, null, null, null, null, null, null))).isEmpty();
    }
}
