package com.qznu.jobhelper.task;

import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.common.util.JsonUtils;
import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.resume.mapper.UserResumeMapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.file.FileStorage;
import com.qznu.jobhelper.support.file.TextExtractor;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiTask;
import com.qznu.jobhelper.task.mapper.AiTaskMapper;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskServiceTest {

    private final AiTaskMapper taskMapper = mock(AiTaskMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final QuotaService quotaService = mock(QuotaService.class);
    private final ConfigService configService = mock(ConfigService.class);
    private final JsonUtils jsonUtils = mock(JsonUtils.class);
    private final Executor executor = mock(Executor.class);
    private final TaskService service = new TaskService(
            taskMapper,
            mock(UserResumeMapper.class),
            mock(AbilityEntryMapper.class),
            mock(ResumeDiagnoseRecordMapper.class),
            mock(MockInterviewRecordMapper.class),
            userMapper,
            quotaService,
            configService,
            mock(FileStorage.class),
            mock(TextExtractor.class),
            mock(AiGateway.class),
            mock(AiJsonParser.class),
            new UserOperationCoordinator(),
            jsonUtils,
            Clock.fixed(Instant.parse("2026-11-08T00:00:00Z"), ZoneId.of("Asia/Shanghai")),
            executor);

    @AfterEach
    void clearTransactionState() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void dispatchHappensOnlyAfterCommit() {
        prepareSuccessfulSubmit();
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        Long taskId = service.submit(9L, "resume_parse", 3L, Map.of("resumeId", 3L));

        assertThat(taskId).isEqualTo(100L);
        verify(executor, never()).execute(any());

        synchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(executor).execute(any());
    }

    @Test
    void rollbackRefundsQuotaAndDoesNotDispatch() {
        prepareSuccessfulSubmit();
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        service.submit(9L, "resume_parse", 3L, Map.of("resumeId", 3L));
        synchronizations().forEach(synchronization ->
                synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(quotaService).refund(9L, "100", "resume_parse");
        verify(executor, never()).execute(any());
    }

    private void prepareSuccessfulSubmit() {
        User user = new User();
        user.setId(9L);
        user.setStatus(1);
        user.setDeleted(0);
        when(userMapper.selectByIdForShare(9L)).thenReturn(user);
        when(configService.getInt("ai.task.timeout-min")).thenReturn(5);
        when(jsonUtils.write(any())).thenReturn("{}");
        doAnswer(invocation -> {
            AiTask task = invocation.getArgument(0);
            task.setId(100L);
            return 1;
        }).when(taskMapper).insert(any(AiTask.class));
        when(taskMapper.updateById(any(AiTask.class))).thenReturn(1);
        when(quotaService.deduct(9L, "100", "resume_parse"))
                .thenReturn(new QuotaService.QuotaCharge(
                        "100", 9L, LocalDate.of(2026, 11, 8), 0L,
                        "resume_parse", "CHARGED"));
    }

    private List<TransactionSynchronization> synchronizations() {
        return new ArrayList<>(TransactionSynchronizationManager.getSynchronizations());
    }
}
