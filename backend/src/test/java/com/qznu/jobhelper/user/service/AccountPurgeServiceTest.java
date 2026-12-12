package com.qznu.jobhelper.user.service;

import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.delivery.mapper.DeliveryRecordMapper;
import com.qznu.jobhelper.delivery.mapper.JobTargetMapper;
import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.resume.mapper.UserResumeMapper;
import com.qznu.jobhelper.support.file.FileStorage;
import com.qznu.jobhelper.support.log.SystemLogService;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiTask;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import com.qznu.jobhelper.task.mapper.AiTaskMapper;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountPurgeServiceTest {

    private final UserMapper userMapper = mock(UserMapper.class);
    private final AbilityEntryMapper abilityMapper = mock(AbilityEntryMapper.class);
    private final UserResumeMapper resumeMapper = mock(UserResumeMapper.class);
    private final DeliveryRecordMapper deliveryMapper = mock(DeliveryRecordMapper.class);
    private final JobTargetMapper jobTargetMapper = mock(JobTargetMapper.class);
    private final ResumeDiagnoseRecordMapper diagnoseMapper = mock(ResumeDiagnoseRecordMapper.class);
    private final MockInterviewRecordMapper interviewMapper = mock(MockInterviewRecordMapper.class);
    private final AiTaskMapper taskMapper = mock(AiTaskMapper.class);
    private final AiCallLogMapper aiCallLogMapper = mock(AiCallLogMapper.class);
    private final SystemLogService systemLogService = mock(SystemLogService.class);
    private final QuotaService quotaService = mock(QuotaService.class);
    private final FileStorage fileStorage = mock(FileStorage.class);
    private final AccountPurgeService service = new AccountPurgeService(
            userMapper,
            abilityMapper,
            resumeMapper,
            deliveryMapper,
            jobTargetMapper,
            diagnoseMapper,
            interviewMapper,
            taskMapper,
            aiCallLogMapper,
            systemLogService,
            quotaService,
            fileStorage,
            new UserOperationCoordinator(),
            new TestTransactionManager(),
            Clock.fixed(Instant.parse("2026-11-08T00:00:00Z"), ZoneId.of("Asia/Shanghai")));

    @Test
    void purgeDeletesBusinessRowsRefundsTasksAndCleansFilesAfterCommit() {
        prepareActiveUser();
        when(resumeMapper.selectFilePathsByUserId(10L)).thenReturn(List.of("a.txt", "b.txt"));
        AiTask task = runningTask();
        when(taskMapper.selectByUserIdForUpdate(10L)).thenReturn(List.of(task));
        when(quotaService.findCharge("77")).thenReturn(new QuotaService.QuotaCharge(
                "77", 10L, LocalDate.of(2026, 11, 8), 2L, "diagnose", "CHARGED"));
        when(quotaService.refund(10L, "77", "diagnose"))
                .thenReturn(QuotaService.RefundStatus.REFUNDED);

        Map<String, Object> result = service.purge(10L, "alice", "127.0.0.1");

        assertThat(result).containsEntry("deleted", true);
        verify(userMapper).markDeleted(eq(10L), any());
        verify(interviewMapper).physicalDeleteByUserId(10L);
        verify(deliveryMapper).physicalDeleteByUserId(10L);
        verify(jobTargetMapper).physicalDeleteByUserId(10L);
        verify(abilityMapper).physicalDeleteByUserId(10L);
        verify(resumeMapper).physicalDeleteByUserId(10L);
        verify(taskMapper).physicalDeleteByUserId(10L);
        verify(quotaService).refund(10L, "77", "diagnose");
        verify(fileStorage).deleteQuietly("a.txt");
        verify(fileStorage).deleteQuietly("b.txt");
        verify(quotaService).resetToday(10L);
        verify(systemLogService).write(eq(10L), eq("alice"), eq("delete_all"),
                eq(true), eq("127.0.0.1"), contains("用户主动注销"));
    }

    @Test
    void rollbackDoesNotDeleteFilesOrWriteAudit() {
        prepareActiveUser();
        when(resumeMapper.selectFilePathsByUserId(10L)).thenReturn(List.of("a.txt"));
        when(deliveryMapper.physicalDeleteByUserId(10L))
                .thenThrow(new IllegalStateException("simulated database failure"));

        assertThatThrownBy(() -> service.purge(10L, "alice", "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class);

        verify(fileStorage, never()).deleteQuietly(any());
        verify(systemLogService, never()).write(any(), any(), any(), anyBoolean(),
                any(), any());
    }

    @Test
    void wrongUsernameDoesNotWriteAnything() {
        prepareActiveUser();

        assertThatThrownBy(() -> service.purge(10L, "wrong", "127.0.0.1"))
                .isInstanceOf(BizException.class);

        verify(userMapper, never()).markDeleted(any(), any());
    }

    @Test
    void deletedAccountIsRejected() {
        User user = activeUser();
        user.setDeleted(1);
        when(userMapper.selectByIdForUpdate(10L)).thenReturn(user);

        assertThatThrownBy(() -> service.purge(10L, "alice", "127.0.0.1"))
                .isInstanceOf(ForbiddenException.class);
    }

    private void prepareActiveUser() {
        when(userMapper.selectByIdForUpdate(10L)).thenReturn(activeUser());
        when(userMapper.markDeleted(eq(10L), any())).thenReturn(1);
    }

    private User activeUser() {
        User user = new User();
        user.setId(10L);
        user.setUsername("alice");
        user.setStatus(1);
        user.setDeleted(0);
        return user;
    }

    private AiTask runningTask() {
        AiTask task = new AiTask();
        task.setId(77L);
        task.setUserId(10L);
        task.setTaskType("diagnose");
        task.setStatus("RUNNING");
        task.setQuotaState("charged");
        task.setQuotaDate(LocalDate.of(2026, 11, 8));
        task.setQuotaGeneration(2L);
        task.setRefunded(0);
        return task;
    }

    /**
     * 轻量事务管理器：真实提交时触发 afterCommit，真实回滚时触发 afterCompletion，
     * 让测试能验证“文件删除和审计只在提交后发生”。
     */
    private static final class TestTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            List<TransactionSynchronization> synchronizations = new ArrayList<>(
                    TransactionSynchronizationManager.getSynchronizations());
            synchronizations.forEach(synchronization -> synchronization.beforeCommit(false));
            synchronizations.forEach(TransactionSynchronization::afterCommit);
            synchronizations.forEach(synchronization ->
                    synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
            clear();
        }

        @Override
        public void rollback(TransactionStatus status) {
            List<TransactionSynchronization> synchronizations = new ArrayList<>(
                    TransactionSynchronizationManager.getSynchronizations());
            synchronizations.forEach(synchronization ->
                    synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            clear();
        }

        private void clear() {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }
}
