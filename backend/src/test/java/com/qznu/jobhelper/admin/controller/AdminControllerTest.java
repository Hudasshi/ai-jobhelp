package com.qznu.jobhelper.admin.controller;

import com.qznu.jobhelper.ability.admin.controller.AdminController;
import com.qznu.jobhelper.ability.admin.dto.ConfigUpdateRequest;
import com.qznu.jobhelper.ability.admin.service.AdminService;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理端批量配置的控制器契约：业务校验失败仍返回 HTTP 200，
 * 由统一 JSON code 表达失败，避免前端把配置错误当成网络或服务器故障。
 */
class AdminControllerTest {

    @Test
    void invalidConfigBatchReturnsBusinessCode400() throws Exception {
        AdminService adminService = mock(AdminService.class);
        when(adminService.updateConfigs(any(ConfigUpdateRequest.class)))
                .thenThrow(BizException.badRequest("配置值不是合法整数"));
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new AdminController(adminService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/configs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "items": [
                                    {"configKey": "ai.timeout-ms", "configValue": "60001"},
                                    {"configKey": "ai.max-input-tokens", "configValue": "bad"}
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data").doesNotExist());

        verify(adminService).updateConfigs(any(ConfigUpdateRequest.class));
    }

    @Test
    void successfulConfigBatchReturnsUpdatedItems() throws Exception {
        AdminService adminService = mock(AdminService.class);
        when(adminService.updateConfigs(any(ConfigUpdateRequest.class)))
                .thenReturn(Map.of("items", List.of(Map.of(
                        "configKey", "quota.daily.default",
                        "configValue", "50"))));
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new AdminController(adminService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/configs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"configKey":"quota.daily.default","configValue":"50"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].configValue").value("50"));
    }
}
