package com.qznu.jobhelper.admin.service;

import com.qznu.jobhelper.ability.admin.dto.QuotaOverrideRequest;
import com.qznu.jobhelper.ability.admin.service.AdminService;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.log.SystemLogService;
import com.qznu.jobhelper.support.log.mapper.SystemLogMapper;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import com.qznu.jobhelper.user.service.AccountPurgeService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminServiceAdjustQuotaTest {

    @Test
    void changingQuotaLimitKeepsTodayUsageAndGeneration() {
        UserMapper userMapper = mock(UserMapper.class);
        QuotaService quotaService = mock(QuotaService.class);
        SystemLogService systemLogService = mock(SystemLogService.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());

        User target = user(2L, "demo", 7L);
        target.setQuotaOverride(50);
        User updated = user(2L, "demo", 7L);
        updated.setQuotaOverride(30);
        User admin = user(1L, "admin", 0L);
        when(userMapper.selectAnyById(2L)).thenReturn(target, updated);
        when(userMapper.selectAnyById(1L)).thenReturn(admin);
        when(userMapper.updateQuotaOverride(eq(2L), eq(30), any(LocalDateTime.class)))
                .thenReturn(1);
        when(quotaService.remaining(2L))
                .thenReturn(new QuotaService.QuotaSnapshot(3, 30, 27));

        AdminService service = new AdminService(
                mock(JdbcTemplate.class),
                userMapper,
                mock(ResumeDiagnoseRecordMapper.class),
                mock(AiCallLogMapper.class),
                mock(SystemLogMapper.class),
                mock(ConfigService.class),
                quotaService,
                systemLogService,
                mock(AccountPurgeService.class),
                new UserOperationCoordinator(),
                transactionManager,
                Clock.fixed(
                        Instant.parse("2026-11-09T02:00:00Z"),
                        ZoneId.of("Asia/Shanghai"))
        );

        Map<String, Object> result = service.adjustQuota(
                1L, 2L, new QuotaOverrideRequest(30), "127.0.0.1");

        assertThat(result)
                .containsEntry("quotaUsed", 3)
                .containsEntry("quotaLimit", 30)
                .containsEntry("remaining", 27)
                .containsEntry("quotaGeneration", 7L);
        verify(userMapper).updateQuotaOverride(eq(2L), eq(30), any(LocalDateTime.class));
        verify(quotaService).remaining(2L);
        verify(quotaService, never()).resetToday(anyLong());
    }

    private User user(Long id, String username, long generation) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(username);
        user.setStatus(1);
        user.setDeleted(0);
        user.setQuotaGeneration(generation);
        return user;
    }
}
