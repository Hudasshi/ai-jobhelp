package com.qznu.jobhelper.support.quota;

import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 每日 AI 配额服务。
 *
 * <p>配额不只是一个 Redis 计数器：每次扣费还会写入
 * {@code quota:op:{operationId}} 凭证，记录用户、日期、代次和场景。
 * 这样网络重试、任务重复结算、跨午夜退款和管理员重置配额都能做到幂等。</p>
 *
 * <p>Redis 正常时使用 Lua 保证“检查上限 + 扣减 + 写凭证”原子完成。
 * Redis 不可用时必须 fail-closed：无法确认计数结果就拒绝 AI 操作，
 * 不在进程内另建一套会丢失、无法跨实例共享的计数。</p>
 */
@Slf4j
@Service
public class QuotaService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    private static final long VOUCHER_TTL_SECONDS = 7L * 24 * 60 * 60;

    /**
     * KEYS[1] = 当日计数 key，KEYS[2] = 操作凭证 key。
     * 返回值：正数=当前用量，-1=配额耗尽，-2=凭证已退款，-3=凭证过期，-4=凭证上下文冲突。
     */
    private static final DefaultRedisScript<Long> DEDUCT_SCRIPT = new DefaultRedisScript<>("""
            local state = redis.call('HGET', KEYS[2], 'state')
            if state == 'CHARGED' then
                local oldUser = redis.call('HGET', KEYS[2], 'userId')
                local oldDate = redis.call('HGET', KEYS[2], 'quotaDate')
                local oldGeneration = redis.call('HGET', KEYS[2], 'quotaGeneration')
                local oldScene = redis.call('HGET', KEYS[2], 'scene')
                if oldUser ~= ARGV[3] or oldDate ~= ARGV[4]
                   or oldGeneration ~= ARGV[5] or oldScene ~= ARGV[6] then
                    return -4
                end
                return 1
            end
            if state == 'REFUNDED' then
                return -2
            end
            if state == 'STALE' then
                return -3
            end
            local used = tonumber(redis.call('GET', KEYS[1]) or '0')
            local limit = tonumber(ARGV[1])
            if used >= limit then
                return -1
            end
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[2])
            end
            redis.call('HSET', KEYS[2],
                'state', 'CHARGED',
                'userId', ARGV[3],
                'quotaDate', ARGV[4],
                'quotaGeneration', ARGV[5],
                'scene', ARGV[6])
            redis.call('EXPIRE', KEYS[2], ARGV[7])
            return current
            """, Long.class);

    /**
     * KEYS[1] = 原始扣费日/代次对应的计数 key，KEYS[2] = 操作凭证 key。
     * 返回值：1=退款成功，0=已经退过，-1=凭证不存在，-2=凭证状态异常，-3=凭证已过期/计数已消失。
     */
    private static final DefaultRedisScript<Long> REFUND_SCRIPT = new DefaultRedisScript<>("""
            local state = redis.call('HGET', KEYS[2], 'state')
            if not state then
                return -1
            end
            if state == 'REFUNDED' then
                return 0
            end
            if state == 'STALE' then
                return -3
            end
            if state ~= 'CHARGED' then
                return -2
            end
            local used = tonumber(redis.call('GET', KEYS[1]) or '0')
            if used <= 0 then
                redis.call('HSET', KEYS[2], 'state', 'STALE')
                return -3
            end
            redis.call('DECR', KEYS[1])
            redis.call('HSET', KEYS[2], 'state', 'REFUNDED')
            return 1
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final UserMapper userMapper;
    private final ConfigService configService;
    private final Clock clock;

    /**
     * @param redisTemplate Redis 原子脚本执行器
     * @param userMapper     读取用户配额覆盖值和当前代次
     * @param configService  读取系统默认每日额度
     * @param clock          统一自然日时间源
     */
    public QuotaService(StringRedisTemplate redisTemplate,
                        UserMapper userMapper,
                        ConfigService configService,
                        Clock clock) {
        this.redisTemplate = redisTemplate;
        this.userMapper = userMapper;
        this.configService = configService;
        this.clock = clock;
    }

    /**
     * 返回今日配额快照。
     *
     * <p>已用次数是事实数据，不做 min(used, limit) 截断；上限降低后仍显示真实用量，
     * 剩余额度则保证不小于 0。</p>
     */
    public QuotaSnapshot remaining(Long userId) {
        int limit = limitFor(userId);
        /*
         * 已用次数是事实数据，即使管理员把上限降到已用次数以下，也要保留真实值。
         * 例如已用 20、上限改为 10，应显示 20 / 10、剩余 0，而不是伪装成 10 / 10。
         */
        int used = Math.max(readUsed(userId), 0);
        return new QuotaSnapshot(used, limit, Math.max(limit - used, 0));
    }

    /**
     * 扣一次配额。operationId 是业务幂等键：
     * 异步任务使用 taskId，同步点评使用 requestId，JD 解析使用 UUID。
     */
    public QuotaCharge deduct(Long userId, String operationId, String scene) {
        if (operationId == null || operationId.isBlank()) {
            throw new IllegalArgumentException("operationId 不能为空");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw ForbiddenException.accountInvalid();
        }

        LocalDate date = today();
        long generation = user.getQuotaGeneration() == null ? 0L : user.getQuotaGeneration();
        String counterKey = key(userId, date, generation);
        String voucherKey = voucherKey(operationId);
        String sceneName = scene == null || scene.isBlank() ? "unknown" : scene;
        int limit = user.getQuotaOverride() == null
                ? configService.getInt("quota.daily.default")
                : user.getQuotaOverride();

        try {
            Long result = redisTemplate.execute(
                    DEDUCT_SCRIPT,
                    List.of(counterKey, voucherKey),
                    String.valueOf(limit),
                    String.valueOf(secondsUntilTomorrow()),
                    String.valueOf(userId),
                    date.toString(),
                    String.valueOf(generation),
                    sceneName,
                    String.valueOf(VOUCHER_TTL_SECONDS)
            );
            if (result == null) {
                throw new IllegalStateException("Redis 配额脚本返回空值");
            }
            if (result == -1) {
                throw BizException.quotaExceeded("今日 AI 配额已用完");
            }
            if (result == -2) {
                throw BizException.conflict("该操作已经退款，不能重复扣费");
            }
            if (result == -3) {
                throw BizException.conflict("该操作的配额凭证已过期");
            }
            if (result == -4) {
                throw BizException.conflict("配额操作凭证上下文冲突");
            }
            /*
             * Lua 已经原子写完计数和凭证，返回值也已经确认成功。
             * 这里不能再用一次 Redis 读来“确认”凭证：如果扣费成功后网络恰好断开，
             * 第二次读失败会让业务误判为扣费失败，留下“已扣费但任务未创建”的脏账。
             * userId/date/generation/scene 都是发起扣费时已经确定的上下文，
             * 直接用它们构造成功凭证，既准确又少一次网络依赖。
             */
            return new QuotaCharge(operationId, userId, date, generation, sceneName, "CHARGED");
        } catch (BizException exception) {
            throw exception;
        } catch (Exception redisException) {
            /*
             * FR-5 明确规定：Redis 不可用时不得放行 AI 操作。这里不能返回内存
             * CHARGED 凭证，否则用户会绕开真实配额，且多实例/重启后计数不一致。
             */
            log.error("Redis 配额服务不可用，拒绝 AI 操作 userId={} scene={}",
                    userId, sceneName, redisException);
            throw BizException.business("AI 服务暂时不可用，请稍后重试");
        }
    }

    /**
     * 按操作凭证退款。退款使用扣费时保存的日期和代次，而不是当前时间/当前代次。
     */
    public RefundStatus refund(Long userId, String operationId, String scene) {
        if (operationId == null || operationId.isBlank()) {
            return RefundStatus.NO_VOUCHER;
        }
        QuotaCharge charge = findCharge(operationId);
        if (charge == null) {
            return RefundStatus.NO_VOUCHER;
        }
        if (!userId.equals(charge.userId())
                || (scene != null && !scene.isBlank() && !scene.equals(charge.scene()))) {
            return RefundStatus.CONFLICT;
        }

        String counterKey = key(charge.userId(), charge.quotaDate(), charge.quotaGeneration());
        String voucherKey = voucherKey(operationId);
        try {
            Long result = redisTemplate.execute(REFUND_SCRIPT, List.of(counterKey, voucherKey));
            if (result == null) {
                return RefundStatus.CONFLICT;
            }
            return switch (result.intValue()) {
                case 1 -> RefundStatus.REFUNDED;
                case 0 -> RefundStatus.ALREADY_REFUNDED;
                case -3 -> RefundStatus.STALE;
                case -1 -> RefundStatus.NO_VOUCHER;
                default -> RefundStatus.CONFLICT;
            };
        } catch (Exception redisException) {
            /*
             * 退款是否成功必须以 Redis 原凭证为准。异常时返回 UNAVAILABLE，
             * 让任务保留 charged/refunded=0，交给补偿扫描重试。
             */
            log.error("Redis 配额退款暂时不可用 operationId={}", operationId, redisException);
            return RefundStatus.UNAVAILABLE;
        }
    }

    /**
     * 查询原始扣费快照。任务恢复、注销和重复退款都必须走这里。
     */
    public QuotaCharge findCharge(String operationId) {
        if (operationId == null || operationId.isBlank()) {
            return null;
        }
        try {
            QuotaCharge charge = findChargeFromRedis(operationId);
            if (charge != null) {
                return charge;
            }
        } catch (Exception exception) {
            log.warn("读取配额凭证失败 operationId={}", operationId, exception);
        }
        return null;
    }

    /**
     * 仅在账号注销等需要彻底清理计数的维护场景调用。
     * 管理员修改每日上限不能调用本方法，否则会丢失用户当天已用次数。
     */
    public void resetToday(Long userId) {
        User user = userMapper.selectAnyById(userId);
        long generation = user == null || user.getQuotaGeneration() == null
                ? 0L : user.getQuotaGeneration();
        String counterKey = key(userId, today(), generation);
        try {
            redisTemplate.delete(counterKey);
        } catch (Exception exception) {
            log.error("清理用户当日配额计数失败 userId={} key={}", userId, counterKey, exception);
        }
    }

    /**
     * 解析用户实际每日上限：个人覆盖值优先，否则读取系统默认配置。
     * 每次实时读取，保证管理端修改后下一次请求立即生效。
     */
    public int limitFor(Long userId) {
        User user = userMapper.selectById(userId);
        if (user != null && user.getQuotaOverride() != null) {
            return user.getQuotaOverride();
        }
        return configService.getInt("quota.daily.default");
    }

    /** 返回配额口径下的“今天”，由注入的 Clock 决定时区。 */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** 从 Redis Hash 凭证中恢复原始扣费上下文。 */
    private QuotaCharge findChargeFromRedis(String operationId) {
        Map<Object, Object> values = redisTemplate.opsForHash().entries(voucherKey(operationId));
        if (values == null || values.isEmpty()) {
            return null;
        }
        Object state = values.get("state");
        Object userId = values.get("userId");
        Object quotaDate = values.get("quotaDate");
        Object generation = values.get("quotaGeneration");
        Object scene = values.get("scene");
        if (state == null || userId == null || quotaDate == null
                || generation == null || scene == null) {
            return null;
        }
        return new QuotaCharge(
                operationId,
                Long.valueOf(String.valueOf(userId)),
                LocalDate.parse(String.valueOf(quotaDate)),
                Long.parseLong(String.valueOf(generation)),
                String.valueOf(scene),
                String.valueOf(state)
        );
    }

    /**
     * 读取当前用户当前代次的计数。Redis 异常时不能返回伪造的 0，
     * 否则页面会把“未知”误展示成“一次都没用”。
     */
    private int readUsed(Long userId) {
        User user = userMapper.selectById(userId);
        long generation = user == null || user.getQuotaGeneration() == null
                ? 0L : user.getQuotaGeneration();
        String counterKey = key(userId, today(), generation);
        try {
            String value = redisTemplate.opsForValue().get(counterKey);
            return value == null ? 0 : Integer.parseInt(value);
        } catch (Exception exception) {
            log.error("读取用户当日配额失败 userId={} key={}", userId, counterKey, exception);
            throw BizException.business("配额服务暂时不可用，请稍后重试");
        }
    }

    /** 每日计数键：用户 + 自然日 + 代次，三者共同隔离计数空间。 */
    private String key(Long userId, LocalDate date, long generation) {
        return "quota:" + userId + ":" + date.format(DAY) + ":" + generation;
    }

    /** 操作凭证键：一个业务 operationId 对应唯一一份扣费凭证。 */
    private String voucherKey(String operationId) {
        return "quota:op:" + operationId;
    }

    /** 计算到次日 00:00 的秒数，用于 Redis key 的 TTL。 */
    private long secondsUntilTomorrow() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime tomorrow = LocalDateTime.of(now.toLocalDate().plusDays(1), LocalTime.MIDNIGHT);
        return Math.max(Duration.between(now, tomorrow).getSeconds(), 1);
    }

    /** 退款结果枚举，调用方据此决定是否重试或收敛数据库镜像。 */
    public enum RefundStatus {
        REFUNDED,
        ALREADY_REFUNDED,
        STALE,
        NO_VOUCHER,
        CONFLICT,
        UNAVAILABLE
    }

    /** 配额快照：已用、上限和剩余。 */
    public record QuotaSnapshot(int quotaUsed, int quotaLimit, int remaining) {
    }

    /**
     * 扣费凭证。quotaDate 和 quotaGeneration 必须是扣费瞬间的快照，
     * 后续退款不能使用“当前时间”或“当前代次”重新计算。
     */
    public record QuotaCharge(String operationId, Long userId, LocalDate quotaDate,
                              long quotaGeneration, String scene, String state) {
        public QuotaCharge withState(String newState) {
            return new QuotaCharge(operationId, userId, quotaDate, quotaGeneration, scene, newState);
        }
    }
}
