package com.qznu.jobhelper.support.quota;

import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 显式运行 -Dtest=QuotaRedisReviewIT；只连本次复查专用 6389，不允许清空 Redis。 */
class QuotaRedisReviewIT {
    private LettuceConnectionFactory connections;
    private StringRedisTemplate redis;
    private User user;
    private UserMapper users;
    private final List<String> ownedKeys = new ArrayList<>();

    @BeforeEach
    void connectToIsolatedRedis() {
        assertThat(System.getenv("JOBHELPER_REVIEW_SCHEMA")).startsWith("ai_jobs_review_");
        assertThat(System.getenv("REDIS_HOST")).isEqualTo("127.0.0.1");
        assertThat(System.getenv("REDIS_PORT")).isEqualTo("6389");
        connections = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1", 6389));
        connections.afterPropertiesSet();
        redis = new StringRedisTemplate(connections);
        assertThat(redis.getConnectionFactory().getConnection().ping()).isEqualTo("PONG");
        user = new User();
        user.setId(900000000L + Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 900000000L));
        user.setStatus(1);
        user.setDeleted(0);
        user.setQuotaGeneration(0L);
        user.setQuotaOverride(3);
        users = mock(UserMapper.class);
        when(users.selectById(user.getId())).thenReturn(user);
    }

    @AfterEach
    void removeOnlyOwnedKeys() {
        if (redis != null && !ownedKeys.isEmpty()) redis.delete(ownedKeys);
        if (connections != null) connections.destroy();
    }

    @Test
    void concurrentDistinctOperationsCannotExceedLimit() throws Exception {
        QuotaService service = serviceAt("2026-11-09T03:00:00Z");
        ownedKeys.add("quota:" + user.getId() + ":20261109:0");
        List<Callable<Boolean>> attempts = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            String operation = ownOperation();
            attempts.add(() -> {
                try {
                    service.deduct(user.getId(), operation, "diagnose");
                    return true;
                } catch (BizException exception) {
                    assertThat(exception.getCode()).isEqualTo(422);
                    return false;
                }
            });
        }
        var workers = Executors.newFixedThreadPool(8);
        try {
            int accepted = 0;
            for (var result : workers.invokeAll(attempts)) if (result.get()) accepted++;
            assertThat(accepted).isEqualTo(3);
        } finally {
            workers.shutdownNow();
        }
        assertThat(service.remaining(user.getId()).quotaUsed()).isEqualTo(3);
    }

    @Test
    void replayRefundAndGenerationUseOriginalVoucher() {
        QuotaService service = serviceAt("2026-11-09T03:00:00Z");
        String operation = ownOperation();
        ownedKeys.add("quota:" + user.getId() + ":20261109:0");
        ownedKeys.add("quota:" + user.getId() + ":20261109:1");
        service.deduct(user.getId(), operation, "diagnose");
        service.deduct(user.getId(), operation, "diagnose");
        assertThat(service.remaining(user.getId()).quotaUsed()).isEqualTo(1);
        user.setQuotaGeneration(1L);
        service.deduct(user.getId(), ownOperation(), "diagnose");
        assertThatThrownBy(() -> service.deduct(user.getId(), operation, "diagnose"))
                .isInstanceOf(BizException.class);
        assertThat(service.refund(user.getId(), operation, "diagnose"))
                .isEqualTo(QuotaService.RefundStatus.REFUNDED);
        assertThat(service.refund(user.getId(), operation, "diagnose"))
                .isEqualTo(QuotaService.RefundStatus.ALREADY_REFUNDED);
        assertThat(service.remaining(user.getId()).quotaUsed()).isEqualTo(1);
    }

    @Test
    void refundAfterMidnightDoesNotDebitNewDay() {
        QuotaService yesterday = serviceAt("2026-11-09T15:59:00Z");
        QuotaService tomorrow = serviceAt("2026-11-09T16:01:00Z");
        String oldOperation = ownOperation();
        ownedKeys.add("quota:" + user.getId() + ":20261109:0");
        ownedKeys.add("quota:" + user.getId() + ":20261110:0");
        yesterday.deduct(user.getId(), oldOperation, "diagnose");
        tomorrow.deduct(user.getId(), ownOperation(), "diagnose");
        tomorrow.refund(user.getId(), oldOperation, "diagnose");
        assertThat(yesterday.remaining(user.getId()).quotaUsed()).isZero();
        assertThat(tomorrow.remaining(user.getId()).quotaUsed()).isEqualTo(1);
    }

    private String ownOperation() {
        String operation = "review-" + UUID.randomUUID();
        ownedKeys.add("quota:op:" + operation);
        return operation;
    }

    private QuotaService serviceAt(String instant) {
        return new QuotaService(redis, users, mock(ConfigService.class),
                Clock.fixed(Instant.parse(instant), ZoneId.of("Asia/Shanghai")));
    }
}
