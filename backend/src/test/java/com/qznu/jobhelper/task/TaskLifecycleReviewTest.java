package com.qznu.jobhelper.task;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.common.util.JsonUtils;
import com.qznu.jobhelper.diagnosis.entity.ResumeDiagnoseRecord;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 确定性测试：模型是 Mock；锁和任务编排使用真实实现，不依赖公网与墙上时钟。 */
class TaskLifecycleReviewTest {

    @Test
    void modelExceptionTerminatesTaskAndRefundsOriginalOperation() {
        Fixture fixture = new Fixture();
        when(fixture.gateway.chat(anyLong(), anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("review model error"));
        fixture.submitGenerate();
        fixture.worker.get().run();
        assertThat(fixture.row.get().getStatus()).isEqualTo("FAIL");
        assertThat(fixture.row.get().getRefunded()).isEqualTo(1);
        verify(fixture.quota).refund(9L, "100", "resume_generate");
    }

    @Test
    void runningModelMustNotPreventTimeoutOrCommitLateSuccess() throws Exception {
        Fixture fixture = new Fixture();
        CountDownLatch enteredModel = new CountDownLatch(1);
        CountDownLatch releaseModel = new CountDownLatch(1);
        when(fixture.gateway.chat(anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    enteredModel.countDown();
                    if (!releaseModel.await(4, TimeUnit.SECONDS)) throw new IllegalStateException("review latch expired");
                    return new AiGateway.AiResponse("{\"contentMd\":\"late model result\"}", 1, 1, false);
                });
        fixture.submitGenerate();
        boolean timeoutCompletedWhileModelRunning;
        boolean timedOut;
        var workers = Executors.newFixedThreadPool(2);
        try {
            var execution = workers.submit(fixture.worker.get());
            assertThat(enteredModel.await(2, TimeUnit.SECONDS)).isTrue();
            fixture.clock.current = Instant.parse("2026-11-09T00:06:00Z");
            var timeout = workers.submit(() -> fixture.service.timeoutTask(100L));
            try {
                timedOut = timeout.get(300, TimeUnit.MILLISECONDS);
                timeoutCompletedWhileModelRunning = true;
            } catch (java.util.concurrent.TimeoutException exception) {
                timeoutCompletedWhileModelRunning = false;
                timedOut = false;
            } finally {
                releaseModel.countDown();
            }
            execution.get(2, TimeUnit.SECONDS);
            timedOut = timeout.get(2, TimeUnit.SECONDS) || timedOut;
        } finally {
            releaseModel.countDown();
            workers.shutdownNow();
        }
        assertThat(List.of(timeoutCompletedWhileModelRunning, timedOut,
                        "FAIL".equals(fixture.row.get().getStatus()),
                        Integer.valueOf(1).equals(fixture.row.get().getRefunded())))
                .as("超时不应被模型持锁阻塞，且不得落晚到 SUCCESS；实际 status=%s, finishedAt=%s",
                        fixture.row.get().getStatus(), fixture.row.get().getFinishedAt())
                .containsOnly(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-json", "{\"unexpected\":true}"})
    void invalidOrMissingModelFieldsMustNotBeReportedAsOrdinarySuccess(String output) {
        Fixture fixture = new Fixture();
        when(fixture.gateway.chat(anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(new AiGateway.AiResponse(output, 1, 1, false));
        fixture.submitGenerate();
        fixture.worker.get().run();
        AiTask task = fixture.row.get();
        Map<String, Object> result = fixture.json.readMap(task.getResultJson());
        assertThat("FAIL".equals(task.getStatus()) || Boolean.TRUE.equals(result.get("degraded")))
                .as("AC-34.1/35.2: 非法或缺字段输出需明确失败或标记降级；实际 status=%s, resultKeys=%s",
                        task.getStatus(), result.keySet())
                .isTrue();
    }

    @Test
    void diagnosisTotalMustBeRecomputedFromFixedDimensionWeights() {
        Fixture fixture = new Fixture();
        String output = """
                {"score":100,"dims":[
                 {"key":"skill","score":0},{"key":"project","score":0},
                 {"key":"education","score":0},{"key":"expression","score":0}],
                 "items":[{"entryId":1,"original":"Java","rewrite":"Java",
                   "problem":"test","suggestion":"test"}]}
                """;
        when(fixture.gateway.chat(anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(new AiGateway.AiResponse(output, 1, 1, false));
        AtomicReference<ResumeDiagnoseRecord> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeDiagnoseRecord record = invocation.getArgument(0);
            record.setId(77L);
            saved.set(record);
            return 1;
        }).when(fixture.diagnoses).insert(any(ResumeDiagnoseRecord.class));
        fixture.service.submit(9L, "diagnose", 3L, Map.of("resumeId", 3L,
                "sourceSnapshot", List.of(Map.of("entryId", 1L, "entryType", "skill", "title", "Java", "text", "Java"))));
        fixture.worker.get().run();
        assertThat(saved.get()).isNotNull();
        assertThat(saved.get().getScore())
                .as("FR-15/AC-15.2: 四维均 0，总分必须为 0，忽略模型给的 100")
                .isZero();
    }

    @Test
    void diagnosisFailureMustPersistFailedRecordAndRefund() {
        Fixture fixture = new Fixture();
        when(fixture.gateway.chat(anyLong(), anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("review diagnosis error"));
        AtomicReference<ResumeDiagnoseRecord> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            ResumeDiagnoseRecord record = invocation.getArgument(0);
            record.setId(78L);
            saved.set(record);
            return 1;
        }).when(fixture.diagnoses).insert(any(ResumeDiagnoseRecord.class));
        fixture.service.submit(9L, "diagnose", 3L, Map.of(
                "resumeId", 3L,
                "positionSnapshot", "Java 后端",
                "sourceSnapshot", List.of(Map.of(
                        "entryId", 1L, "entryType", "skill", "title", "Java", "text", "Java"))));
        fixture.worker.get().run();
        assertThat(fixture.row.get().getStatus()).isEqualTo("FAIL");
        assertThat(fixture.row.get().getRefunded()).isEqualTo(1);
        assertThat(saved.get())
                .as("AC-14.4: 诊断失败必须保留 failed 记录和失败原因")
                .isNotNull();
        assertThat(saved.get().getStatus()).isEqualTo("failed");
        assertThat(saved.get().getFailReason()).isNotBlank();
    }

    private static class Fixture {
        final AiTaskMapper tasks = mock(AiTaskMapper.class);
        final UserMapper users = mock(UserMapper.class);
        final QuotaService quota = mock(QuotaService.class);
        final AiGateway gateway = mock(AiGateway.class);
        final ResumeDiagnoseRecordMapper diagnoses = mock(ResumeDiagnoseRecordMapper.class);
        final AtomicReference<AiTask> row = new AtomicReference<>();
        final AtomicReference<Runnable> worker = new AtomicReference<>();
        final MutableClock clock = new MutableClock();
        final JsonUtils json = new JsonUtils(new ObjectMapper());
        final TaskService service;

        Fixture() {
            MapperBuilderAssistant metadata = new MapperBuilderAssistant(new MybatisConfiguration(), "review");
            metadata.setCurrentNamespace("review.AiTaskMapper");
            TableInfoHelper.initTableInfo(metadata, AiTask.class);
            User user = new User();
            user.setId(9L);
            user.setStatus(1);
            user.setDeleted(0);
            when(users.selectByIdForShare(9L)).thenReturn(user);
            when(users.selectById(9L)).thenReturn(user);
            ConfigService config = mock(ConfigService.class);
            when(config.getInt("ai.task.timeout-min")).thenReturn(5);
            doAnswer(invocation -> {
                AiTask task = invocation.getArgument(0);
                task.setId(100L);
                row.set(task);
                return 1;
            }).when(tasks).insert(any(AiTask.class));
            when(tasks.selectById(100L)).thenAnswer(invocation -> row.get());
            when(tasks.updateById(any(AiTask.class))).thenReturn(1);
            when(tasks.update(isNull(), any(Wrapper.class))).thenAnswer(invocation -> {
                AiTask task = row.get();
                task.setStatus("QUEUED".equals(task.getStatus()) ? "RUNNING" : "FAIL");
                task.setStartedAt(LocalDateTime.now(clock));
                return 1;
            });
            when(quota.deduct(anyLong(), anyString(), anyString())).thenAnswer(invocation ->
                    new QuotaService.QuotaCharge("100", 9L, LocalDate.of(2026, 11, 9), 0L,
                            invocation.getArgument(2), "CHARGED"));
            when(quota.refund(anyLong(), anyString(), anyString())).thenReturn(QuotaService.RefundStatus.REFUNDED);
            Executor executor = worker::set;
            service = new TaskService(tasks, mock(UserResumeMapper.class), mock(AbilityEntryMapper.class),
                    diagnoses, mock(MockInterviewRecordMapper.class), users, quota, config,
                    mock(FileStorage.class), mock(TextExtractor.class), gateway, new AiJsonParser(json),
                    new UserOperationCoordinator(), json, clock, executor);
        }

        void submitGenerate() {
            service.submit(9L, "resume_generate", null, Map.of("entries", List.of(
                    Map.of("entryId", 1L, "entryType", "skill", "title", "Java", "text", "Java"))));
        }
    }

    private static class MutableClock extends Clock {
        volatile Instant current = Instant.parse("2026-11-09T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(current, zone); }
        @Override public Instant instant() { return current; }
    }
}
