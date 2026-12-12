package com.qznu.jobhelper.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.log.SystemLogService;
import com.qznu.jobhelper.task.entity.AiCallLog;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI 调用次数上限与熔断守卫。
 *
 * <p>这里读取 ai_call_log 的真实调用记录，不依赖调用方自己统计：
 * 单用户当日调用数达到 ai.circuit.max-calls 时拒绝；
 * 时间窗口内调用数至少 6 次且失败率严格大于 ai.circuit.fail-rate 时，
 * 打开 30 分钟熔断。熔断状态是单实例内存状态，重启会重新按数据库记录计算。</p>
 */
@Component
public class AiUsageGuard {

    private static final int MIN_CALLS_FOR_CIRCUIT = 6;
    private static final int CIRCUIT_OPEN_MINUTES = 30;

    private final AiCallLogMapper aiCallLogMapper;
    private final UserMapper userMapper;
    private final ConfigService configService;
    private final SystemLogService systemLogService;
    private final Clock clock;

    private final Map<Long, LocalDateTime> openUntilByUser = new ConcurrentHashMap<>();
    private final Map<Long, LocalDateTime> auditedUntilByUser = new ConcurrentHashMap<>();

    /**
     * 守卫依赖调用日志作为事实源，不维护额外的全局计数器。
     */
    public AiUsageGuard(AiCallLogMapper aiCallLogMapper,
                        UserMapper userMapper,
                        ConfigService configService,
                        SystemLogService systemLogService,
                        Clock clock) {
        this.aiCallLogMapper = aiCallLogMapper;
        this.userMapper = userMapper;
        this.configService = configService;
        this.systemLogService = systemLogService;
        this.clock = clock;
    }

    /**
     * 每次真实外部尝试前调用。被拒绝时不发起请求，也不写新的 ai_call_log。
     */
    public void assertAllowed(Long userId) {
        if (userId == null) {
            return;
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw ForbiddenException.accountInvalid();
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime todayStart = now.toLocalDate().atStartOfDay();
        long todayCalls = aiCallLogMapper.selectCount(
                new LambdaQueryWrapper<AiCallLog>()
                        .eq(AiCallLog::getUserId, userId)
                        .ge(AiCallLog::getCreatedAt, todayStart));
        int dailyLimit = user.getAiCallLimitOverride() == null
                ? configService.getInt("ai.circuit.max-calls")
                : user.getAiCallLimitOverride();
        if (todayCalls >= dailyLimit) {
            throw BizException.tooManyRequests("今日 AI 调用次数已达上限");
        }

        LocalDateTime windowStart = now.minusMinutes(configService.getInt("ai.circuit.window-min"));
        long calls = aiCallLogMapper.selectCount(
                new LambdaQueryWrapper<AiCallLog>()
                        .eq(AiCallLog::getUserId, userId)
                        .ge(AiCallLog::getCreatedAt, windowStart));
        long failures = aiCallLogMapper.selectCount(
                new LambdaQueryWrapper<AiCallLog>()
                        .eq(AiCallLog::getUserId, userId)
                        // 只有真实外部调用失败才计入熔断。本地演示响应虽然
                        // degraded=1，但没有外部故障，不应该把课堂演示熔断掉。
                        .eq(AiCallLog::getStatus, "fail")
                        .ge(AiCallLog::getCreatedAt, windowStart));

        LocalDateTime openUntil = openUntilByUser.get(userId);
        if (calls >= MIN_CALLS_FOR_CIRCUIT
                && failures * 1.0 / calls > configService.getDouble("ai.circuit.fail-rate")) {
            openUntil = now.plusMinutes(CIRCUIT_OPEN_MINUTES);
            openUntilByUser.put(userId, openUntil);
        }
        if (openUntil != null && now.isBefore(openUntil)) {
            auditOnce(userId, user, calls, failures, openUntil);
            throw BizException.tooManyRequests("AI 服务繁忙，请稍后再试");
        }
    }

    /**
     * 同一轮熔断只写一次审计，避免每次被拒请求都重复刷系统日志。
     */
    private void auditOnce(Long userId, User user, long calls, long failures,
                           LocalDateTime openUntil) {
        LocalDateTime auditedUntil = auditedUntilByUser.get(userId);
        if (auditedUntil != null && !auditedUntil.isBefore(openUntil)) {
            return;
        }
        auditedUntilByUser.put(userId, openUntil);
        systemLogService.write(userId, user.getUsername(), "circuit_break", true, null,
                "window=" + configService.getInt("ai.circuit.window-min")
                        + "m,calls=" + calls + ",failures=" + failures
                        + ",openUntil=" + openUntil);
    }
}
