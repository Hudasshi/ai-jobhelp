package com.qznu.jobhelper.support.quota;

import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 配额服务在 Redis 正常时必须保持 operationId 幂等、代次隔离和真实用量语义。
 *
 * <p>这里不依赖本机 Redis：用内存脚本替身复现服务端 Lua 的关键读写顺序，
 * 因而测试可以在任何环境稳定运行。Redis 故障场景由
 * {@link QuotaFailureReviewTest} 单独验证。</p>
 */
class QuotaServiceTest {

    @Test
    void sameOperationIdChargesOnceAndRefundsOnce() {
        QuotaService service = service(limitOneUser());

        QuotaService.QuotaCharge first = service.deduct(1L, "op-a", "diagnose");
        QuotaService.QuotaCharge replay = service.deduct(1L, "op-a", "diagnose");

        assertThat(replay).isEqualTo(first);
        assertThat(first.state()).isEqualTo("CHARGED");
        assertThatThrownBy(() -> service.deduct(1L, "op-b", "diagnose"))
                .isInstanceOfSatisfying(BizException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(422));

        assertThat(service.refund(1L, "op-a", "diagnose"))
                .isEqualTo(QuotaService.RefundStatus.REFUNDED);
        assertThat(service.refund(1L, "op-a", "diagnose"))
                .isEqualTo(QuotaService.RefundStatus.ALREADY_REFUNDED);
        assertThat(service.remaining(1L).quotaUsed()).isZero();
    }

    @Test
    void voucherReadFailureAfterLuaSuccessMustNotReportChargeAsFailed() {
        User user = limitOneUser();
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectById(1L)).thenReturn(user);
        ConfigService configService = mock(ConfigService.class);
        when(configService.getInt("quota.daily.default")).thenReturn(2);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);
        HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
        when(redis.opsForHash()).thenReturn(hashOps);
        when(hashOps.entries(any(String.class)))
                .thenThrow(new DataAccessResourceFailureException("voucher read failed"));
        QuotaService service = new QuotaService(redis, userMapper, configService,
                Clock.fixed(Instant.parse("2026-11-08T00:00:00Z"), ZoneId.of("Asia/Shanghai")));

        QuotaService.QuotaCharge charge = service.deduct(1L, "op-after-lua", "diagnose");

        assertThat(charge).isEqualTo(new QuotaService.QuotaCharge(
                "op-after-lua", 1L, service.today(), 0L, "diagnose", "CHARGED"));
    }

    @Test
    void quotaGenerationSeparatesCounters() {
        User user = limitTwoUser();
        QuotaService service = service(user);

        service.deduct(1L, "op-gen-0", "diagnose");
        assertThat(service.remaining(1L).quotaUsed()).isEqualTo(1);

        user.setQuotaGeneration(1L);
        assertThat(service.remaining(1L).quotaUsed()).isZero();

        service.deduct(1L, "op-gen-1", "diagnose");
        assertThat(service.remaining(1L).quotaUsed()).isEqualTo(1);
        // 旧代次凭证仍按原代次退款，不影响新代次计数。
        assertThat(service.refund(1L, "op-gen-0", "diagnose"))
                .isEqualTo(QuotaService.RefundStatus.REFUNDED);
        assertThat(service.remaining(1L).quotaUsed()).isEqualTo(1);
    }

    @Test
    void loweringLimitKeepsActualUsedCount() {
        User user = limitTwoUser();
        QuotaService service = service(user);

        service.deduct(1L, "op-limit-1", "diagnose");
        service.deduct(1L, "op-limit-2", "diagnose");
        user.setQuotaOverride(1);

        QuotaService.QuotaSnapshot snapshot = service.remaining(1L);

        assertThat(snapshot.quotaUsed()).isEqualTo(2);
        assertThat(snapshot.quotaLimit()).isEqualTo(1);
        assertThat(snapshot.remaining()).isZero();
    }

    private QuotaService service(User user) {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectById(1L)).thenReturn(user);
        ConfigService configService = mock(ConfigService.class);
        when(configService.getInt("quota.daily.default")).thenReturn(2);
        StringRedisTemplate redis = new RedisScriptFake().template();
        Clock clock = Clock.fixed(
                Instant.parse("2026-11-08T00:00:00Z"), ZoneId.of("Asia/Shanghai"));
        return new QuotaService(redis, userMapper, configService, clock);
    }

    private User limitOneUser() {
        User user = new User();
        user.setId(1L);
        user.setStatus(1);
        user.setDeleted(0);
        user.setQuotaGeneration(0L);
        user.setQuotaOverride(1);
        return user;
    }

    private User limitTwoUser() {
        User user = new User();
        user.setId(1L);
        user.setStatus(1);
        user.setDeleted(0);
        user.setQuotaGeneration(0L);
        return user;
    }

    /**
     * 只实现 QuotaService 使用到的 Redis 命令和两段脚本语义。
     *
     * <p>这比用默认 Mockito 返回值更接近真实 Redis：扣费会写计数器和凭证，
     * 退款会按凭证保存的原始日期/代次回滚；测试不会把“未 stub 导致 null”
     * 误当成降级路径。</p>
     */
    private static final class RedisScriptFake {

        private final Map<String, Long> counters = new HashMap<>();
        private final Map<String, Map<Object, Object>> vouchers = new HashMap<>();

        @SuppressWarnings("unchecked")
        private StringRedisTemplate template() {
            StringRedisTemplate template = mock(StringRedisTemplate.class);
            HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
            ValueOperations<String, String> valueOps = mock(ValueOperations.class);
            when(template.opsForHash()).thenReturn(hashOps);
            when(template.opsForValue()).thenReturn(valueOps);

            when(hashOps.entries(any(String.class))).thenAnswer(invocation -> {
                String key = invocation.getArgument(0);
                return new HashMap<>(vouchers.getOrDefault(key, Map.of()));
            });
            when(valueOps.get(any(String.class))).thenAnswer(invocation -> {
                Long value = counters.get(invocation.<String>getArgument(0));
                return value == null ? null : String.valueOf(value);
            });

            when(template.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                    .thenAnswer(invocation -> {
                        Object[] allArguments = invocation.getArguments();
                        return execute(
                                invocation.<RedisScript<Long>>getArgument(0),
                                invocation.<List<String>>getArgument(1),
                                Arrays.copyOfRange(allArguments, 2, allArguments.length));
                    });
            return template;
        }

        private Long execute(RedisScript<Long> script, List<String> keys, Object[] args) {
            String lua = script.getScriptAsString();
            if (lua != null && lua.contains("INCR")) {
                return deduct(keys.get(0), keys.get(1), args);
            }
            if (lua != null && lua.contains("DECR")) {
                return refund(keys.get(0), keys.get(1));
            }
            throw new IllegalStateException("测试替身不认识的 Redis 脚本");
        }

        /** 对应 DEDUCT_SCRIPT：状态冲突、额度检查和原子计数写回。 */
        private Long deduct(String counterKey, String voucherKey, Object[] args) {
            Map<Object, Object> voucher = vouchers.get(voucherKey);
            if (voucher != null) {
                String state = String.valueOf(voucher.get("state"));
                if ("CHARGED".equals(state)) {
                    boolean sameContext = String.valueOf(args[2]).equals(voucher.get("userId"))
                            && String.valueOf(args[3]).equals(voucher.get("quotaDate"))
                            && String.valueOf(args[4]).equals(voucher.get("quotaGeneration"))
                            && String.valueOf(args[5]).equals(voucher.get("scene"));
                    return sameContext ? 1L : -4L;
                }
                if ("REFUNDED".equals(state)) {
                    return -2L;
                }
                if ("STALE".equals(state)) {
                    return -3L;
                }
            }

            long used = counters.getOrDefault(counterKey, 0L);
            long limit = Long.parseLong(String.valueOf(args[0]));
            if (used >= limit) {
                return -1L;
            }
            long current = used + 1;
            counters.put(counterKey, current);
            Map<Object, Object> created = new HashMap<>();
            created.put("state", "CHARGED");
            created.put("userId", String.valueOf(args[2]));
            created.put("quotaDate", String.valueOf(args[3]));
            created.put("quotaGeneration", String.valueOf(args[4]));
            created.put("scene", String.valueOf(args[5]));
            vouchers.put(voucherKey, created);
            return current;
        }

        /** 对应 REFUND_SCRIPT：只允许退一次，并按凭证记录的原代次扣回。 */
        private Long refund(String counterKey, String voucherKey) {
            Map<Object, Object> voucher = vouchers.get(voucherKey);
            if (voucher == null) {
                return -1L;
            }
            String state = String.valueOf(voucher.get("state"));
            if ("REFUNDED".equals(state)) {
                return 0L;
            }
            if ("STALE".equals(state)) {
                return -3L;
            }
            if (!"CHARGED".equals(state)) {
                return -2L;
            }
            long used = counters.getOrDefault(counterKey, 0L);
            if (used <= 0) {
                voucher.put("state", "STALE");
                return -3L;
            }
            counters.put(counterKey, used - 1);
            voucher.put("state", "REFUNDED");
            return 1L;
        }
    }
}
