package com.shipradar.common.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shipradar.ask.api.AskAnswer;
import com.shipradar.ask.application.AskService;
import com.shipradar.ask.application.AskService.NoAnswerException;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.api.LanguageProvider;
import com.shipradar.vessel.api.Explanation;
import com.shipradar.vessel.api.VesselDetail;
import com.shipradar.vessel.application.ExplanationService;
import com.shipradar.vessel.application.VesselQueries;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@ApiMocks
class LanguageControllersTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AskService asks;

    @Autowired
    private VesselQueries vessels;

    @Autowired
    private ExplanationService explanations;

    private ResultActions ask(String body) throws Exception {
        return mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void answersAQuestion() throws Exception {
        when(asks.ask("Which?")).thenReturn(new AskAnswer("Which?", "SELECT 1", "One.", List.of("a", "b"),
                List.of(Arrays.asList("x", null)), false, List.of(DataOrigin.SIMULATED), LanguageProvider.TEMPLATE));

        ask("{\"question\": \"Which?\"}").andExpect(status().isOk()).andExpect(content().json("""
                {"question": "Which?", "sql": "SELECT 1", "explanation": "One.", "columns": ["a", "b"],
                 "rows": [["x", null]], "truncated": false, "dataOrigins": ["SIMULATED"], "provider": "template"}"""));
    }

    @Test
    void saysWhyThereIsNoAnswer() throws Exception {
        when(asks.ask("a")).thenThrow(new NoAnswerException("Refused", false));
        when(asks.ask("b")).thenThrow(new NoAnswerException("Down", true));

        ask("{\"question\": \"a\"}").andExpect(status().is(422)).andExpect(jsonPath("$.detail").value("Refused"));
        ask("{\"question\": \"b\"}").andExpect(status().is(503)).andExpect(jsonPath("$.detail").value("Down"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"question\": \" \"}", "", "LONG"})
    void refusesInvalidQuestions(String body) throws Exception {
        ask(body.equals("LONG") ? "{\"question\": \"" + "x".repeat(501) + "\"}" : body).andExpect(status().isBadRequest());
        verifyNoInteractions(asks);
    }

    @Test
    void explainsAScore() throws Exception {
        VesselDetail vessel = new VesselDetail(null, null, null, null, null, null, null, null, null, null, null);
        when(vessels.detail(7)).thenReturn(Optional.of(vessel));
        when(explanations.explain(any())).thenReturn(Optional.of(
                new Explanation(7, "Rough seas.", LanguageProvider.ANTHROPIC, "v1", DataOrigin.SIMULATED)));

        mvc.perform(get("/api/v1/vessels/7/explanation")).andExpect(status().isOk()).andExpect(content().json("""
                {"mmsi": 7, "explanation": "Rough seas.", "provider": "anthropic", "modelVersion": "v1",
                 "dataOrigin": "SIMULATED"}"""));

        when(explanations.explain(any())).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/vessels/7/explanation")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/vessels/8/explanation")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/vessels/0/explanation")).andExpect(status().isBadRequest());
    }
}
