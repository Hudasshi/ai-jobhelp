package com.qznu.jobhelper.controller;

import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.task.AiGateway;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 运行状态探测接口。
 *
 * <p>同时保留新版 /api/ping 和兼容路径 /ping。返回内容仅包含
 * 当前 AI 运行模式、模型名和是否降级，不返回 API Key 等敏感配置。</p>
 */
@RestController
public class PingController {

    private final AiGateway aiGateway;

    public PingController(AiGateway aiGateway) {
        this.aiGateway = aiGateway;
    }

    /**
     * 返回后端与 AI 运行模式，供启动自检和前端联调使用。
     *
     * @return 统一响应包装的运行状态
     */
    @GetMapping({"/api/ping", "/ping"})
    public Result<Map<String, Object>> ping() {
        return Result.ok(aiGateway.runtimeInfo());
    }
}
