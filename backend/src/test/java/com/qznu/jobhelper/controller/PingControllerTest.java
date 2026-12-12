package com.qznu.jobhelper.controller;

import com.qznu.jobhelper.task.AiGateway;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PingControllerTest {

    @Test
    void pingExposesAiRuntimeModeWithoutSecrets() throws Exception {
        AiGateway aiGateway = mock(AiGateway.class);
        when(aiGateway.runtimeInfo()).thenReturn(Map.of(
                "mode", "demo",
                "model", "deepseek-chat",
                "degraded", true
        ));
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new PingController(aiGateway))
                .build();

        mvc.perform(get("/api/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.mode").value("demo"))
                .andExpect(jsonPath("$.data.model").value("deepseek-chat"))
                .andExpect(jsonPath("$.data.apiKey").doesNotExist());
    }

    @Test
    void legacyPingPathStillWorks() throws Exception {
        AiGateway aiGateway = mock(AiGateway.class);
        when(aiGateway.runtimeInfo()).thenReturn(Map.of(
                "mode", "real",
                "model", "deepseek-chat",
                "degraded", false
        ));
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new PingController(aiGateway))
                .build();

        mvc.perform(get("/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("real"));
    }
}
