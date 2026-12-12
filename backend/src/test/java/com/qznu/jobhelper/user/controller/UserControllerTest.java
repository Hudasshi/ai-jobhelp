package com.qznu.jobhelper.user.controller;

import com.qznu.jobhelper.common.exception.GlobalExceptionHandler;
import com.qznu.jobhelper.common.web.UserContext;
import com.qznu.jobhelper.common.web.UserContextData;
import com.qznu.jobhelper.user.service.AuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 注销接口的控制器契约：
 * userId 只能来自登录上下文，请求体只允许再次确认用户名。
 */
class UserControllerTest {

    @AfterEach
    void clearUserContext() {
        UserContext.clear();
    }

    @Test
    void deleteOwnDataUsesAuthenticatedUserAndClientIp() throws Exception {
        AuthService authService = mock(AuthService.class);
        when(authService.deleteOwnData(42L, "alice", "10.0.0.8"))
                .thenReturn(Map.of("deleted", true));
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new UserController(authService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        UserContext.set(new UserContextData(
                42L, "alice", "Alice", "user", 1, "10.0.0.8"));

        mvc.perform(delete("/api/user/data")
                        .header("X-Forwarded-For", "10.0.0.8")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.deleted").value(true));

        verify(authService).deleteOwnData(42L, "alice", "10.0.0.8");
    }

    @Test
    void missingLoginContextReturnsUnauthorizedWithoutCallingService() throws Exception {
        AuthService authService = mock(AuthService.class);
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new UserController(authService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(delete("/api/user/data")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        verifyNoInteractions(authService);
    }
}
