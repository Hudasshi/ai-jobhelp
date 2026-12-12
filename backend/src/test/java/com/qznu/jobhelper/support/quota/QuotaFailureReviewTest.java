package com.qznu.jobhelper.support.quota;

import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** FR-5: 无法确认 Redis 计数时必须拒绝 AI 操作，不能建立另一套空的计数器。 */
class QuotaFailureReviewTest {

    @Test
    @SuppressWarnings("unchecked")
    void redisOutageMustRejectInsteadOfIssuingAnUntrackedCharge() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new DataAccessResourceFailureException("review simulated outage"));
        User user = new User();
        user.setId(90001L);
        user.setStatus(1);
        user.setDeleted(0);
        user.setQuotaGeneration(0L);
        user.setQuotaOverride(1);
        UserMapper users = mock(UserMapper.class);
        when(users.selectById(90001L)).thenReturn(user);
        QuotaService service = new QuotaService(redis, users, mock(ConfigService.class),
                Clock.fixed(Instant.parse("2026-11-09T00:00:00Z"), ZoneId.of("Asia/Shanghai")));

        assertThatThrownBy(() -> service.deduct(90001L, "review-outage", "diagnose"))
                .as("FR-5: Redis 不可用必须 fail closed，不能返回 CHARGED 凭证")
                .isInstanceOf(RuntimeException.class);
    }
}
