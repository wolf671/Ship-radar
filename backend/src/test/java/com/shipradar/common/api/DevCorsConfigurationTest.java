package com.shipradar.common.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@ApiMocks
@ActiveProfiles("dev")
class DevCorsConfigurationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void onlyTheAngularDevServerIsAllowed() throws Exception {
        mvc.perform(get("/api/v1/ports").header("Origin", "http://localhost:4200"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        mvc.perform(get("/api/v1/ports").header("Origin", "http://evil.example")).andExpect(status().isForbidden());
    }
}
