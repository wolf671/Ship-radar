package com.shipradar.system.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shipradar.system.application.MlHealthPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SystemController.class)
class SystemControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MlHealthPort mlHealth;

    @Test
    void pingAnswersOk() throws Exception {
        mvc.perform(get("/api/v1/system/ping"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"ok\"}", JsonCompareMode.STRICT));
    }

    @Test
    void statusStaysOkWhenMlIsDown() throws Exception {
        when(mlHealth.isAvailable()).thenReturn(false);

        mvc.perform(get("/api/v1/system/status"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"mlAvailable\":false}", JsonCompareMode.STRICT));
    }
}
