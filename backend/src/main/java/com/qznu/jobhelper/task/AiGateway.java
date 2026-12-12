package com.qznu.jobhelper.task;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiCallLog;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 统一 AI 门面。
 *
 * <p>有 API Key 时通过 LangChain4j 调用 OpenAI 兼容接口；没有 Key 或显式 mock 时，
 * 使用本地演示响应，保证项目离线也能完整验收。每次调用都写元数据日志，不写正文。</p>
 */
@Slf4j
@Service
public class AiGateway {

    private final AiCallLogMapper aiCallLogMapper;
    private final ConfigService configService;
    private final QuotaService quotaService;
    private final AiUsageGuard aiUsageGuard;
    private final Clock clock;
    private final String apiKey;
    private final String baseUrl;
    private final String providerModel;
    private final String mockMode;

    /**
     * Key、Base URL 和模型名来自 application.yml；实际模型名会优先从
     * system_config 读取，以支持管理端热更新。没有 Key 时自动进入演示模式。
     */
    public AiGateway(AiCallLogMapper aiCallLogMapper,
                     ConfigService configService,
                     QuotaService quotaService,
                     AiUsageGuard aiUsageGuard,
                     Clock clock,
                     @Value("${ai.api-key:}") String apiKey,
                     @Value("${ai.base-url}") String baseUrl,
                     @Value("${ai.model}") String providerModel,
                     @Value("${ai.mock-mode:auto}") String mockMode) {
        this.aiCallLogMapper = aiCallLogMapper;
        this.configService = configService;
        this.quotaService = quotaService;
        this.aiUsageGuard = aiUsageGuard;
        this.clock = clock;
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.providerModel = providerModel;
        this.mockMode = mockMode;
    }

    /**
     * 生成文本。
     *
     * <p>纯演示模式直接返回本地结果；真实模型按 FR-35 执行
     * “初次 + 配置重试 + 固定一次简化 Prompt”。普通尝试成功返回正常结果，
     * 简化 Prompt 成功才返回 DEGRADED，全部失败则必须上抛，让任务 FAIL 并退款。</p>
     */
    public AiResponse chat(Long userId, String scene, String prompt, String operationId) {
        aiUsageGuard.assertAllowed(userId);
        String limitedPrompt = limitPrompt(prompt);

        if (shouldUseMock()) {
            long started = System.currentTimeMillis();
            String text = mockText(scene);
            // 没有 Key 或显式 always 时，返回的是本地演示内容，必须让调用方
            // 和日志都知道这不是模型结果。
            int promptTokens = estimateTokens(limitedPrompt);
            int completionTokens = estimateTokens(text);
            logCall(userId, scene, promptTokens, completionTokens,
                    (int) (System.currentTimeMillis() - started),
                    true, true, operationId);
            return new AiResponse(text, promptTokens, completionTokens, true);
        }

        OpenAiChatModel model;
        try {
            /*
             * 重试由本类显式控制：SDK 自己重试时，业务层只能看到一次最终结果，
             * 无法为每次外部请求写独立 ai_call_log。
             */
            model = OpenAiChatModel.builder()
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .modelName(configService.getString("ai.model"))
                    .timeout(Duration.ofMillis(configService.getInt("ai.timeout-ms")))
                    .maxRetries(0)
                    .build();
        } catch (RuntimeException exception) {
            log.error("构建 AI 模型客户端失败", exception);
            throw new IllegalStateException("AI 服务暂时不可用", exception);
        }

        int retryMax = Math.max(0, configService.getInt("ai.retry.max"));
        String lastFailure = "AI 调用失败";

        for (int attempt = 0; attempt <= retryMax; attempt++) {
            if (attempt > 0) {
                sleepBeforeRetry(attempt - 1);
            }
            ProviderAttempt current = callProvider(
                    userId, scene, limitedPrompt, operationId, model, false);
            if (current.success()) {
                return new AiResponse(current.text(), current.promptTokens(),
                        current.completionTokens(), false);
            }
            lastFailure = current.failureMessage();
        }

        /*
         * FR-35 的固定降级尝试：只简化一次 Prompt。成功时业务结果可继续，
         * 但必须标记 degraded；失败时连同前面的外部错误一起上抛。
         */
        ProviderAttempt simplified = callProvider(
                userId, scene, simplifyPrompt(limitedPrompt), operationId, model, true);
        if (simplified.success()) {
            return new AiResponse(simplified.text(), simplified.promptTokens(),
                    simplified.completionTokens(), true);
        }
        log.error("AI 全部尝试失败 scene={} operationId={} lastFailure={}",
                scene, operationId, simplified.failureMessage());
        throw new IllegalStateException("AI 服务暂时不可用：" + lastFailure);
    }

    /**
     * 执行一次真实外部请求并立即写一条调用日志。
     * 失败不在这里抛出，由 chat 决定是否重试/简化/最终上抛。
     */
    private ProviderAttempt callProvider(Long userId, String scene, String prompt,
                                         String operationId, OpenAiChatModel model,
                                         boolean simplified) {
        // 熔断/日上限拒绝时没有真正发请求，不得写新的调用日志。
        aiUsageGuard.assertAllowed(userId);
        long started = System.currentTimeMillis();
        int promptTokens = estimateTokens(prompt);
        try {
            String text = model.chat(prompt);
            if (text == null || text.isBlank()) {
                throw new IllegalStateException("AI 返回空内容");
            }
            int completionTokens = estimateTokens(text);
            logCall(userId, scene, promptTokens, completionTokens,
                    (int) (System.currentTimeMillis() - started),
                    true, simplified, operationId);
            return ProviderAttempt.succeeded(text, promptTokens, completionTokens);
        } catch (RuntimeException exception) {
            logCall(userId, scene, promptTokens, 0,
                    (int) (System.currentTimeMillis() - started),
                    false, false, operationId);
            log.warn("AI 外部尝试失败 scene={} operationId={} simplified={}",
                    scene, operationId, simplified, exception);
            String message = exception.getMessage();
            return ProviderAttempt.failed(message == null || message.isBlank()
                    ? exception.getClass().getSimpleName() : message);
        }
    }

    /**
     * 简化 Prompt 只保留“只输出 JSON”的约束和原始任务尾部。
     * 不拼接完整长篇说明，避免降级请求仍然超长或结构过复杂。
     */
    private String simplifyPrompt(String prompt) {
        String text = prompt == null ? "" : prompt;
        int keep = Math.min(3000, Math.max(800, text.length() / 2));
        int start = Math.max(0, text.length() - keep);
        return "请只输出符合要求的合法 JSON，不要输出任何解释。\n"
                + text.substring(start);
    }

    /** 指数退避 1s/2s/4s；被中断时恢复中断标记并终止本次调用。 */
    private void sleepBeforeRetry(int retryIndex) {
        long delay = 1000L << Math.min(retryIndex, 2);
        try {
            Thread.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI 重试等待被中断", exception);
        }
    }

    private record ProviderAttempt(boolean success, String text,
                                   int promptTokens, int completionTokens,
                                   String failureMessage) {
        static ProviderAttempt succeeded(String text, int promptTokens, int completionTokens) {
            return new ProviderAttempt(true, text, promptTokens, completionTokens, null);
        }

        static ProviderAttempt failed(String message) {
            return new ProviderAttempt(false, null, 0, 0, message);
        }
    }

    /**
     * 同步场景（JD 解析、逐题点评）也需要记录调用元数据。
     */
    public void logSynchronousCall(Long userId, String scene, int promptTokens,
                                   int completionTokens, long durationMs,
                                   boolean success, boolean degraded, String operationId) {
        logCall(userId, scene, promptTokens, completionTokens, (int) durationMs,
                success, degraded, operationId);
    }

    /**
     * 异步任务场景的 AI 调用日志入口。
     *
     * <p>quotaDate/generation 参数保留在签名中，用于与配额凭证对齐；
     * 当前日志镜像由 operationId 关联，不单独写入这两个字段。</p>
     */
    public void logTaskCall(Long userId, String scene, String operationId,
                            int promptTokens, int completionTokens,
                            long durationMs, boolean success, boolean degraded,
                            LocalDateTime quotaDate, Long generation) {
        logCall(userId, scene, promptTokens, completionTokens, (int) durationMs,
                success, degraded, operationId);
    }

    private boolean shouldUseMock() {
        return "always".equalsIgnoreCase(mockMode)
                || apiKey == null
                || apiKey.isBlank();
    }

    private String mockText(String scene) {
        return switch (scene) {
            case "resume_parse" -> "已启用本地演示解析，系统将从简历文本中提取教育与经历条目。";
            case "resume_generate" -> "已启用本地演示生成，系统将按岗位重点重排能力条目。";
            case "diagnose" -> "已启用本地演示诊断，系统将按技能、项目、教育、表达四个维度评分。";
            case "jd_parse" -> "已启用本地演示 JD 解析。";
            case "interview_gen" -> "已启用本地演示面试出题。";
            case "interview_feedback" -> "已启用本地演示逐题点评。";
            default -> "本地演示模式响应";
        };
    }

    private void logCall(Long userId, String scene, int promptTokens,
                         int completionTokens, int durationMs, boolean success,
                         boolean degraded, String operationId) {
        try {
            AiCallLog logRow = new AiCallLog();
            logRow.setUserId(userId);
            logRow.setScene(scene);
            logRow.setModel(configService.getString("ai.model"));
            logRow.setPromptTokens(promptTokens);
            logRow.setCompletionTokens(completionTokens);
            logRow.setDurationMs(Math.max(durationMs, 0));
            logRow.setStatus(success ? "success" : "fail");
            logRow.setDegraded(degraded ? 1 : 0);
            BigDecimal cost = configService.getDecimal("ai.price.input")
                    .multiply(BigDecimal.valueOf(promptTokens))
                    .add(configService.getDecimal("ai.price.output")
                            .multiply(BigDecimal.valueOf(completionTokens)));
            logRow.setCostEstimate(cost);
            logRow.setOperationId(operationId);
            /*
             * ai_call_log 的配额字段只做“同值镜像”，不能按当前时间重新猜。
             * 跨午夜或管理员重置代次后，仍要显示原始扣费日期/代次和真实状态。
             */
            QuotaService.QuotaCharge charge = quotaService.findCharge(operationId);
            if (charge != null) {
                logRow.setQuotaDate(charge.quotaDate());
                logRow.setQuotaGeneration(charge.quotaGeneration());
                logRow.setQuotaState(charge.state().toLowerCase(Locale.ROOT));
            }
            logRow.setCreatedAt(LocalDateTime.now(clock));
            aiCallLogMapper.insert(logRow);
        } catch (Exception exception) {
            log.error("写 AI 调用日志失败", exception);
        }
    }

    private int estimateTokens(String text) {
        if (text == null) {
            return 0;
        }
        // 中文场景用字符数近似 token，日志只用于趋势展示，不参与计费。
        return Math.max(1, text.length() / 3);
    }

    /**
     * ai.max-input-tokens 是治理配置，不能只展示不生效。
     * 按“中文约 3 个字符≈1 token”的保守估算裁剪，避免把超长 JD/简历直接送给模型。
     */
    private String limitPrompt(String prompt) {
        if (prompt == null) {
            return "";
        }
        int maxTokens = configService.getInt("ai.max-input-tokens");
        int maxChars = Math.max(300, maxTokens * 3);
        if (prompt.length() <= maxChars) {
            return prompt;
        }
        log.warn("AI Prompt 超过 ai.max-input-tokens 限制，已截断 length={} maxChars={}",
                prompt.length(), maxChars);
        return prompt.substring(0, maxChars);
    }

    /**
     * 返回当前实际使用的模型标识。
     *
     * <p>数据库配置优先于环境变量；两者都为空时返回 provider 默认模型，
     * 保证运行态提示和调用日志能记录一个稳定的名称。</p>
     *
     * @return 对外展示和日志记录用的模型名
     */
    public String configuredModel() {
        String dbModel = configService.getString("ai.model");
        return dbModel == null || dbModel.isBlank() ? providerModel : dbModel;
    }

    /**
     * 前端运行态提示使用。只暴露“模式/模型/是否演示”，不暴露 Key、Base URL
     * 或任何 Prompt 信息。
     */
    public Map<String, Object> runtimeInfo() {
        boolean demo = shouldUseMock();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("mode", demo ? "demo" : "real");
        info.put("model", configuredModel());
        info.put("degraded", demo);
        return info;
    }

    /**
     * 退款成功后把对应 AI 日志镜像为 refunded。失败只记 ERROR，不影响
     * 已经完成的 Redis 退款和任务状态；这不是计费事实源。
     */
    public void markQuotaRefunded(String operationId) {
        if (operationId == null || operationId.isBlank()) {
            return;
        }
        try {
            aiCallLogMapper.update(null, new LambdaUpdateWrapper<AiCallLog>()
                    .eq(AiCallLog::getOperationId, operationId)
                    .set(AiCallLog::getQuotaState, "refunded"));
        } catch (RuntimeException exception) {
            log.error("镜像 AI 日志退款状态失败 operationId={}", operationId, exception);
        }
    }

    public record AiResponse(String text, int promptTokens,
                             int completionTokens, boolean degraded) {
    }
}
