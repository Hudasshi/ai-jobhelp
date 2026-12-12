package com.qznu.jobhelper.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qznu.jobhelper.ability.entity.AbilityEntry;
import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.ability.service.AbilityFieldContract;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.common.util.JsonUtils;
import com.qznu.jobhelper.diagnosis.entity.ResumeDiagnoseRecord;
import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.interview.entity.MockInterviewRecord;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.resume.entity.UserResume;
import com.qznu.jobhelper.resume.mapper.UserResumeMapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.file.FileStorage;
import com.qznu.jobhelper.support.file.TextExtractor;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiTask;
import com.qznu.jobhelper.task.mapper.AiTaskMapper;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 异步任务编排与执行。
 *
 * <p>这里集中处理四类任务，避免业务模块各自维护一套状态机。
 * 任务创建时扣一次配额，失败时只退款一次；执行线程不使用 Web ThreadLocal。</p>
 */
@Slf4j
@Service
public class TaskService {

    private static final int RESULT_KEEP_DAYS = 180;
    private static final int MIN_RESUME_TEXT_LENGTH = 20;
    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final List<String> KNOWN_SKILLS = List.of(
            "Java", "Spring Boot", "Spring Cloud", "MyBatis", "MySQL", "Redis",
            "Kafka", "RocketMQ", "RabbitMQ", "Go", "Python", "Vue", "JavaScript",
            "Docker", "Kubernetes", "Linux", "JVM", "JUC", "Netty", "ZooKeeper",
            "分布式", "高并发", "微服务", "幂等", "索引", "事务"
    );
    private final AiTaskMapper taskMapper;
    private final UserResumeMapper resumeMapper;
    private final AbilityEntryMapper abilityMapper;
    private final ResumeDiagnoseRecordMapper diagnoseMapper;
    private final MockInterviewRecordMapper interviewMapper;
    private final UserMapper userMapper;
    private final QuotaService quotaService;
    private final ConfigService configService;
    private final FileStorage fileStorage;
    private final TextExtractor textExtractor;
    private final AiGateway aiGateway;
    private final AiJsonParser aiJsonParser;
    private final UserOperationCoordinator coordinator;
    private final JsonUtils jsonUtils;
    private final Clock clock;
    private final Executor executor;

    /**
     * 异步 AI 任务编排服务。
     *
     * <p>TaskService 同时负责提交、执行、终态结算、超时退款和清理，
     * 所有结果都写回 ai_task；业务表只在任务成功且用户确认后落版本。</p>
     */
    public TaskService(AiTaskMapper taskMapper,
                       UserResumeMapper resumeMapper,
                       AbilityEntryMapper abilityMapper,
                       ResumeDiagnoseRecordMapper diagnoseMapper,
                       MockInterviewRecordMapper interviewMapper,
                       UserMapper userMapper,
                       QuotaService quotaService,
                       ConfigService configService,
                       FileStorage fileStorage,
                       TextExtractor textExtractor,
                       AiGateway aiGateway,
                        AiJsonParser aiJsonParser,
                        UserOperationCoordinator coordinator,
                       JsonUtils jsonUtils,
                       Clock clock,
                       @Qualifier("taskExecutor") Executor executor) {
        this.taskMapper = taskMapper;
        this.resumeMapper = resumeMapper;
        this.abilityMapper = abilityMapper;
        this.diagnoseMapper = diagnoseMapper;
        this.interviewMapper = interviewMapper;
        this.userMapper = userMapper;
        this.quotaService = quotaService;
        this.configService = configService;
        this.fileStorage = fileStorage;
        this.textExtractor = textExtractor;
        this.aiGateway = aiGateway;
        this.aiJsonParser = aiJsonParser;
        this.coordinator = coordinator;
        this.jsonUtils = jsonUtils;
        this.clock = clock;
        this.executor = executor;
    }

    /**
     * 创建排队任务并返回 taskId。
     *
     * <p>顺序必须是“插入任务拿到 taskId → 用 taskId 扣费 → 写回扣费快照 → 提交后派发”。
     * 如果先派发再提交，异步线程可能查不到任务；如果先扣费后插入，插入失败会留下无主扣费。
     * 因此这里同时注册了事务回滚退款回调，保证外层业务事务回滚时不会吞掉用户配额。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Long submit(Long userId, String taskType, Long bizId, Map<String, Object> snapshot) {
        /*
         * 共享锁必须和任务插入、扣费快照写入在同一个事务里。外层上传事务
         * 调用 submit 时会加入该事务，因此注销的 FOR UPDATE 无法在任务创建
         * 完成前删除用户；事务提交后 dispatchAfterCommit 再派发 Worker。
         */
        User user = userMapper.selectByIdForShare(userId);
        if (user == null || !Integer.valueOf(0).equals(user.getDeleted())
                || !Integer.valueOf(1).equals(user.getStatus())) {
            throw ForbiddenException.accountInvalid();
        }

        LocalDateTime now = LocalDateTime.now(clock);
        AiTask task = new AiTask();
        task.setUserId(userId);
        task.setTaskType(taskType);
        task.setBizId(bizId);
        task.setStatus("QUEUED");
        task.setProgress(0);
        task.setInputSnapshot(jsonUtils.write(snapshot));
        task.setQuotaDate(null);
        task.setQuotaGeneration(null);
        task.setQuotaState(null);
        task.setRefunded(0);
        task.setReadFlag(0);
        task.setCreatedAt(now);
        task.setTimeoutAt(now.plusMinutes(configService.getInt("ai.task.timeout-min")));

        try {
            taskMapper.insert(task);
        } catch (RuntimeException exception) {
            throw exception;
        }

        String operationId = String.valueOf(task.getId());
        QuotaService.QuotaCharge charge = null;
        try {
            charge = quotaService.deduct(userId, operationId, taskType);
            task.setQuotaDate(charge.quotaDate());
            task.setQuotaGeneration(charge.quotaGeneration());
            task.setQuotaState("charged");
            if (taskMapper.updateById(task) != 1) {
                throw new IllegalStateException("写入任务扣费快照失败");
            }
        } catch (RuntimeException exception) {
            if (charge != null) {
                quotaService.refund(userId, operationId, taskType);
            }
            taskMapper.deleteById(task.getId());
            throw exception;
        }

        registerRollbackRefund(task);
        dispatchAfterCommit(task.getId());
        return task.getId();
    }

    /**
     * 超时扫描入口。
     *
     * <p>扫描器只负责找候选，真正的状态判断必须回到这里在用户锁内重新读取。
     * 否则“扫描到超时”和“Worker 刚好成功”之间会出现覆盖终态的竞态。</p>
     */
    public boolean timeoutTask(Long taskId) {
        AiTask initial = taskMapper.selectById(taskId);
        if (initial == null) {
            return false;
        }
        return coordinator.withLock(initial.getUserId(), () -> {
            AiTask current = taskMapper.selectById(taskId);
            if (current == null
                    || (!"QUEUED".equals(current.getStatus())
                    && !"RUNNING".equals(current.getStatus()))
                    || current.getTimeoutAt() == null
                    || !current.getTimeoutAt().isBefore(LocalDateTime.now(clock))) {
                return false;
            }
            LocalDateTime now = LocalDateTime.now(clock);
            int changed = taskMapper.update(null, new LambdaUpdateWrapper<AiTask>()
                    .eq(AiTask::getId, taskId)
                    .in(AiTask::getStatus, "QUEUED", "RUNNING")
                    .set(AiTask::getStatus, "FAIL")
                    .set(AiTask::getFailReason, "timeout")
                    .set(AiTask::getFinishedAt, now));
            if (changed == 0) {
                return false;
            }
            current.setStatus("FAIL");
            current.setFailReason("timeout");
            current.setFinishedAt(now);
            persistFailureSideEffects(current, "timeout");
            refundTaskQuietly(current);
            /*
             * 只更新退款镜像字段，且仍以 FAIL 为条件。这样即使未来有人在锁外
             * 调用本方法，也不会把并发写入的 SUCCESS 覆盖掉。
             */
            taskMapper.update(null, new LambdaUpdateWrapper<AiTask>()
                    .eq(AiTask::getId, taskId)
                    .eq(AiTask::getStatus, "FAIL")
                    .set(AiTask::getQuotaDate, current.getQuotaDate())
                    .set(AiTask::getQuotaGeneration, current.getQuotaGeneration())
                    .set(AiTask::getQuotaState, current.getQuotaState())
                    .set(AiTask::getRefunded, current.getRefunded()));
            return true;
        });
    }

    /**
     * 失败退款补偿入口。每次只处理一条，调用方负责游标和批大小。
     */
    public boolean compensateRefund(Long taskId) {
        AiTask initial = taskMapper.selectById(taskId);
        if (initial == null) {
            return false;
        }
        return coordinator.withLock(initial.getUserId(), () -> {
            AiTask current = taskMapper.selectById(taskId);
            if (current == null
                    || !"FAIL".equals(current.getStatus())
                    || Integer.valueOf(1).equals(current.getRefunded())) {
                return false;
            }
            if (!refundTaskQuietly(current)) {
                return false;
            }
            int changed = taskMapper.update(null, new LambdaUpdateWrapper<AiTask>()
                    .eq(AiTask::getId, taskId)
                    .eq(AiTask::getStatus, "FAIL")
                    .eq(AiTask::getRefunded, 0)
                    .set(AiTask::getQuotaDate, current.getQuotaDate())
                    .set(AiTask::getQuotaGeneration, current.getQuotaGeneration())
                    .set(AiTask::getQuotaState, "refunded")
                    .set(AiTask::getRefunded, 1));
            return changed == 1;
        });
    }

    /**
     * 查询任务状态。返回字段只包含任务元数据和结果引用，
     * 不把内部输入快照原样暴露给前端。
     */
    public Map<String, Object> getTask(Long userId, Long taskId) {
        AiTask task = requireOwnedTask(userId, taskId);
        return toTaskData(task);
    }

    /** 标记任务通知已读，不改变任务执行状态。 */
    public void markRead(Long userId, Long taskId) {
        AiTask task = requireOwnedTask(userId, taskId);
        task.setReadFlag(1);
        taskMapper.updateById(task);
    }

    /**
     * 任务归属校验。任务不存在和“不属于当前用户”都使用 404/403 的明确语义，
     * 不能把他人任务内容读取出来。
     */
    public AiTask requireOwnedTask(Long userId, Long taskId) {
        AiTask task = taskMapper.selectById(taskId);
        if (task == null || !task.getUserId().equals(userId)) {
            throw BizException.notFound("任务不存在");
        }
        return task;
    }

    /**
     * 异步执行入口。
     *
     * <p>用户级锁只覆盖三件短事：抢占 QUEUED→RUNNING、成功结果落库、
     * 失败终态结算。文件提取和 AI 网络调用都在锁外执行，避免模型卡住时
     * 阻塞超时扫描、注销和其他同用户操作。</p>
     */
    private void execute(Long taskId) {
        AiTask initial = taskMapper.selectById(taskId);
        if (initial == null) {
            return;
        }
        Long userId = initial.getUserId();
        AiTask running = coordinator.withLock(userId, () -> startTask(taskId));
        if (running == null) {
            return;
        }

        PreparedTask prepared;
        try {
            prepared = prepareTask(running);
        } catch (Exception exception) {
            log.error("AI 任务执行失败 taskId={}", taskId, exception);
            finishFailure(taskId, userId, limit(safeMessage(exception), 500));
            return;
        }

        coordinator.runWithLock(userId, () -> {
            try {
                finishSuccess(taskId, prepared);
            } catch (Exception exception) {
                log.error("AI 任务结果落库失败 taskId={}", taskId, exception);
                finishFailureLocked(taskId, limit(safeMessage(exception), 500));
            }
        });
    }

    /**
     * 在用户锁内抢占任务执行权。重复 Worker、已终态任务和已超时任务
     * 都不能进入外部调用。
     */
    private AiTask startTask(Long taskId) {
        AiTask task = taskMapper.selectById(taskId);
        if (task == null || !"QUEUED".equals(task.getStatus())) {
            return null;
        }
        User user = userMapper.selectById(task.getUserId());
        if (user == null || !Integer.valueOf(0).equals(user.getDeleted())
                || !Integer.valueOf(1).equals(user.getStatus())) {
            markTaskFailed(task, "account_invalid");
            return null;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (task.getTimeoutAt() != null && !now.isBefore(task.getTimeoutAt())) {
            markTaskFailed(task, "timeout");
            return null;
        }
        int changed = taskMapper.update(null, new LambdaUpdateWrapper<AiTask>()
                .eq(AiTask::getId, taskId)
                .eq(AiTask::getStatus, "QUEUED")
                .set(AiTask::getStatus, "RUNNING")
                .set(AiTask::getProgress, 10)
                .set(AiTask::getStartedAt, now));
        if (changed == 0) {
            return null;
        }
        task = taskMapper.selectById(taskId);
        return task;
    }

    /** 在用户锁外完成文件 IO、AI 调用和纯内存结果组装，不写业务表。 */
    private PreparedTask prepareTask(AiTask task) {
        return switch (task.getTaskType()) {
            case "resume_parse" -> prepareResumeParse(task);
            case "resume_generate" -> prepareResumeGenerate(task);
            case "diagnose" -> prepareDiagnosis(task);
            case "interview_gen" -> prepareInterviewGen(task);
            default -> throw new IllegalStateException("未知任务类型: " + task.getTaskType());
        };
    }

    /**
     * 用户锁内提交成功终态。
     *
     * <p>先重读任务再写业务结果：如果超时扫描已经先写入 FAIL，或注销已经
     * 删除任务，这里必须丢弃晚到结果，不能覆盖终态。</p>
     */
    private void finishSuccess(Long taskId, PreparedTask prepared) {
        AiTask current = taskMapper.selectById(taskId);
        if (current == null || !"RUNNING".equals(current.getStatus())) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (current.getTimeoutAt() != null && !now.isBefore(current.getTimeoutAt())) {
            markTaskFailed(current, "timeout");
            return;
        }
        TaskResult result = persistPrepared(current, prepared);
        current.setStatus("SUCCESS");
        current.setProgress(100);
        current.setResultRef(result.resultRef());
        current.setResultJson(result.resultJson());
        current.setQuotaState("settled");
        current.setFinishedAt(now);
        if (taskMapper.updateById(current) != 1) {
            throw new IllegalStateException("写入任务成功终态失败");
        }
    }

    /** 按任务类型执行唯一的业务落库阶段。 */
    private TaskResult persistPrepared(AiTask task, PreparedTask prepared) {
        if (prepared instanceof ResumeParsePrepared resumeParse) {
            return persistResumeParse(task, resumeParse);
        }
        if (prepared instanceof ResumeGeneratePrepared resumeGenerate) {
            return persistResumeGenerate(task, resumeGenerate);
        }
        if (prepared instanceof DiagnosisPrepared diagnosis) {
            return persistDiagnosis(task, diagnosis);
        }
        if (prepared instanceof InterviewGenPrepared interview) {
            return persistInterviewGen(task, interview);
        }
        throw new IllegalStateException("未知任务准备结果类型");
    }

    /**
     * 失败终态入口。所有失败收敛都走用户锁，与注销和超时扫描保持同一顺序。
     */
    private void finishFailure(Long taskId, Long userId, String reason) {
        coordinator.runWithLock(userId, () -> finishFailureLocked(taskId, reason));
    }

    /** 已持用户锁时使用的失败收口，避免重复加锁导致调用链难读。 */
    private void finishFailureLocked(Long taskId, String reason) {
        AiTask current = taskMapper.selectById(taskId);
        if (current == null || "SUCCESS".equals(current.getStatus())
                || "FAIL".equals(current.getStatus())) {
            return;
        }
        markTaskFailed(current, reason);
    }

    /**
     * 失败任务先写业务失败载体和 FAIL 终态，再按原 operationId 退款。
     * 退款结果未知时保留 charged/refunded=0，交给补偿扫描重试。
     */
    private void markTaskFailed(AiTask task, String reason) {
        task.setStatus("FAIL");
        task.setFailReason(limit(reason, 500));
        task.setFinishedAt(LocalDateTime.now(clock));
        persistFailureSideEffects(task, task.getFailReason());
        taskMapper.updateById(task);
        if (refundTaskQuietly(task)) {
            taskMapper.updateById(task);
        }
    }

    /**
     * 失败时同步收敛业务载体，保证页面不会永久停在“解析中”，
     * 诊断历史也能看到 failed 记录和失败原因。
     *
     * <p>这里属于终态附加写入，失败只记录 ERROR，不能阻止退款和任务 FAIL。</p>
     */
    private void persistFailureSideEffects(AiTask task, String reason) {
        try {
            if ("resume_parse".equals(task.getTaskType()) && task.getBizId() != null) {
                resumeMapper.update(null, new LambdaUpdateWrapper<UserResume>()
                        .eq(UserResume::getId, task.getBizId())
                        .eq(UserResume::getStatus, "parsing")
                        .set(UserResume::getStatus, "failed")
                        .set(UserResume::getUpdatedAt, LocalDateTime.now(clock)));
            } else if ("diagnose".equals(task.getTaskType())) {
                insertFailedDiagnosisIfAbsent(task, reason);
            }
        } catch (Exception exception) {
            log.error("写任务失败业务载体异常 taskId={} type={}",
                    task.getId(), task.getTaskType(), exception);
        }
    }

    /** 失败诊断记录按 taskId 幂等写入，避免超时扫描和 Worker 重复处理。 */
    private void insertFailedDiagnosisIfAbsent(AiTask task, String reason) {
        ResumeDiagnoseRecord existing = diagnoseMapper.selectOne(
                new LambdaQueryWrapper<ResumeDiagnoseRecord>()
                        .eq(ResumeDiagnoseRecord::getTaskId, task.getId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        LocalDateTime now = LocalDateTime.now(clock);
        ResumeDiagnoseRecord record = new ResumeDiagnoseRecord();
        record.setUserId(task.getUserId());
        record.setUsernameSnapshot(String.valueOf(input.getOrDefault("usernameSnapshot", "")));
        record.setPositionSnapshot(String.valueOf(input.getOrDefault("positionSnapshot", "")));
        record.setResumeId(nullableLong(input.get("resumeId")));
        record.setJobTargetId(nullableLong(input.get("jobTargetId")));
        record.setDeliveryId(nullableLong(input.get("deliveryId")));
        record.setTaskId(task.getId());
        record.setScore(null);
        record.setReportJson(null);
        record.setStatus("failed");
        record.setFailReason(limit(reason, 500));
        record.setCostSeconds(task.getStartedAt() == null ? null
                : Math.max(1, (int) java.time.Duration.between(
                task.getStartedAt(), now).toSeconds()));
        record.setTokens(0);
        record.setCreatedAt(now);
        diagnoseMapper.insert(record);
    }

    /**
     * 按原 operationId 结算退款。
     *
     * <p>凭证缺失/冲突绝不能伪装成“已退款”，否则补偿扫描会永久跳过这条任务。
     * 只有 Redis 明确返回 REFUNDED、ALREADY_REFUNDED 或 STALE 才写退款镜像。</p>
     */
    private boolean refundTaskQuietly(AiTask task) {
        if ("refunded".equals(task.getQuotaState())) {
            return true;
        }
        QuotaService.RefundStatus result = quotaService.refund(
                task.getUserId(), String.valueOf(task.getId()), task.getTaskType());
        if (result == QuotaService.RefundStatus.REFUNDED
                || result == QuotaService.RefundStatus.ALREADY_REFUNDED
                || result == QuotaService.RefundStatus.STALE) {
            task.setQuotaState("refunded");
            task.setRefunded(1);
            aiGateway.markQuotaRefunded(String.valueOf(task.getId()));
            return true;
        }
        if (result == QuotaService.RefundStatus.CONFLICT) {
            log.error("任务退款凭证冲突，保留 charged 等待人工核验 taskId={}", task.getId());
        } else if (result == QuotaService.RefundStatus.UNAVAILABLE) {
            log.warn("任务退款暂不可用，保留 charged 等待补偿扫描 taskId={}", task.getId());
        } else if (result == QuotaService.RefundStatus.NO_VOUCHER) {
            log.error("任务退款凭证缺失，保留 charged 等待人工核验 taskId={}", task.getId());
        } else {
            log.error("任务退款未完成 taskId={} result={}", task.getId(), result);
        }
        return false;
    }

    /**
     * 外层事务回滚时退款。afterCompletion 只在真正回滚时触发，不会误退已提交任务。
     */
    private void registerRollbackRefund(AiTask task) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
                || !TransactionSynchronizationManager.isActualTransactionActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != TransactionSynchronization.STATUS_COMMITTED) {
                            quotaService.refund(task.getUserId(), String.valueOf(task.getId()),
                                    task.getTaskType());
                        }
                    }
                });
    }

    /**
     * 没有事务时立即执行；有事务时等提交成功再派发，避免异步线程读不到任务。
     */
    private void dispatchAfterCommit(Long taskId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            dispatch(taskId);
                        }
                    });
            return;
        }
        dispatch(taskId);
    }

    /** 把任务交给专用线程池；线程池拒绝时立即走失败退款，避免任务永久卡在 QUEUED。 */
    private void dispatch(Long taskId) {
        try {
            executor.execute(() -> execute(taskId));
        } catch (RuntimeException exception) {
            log.error("AI 任务派发失败 taskId={}", taskId, exception);
            AiTask task = taskMapper.selectById(taskId);
            if (task != null && "QUEUED".equals(task.getStatus())) {
                coordinator.runWithLock(task.getUserId(), () -> {
                    AiTask current = taskMapper.selectById(taskId);
                    if (current != null && "QUEUED".equals(current.getStatus())) {
                        markTaskFailed(current, "dispatch_rejected");
                    }
                });
            }
        }
    }

    /**
     * 从上传文件中抽取文本，优先让模型按六类字段契约解析；
     * 模型降级或输出不可用时才回退到本地规则。
     */
    private PreparedTask prepareResumeParse(AiTask task) {
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        Long resumeId = toLong(input.get("resumeId"));
        String filePath = String.valueOf(input.getOrDefault("filePath", ""));
        String extension = String.valueOf(input.getOrDefault("extension", "txt"));
        UserResume resume = resumeMapper.selectById(resumeId);
        if (resume == null) {
            throw new BizExceptionFactory("简历版本不存在").build();
        }

        Path path = fileStorage.resolve(filePath);
        String text = textExtractor.extract(path, extension);
        if (text.replaceAll("\\s+", "").length() < MIN_RESUME_TEXT_LENGTH) {
            throw new BizExceptionFactory(
                    "未提取到有效简历文本；如果文件是扫描版 PDF 或图片，请上传可复制文字的 PDF/DOCX/TXT")
                    .build();
        }

        List<ParsedEntry> parsed = parseEntriesWithAi(task, text);
        if (parsed.isEmpty()) {
            parsed = parseEntries(text);
        }
        if (parsed.isEmpty()) {
            throw new BizExceptionFactory("未从简历中识别出可入库的能力条目").build();
        }
        return new ResumeParsePrepared(resumeId, limit(text, 60000), parsed);
    }

    /**
     * 解析结果的业务落库阶段，只在用户锁内执行。
     * 去重、插入能力条目和更新上传载体都必须基于最新数据库状态。
     */
    private TaskResult persistResumeParse(AiTask task, ResumeParsePrepared prepared) {
        UserResume resume = resumeMapper.selectById(prepared.resumeId());
        if (resume == null) {
            throw new BizExceptionFactory("简历版本不存在").build();
        }
        /*
         * 先把该用户已有条目一次性读出来建立去重索引，避免每条候选都查一次库。
         * 去重键按文档固定为：用户 + 类型 + 标题 + 时间段（证书用 date）。
         */
        Map<String, AbilityEntry> existing = new LinkedHashMap<>();
        for (AbilityEntry entry : abilityMapper.selectList(new LambdaQueryWrapper<AbilityEntry>()
                .eq(AbilityEntry::getUserId, task.getUserId()))) {
            existing.putIfAbsent(entryKey(entry.getEntryType(), entry.getTitle(),
                    jsonUtils.readMap(entry.getDetailJson())), entry);
        }

        int inserted = 0;
        int skipped = 0;
        Set<String> seenInBatch = new LinkedHashSet<>();
        List<SnapshotRow> rows = new ArrayList<>();
        int order = 1;
        for (ParsedEntry candidate : prepared.entries()) {
            String key = entryKey(candidate.entryType(), candidate.title(), candidate.detail());
            if (!seenInBatch.add(key)) {
                skipped++;
                continue;
            }
            AbilityEntry duplicate = existing.get(key);
            if (duplicate != null) {
                skipped++;
                rows.add(snapshotRow(duplicate, order++));
                continue;
            }
            LocalDateTime now = LocalDateTime.now(clock);
            AbilityEntry entry = new AbilityEntry();
            entry.setUserId(task.getUserId());
            entry.setEntryType(candidate.entryType());
            entry.setTitle(limit(candidate.title(), 500));
            /*
             * detail_json 只保存六类字段契约中的键，不再塞 description/sourceText
             * 这种所有类型共用的“万能正文”。前端动态表单和后续简历合成都会按
             * entryType 读取对应字段。
             */
            entry.setDetailJson(jsonUtils.write(candidate.detail()));
            entry.setSource("ai");
            entry.setStatus("pending");
            entry.setEnabled(1);
            entry.setSortNo(abilityMapper.nextSortNo(task.getUserId()));
            entry.setSourceResumeId(prepared.resumeId());
            entry.setDeleted(0);
            entry.setCreatedAt(now);
            entry.setUpdatedAt(now);
            abilityMapper.insert(entry);
            existing.put(key, entry);
            rows.add(snapshotRow(entry, order++));
            inserted++;
        }

        resume.setStatus("ready");
        resume.setRawText(prepared.text());
        /*
         * 上传版本不能直接把 Word 抽取原文当预览正文：文本框、页眉页脚和表格的
         * XML 顺序不等于阅读顺序，页面会出现“所获荣誉跑到最前面”的乱序。
         * 这里用解析出的结构化条目重新生成分节 Markdown；raw_text 仍保留原文，
         * 供“查看原文”和问题溯源使用。
         */
        resume.setContentJson(jsonUtils.write(snapshotJson(rows)));
        resume.setContentMd(limit(buildParsedMarkdown(resume.getName(), rows), 60000));
        resume.setUpdatedAt(LocalDateTime.now(clock));
        resumeMapper.updateById(resume);
        return new TaskResult(prepared.resumeId(), jsonUtils.write(Map.of(
                "inserted", inserted,
                "skipped", skipped
        )));
    }

    /**
     * 按固定顺序组装草稿。草稿不直接写入 user_resume，用户确认后另存版本。
     */
    private PreparedTask prepareResumeGenerate(AiTask task) {
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        List<Map<String, Object>> entries = castList(input.get("entries"));
        if (entries.isEmpty()) {
            throw new BizExceptionFactory("没有可用于生成简历的条目").build();
        }

        List<Map<String, Object>> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt(item -> typeOrder(String.valueOf(item.get("entryType")))));
        List<Map<String, Object>> items = new ArrayList<>();
        AtomicInteger order = new AtomicInteger(1);
        for (Map<String, Object> row : sorted) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("entryId", toLong(row.get("entryId")));
            item.put("order", order.getAndIncrement());
            item.put("title", String.valueOf(row.getOrDefault("title", "")));
            item.put("text", String.valueOf(row.getOrDefault("text", "")));
            items.add(item);
        }
        String nickname = String.valueOf(input.getOrDefault("nickname", "个人简历"));
        String target = String.valueOf(input.getOrDefault("targetPosition", ""));
        String contentMd = buildResumeMarkdown(nickname, target, items);

        AiGateway.AiResponse response = aiGateway.chat(task.getUserId(), "resume_generate",
                "你是简历编辑。根据岗位优化下面的简历，只输出 JSON 对象，"
                        + "格式为 {\"contentMd\":\"Markdown简历正文\"}。不要输出解释。"
                        + "\n目标岗位：" + target
                        + "\n简历内容：\n" + contentMd,
                String.valueOf(task.getId()));
        boolean degraded = response.degraded();
        if (!degraded) {
            Optional<Map<String, Object>> aiResult = aiJsonParser.readObject(response.text());
            Object aiContent = aiResult.map(value -> value.get("contentMd")).orElse(null);
            if (aiContent instanceof String text && !text.isBlank()) {
                contentMd = limit(text, 30000);
            } else {
                /*
                 * 真实模型返回非 JSON 或缺少 contentMd 时，不能把本地拼接正文
                 * 当作普通成功交付。任务必须失败并退款，或由演示模式明确 degraded。
                 */
                throw new BizExceptionFactory("AI 返回的简历草稿格式不正确").build();
            }
        }
        return new ResumeGeneratePrepared(items, limit(contentMd, 30000), degraded);
    }

    /** 生成任务没有额外业务表写入，只把已验证草稿放入任务结果。 */
    private TaskResult persistResumeGenerate(AiTask task, ResumeGeneratePrepared prepared) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draftTaskId", task.getId());
        result.put("items", prepared.items());
        result.put("contentMd", prepared.contentMd());
        if (prepared.degraded()) {
            result.put("degraded", true);
        }
        return new TaskResult(null, jsonUtils.write(result));
    }

    /**
     * 生成可复算的四维诊断报告。权重固定：技能35%、项目30%、教育20%、表达15%。
     */
    private PreparedTask prepareDiagnosis(AiTask task) {
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        String jd = String.valueOf(input.getOrDefault("jd", ""));
        List<Map<String, Object>> sourceSnapshot = castList(input.get("sourceSnapshot"));
        if (sourceSnapshot.isEmpty()) {
            throw new BizExceptionFactory("简历内容为空，无法诊断").build();
        }

        List<String> jdSkills = extractSkills(jd);
        int skillScore = scoreSkills(sourceSnapshot, jdSkills);
        int projectScore = scoreProjects(sourceSnapshot);
        int educationScore = scoreEducation(sourceSnapshot);
        int expressionScore = scoreExpression(sourceSnapshot);
        int total = BigDecimal.valueOf(skillScore * 0.35 + projectScore * 0.30
                        + educationScore * 0.20 + expressionScore * 0.15)
                .setScale(0, RoundingMode.HALF_UP).intValue();

        List<Map<String, Object>> dims = new ArrayList<>(List.of(
                dim("skill", "技能匹配", 0.35, skillScore),
                dim("project", "项目经历", 0.30, projectScore),
                dim("education", "教育背景", 0.20, educationScore),
                dim("expression", "表达质量", 0.15, expressionScore)
        ));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : sourceSnapshot) {
            String original = String.valueOf(row.getOrDefault("text", ""));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("entryId", toLong(row.get("entryId")));
            item.put("original", original);
            item.put("rewrite", rewrite(original));
            item.put("problem", original.matches(".*\\d+.*")
                    ? "职责描述较完整，但结果与职责的层次还可以更清晰。"
                    : "缺少可量化结果，招聘方难以判断贡献大小。");
            item.put("suggestion", "建议采用“动作 + 技术方案 + 量化结果”的句式。");
            item.put("verdict", "rewritten");
            item.put("adopted", false);
            items.add(item);
        }

        AiGateway.AiResponse response = aiGateway.chat(task.getUserId(), "diagnose",
                "你是简历诊断专家。只输出 JSON 对象，格式为："
                        + "{\"score\":0到100的整数,\"dims\":[{\"key\":\"skill|project|education|expression\","
                        + "\"name\":\"维度名\",\"weight\":小数,\"score\":0到100的整数}],"
                        + "\"items\":[{\"entryId\":数字,\"original\":\"原文\",\"rewrite\":\"改写\","
                        + "\"problem\":\"问题\",\"suggestion\":\"建议\"}]}。"
                        + "必须给出 4 个维度和每个原始条目的改写建议。"
                        + "\nJD：\n" + limit(jd, 4000)
                        + "\n简历条目：\n" + limit(jsonUtils.write(sourceSnapshot), 12000),
                String.valueOf(task.getId()));
        boolean degraded = response.degraded();
        if (!response.degraded()) {
            Optional<Map<String, Object>> aiResult = aiJsonParser.readObject(response.text());
            if (aiResult.isPresent()) {
                Map<String, Object> ai = aiResult.get();
                List<Map<String, Object>> aiDims = normalizeAiDims(castList(ai.get("dims")));
                List<Map<String, Object>> aiItems = normalizeAiItems(
                        castList(ai.get("items")), sourceSnapshot);
                if (!aiDims.isEmpty() && !aiItems.isEmpty()) {
                    dims = aiDims;
                    items = aiItems;
                    // 模型自报 score 只作为展示参考语义，不参与落库总分。
                    total = weightedTotal(aiDims);
                    degraded = false;
                } else {
                    // 模型返回了 JSON，但结构不符合四维诊断契约，按降级处理。
                    degraded = true;
                }
            } else {
                degraded = true;
            }
        }
        return new DiagnosisPrepared(jd, sourceSnapshot, total, dims, items, degraded);
    }

    /**
     * 诊断结果业务落库。按 taskId 幂等，超时与 Worker 晚到竞争时不会重复插入。
     */
    private TaskResult persistDiagnosis(AiTask task, DiagnosisPrepared prepared) {
        ResumeDiagnoseRecord existing = diagnoseMapper.selectOne(
                new LambdaQueryWrapper<ResumeDiagnoseRecord>()
                        .eq(ResumeDiagnoseRecord::getTaskId, task.getId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return new TaskResult(existing.getId(), null);
        }
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("score", prepared.total());
        report.put("dims", prepared.dims());
        report.put("items", prepared.items());
        report.put("skipped", List.of());
        report.put("sourceSnapshot", prepared.sourceSnapshot());

        LocalDateTime now = LocalDateTime.now(clock);
        ResumeDiagnoseRecord record = new ResumeDiagnoseRecord();
        record.setUserId(task.getUserId());
        record.setUsernameSnapshot(String.valueOf(input.getOrDefault("usernameSnapshot", "")));
        record.setPositionSnapshot(String.valueOf(input.getOrDefault("positionSnapshot", "")));
        record.setResumeId(toLong(input.get("resumeId")));
        record.setJobTargetId(nullableLong(input.get("jobTargetId")));
        record.setDeliveryId(nullableLong(input.get("deliveryId")));
        record.setTaskId(task.getId());
        record.setScore(prepared.total());
        record.setReportJson(jsonUtils.write(report));
        record.setStatus(prepared.degraded() ? "degraded" : "success");
        record.setCostSeconds(Math.max(1, (int) java.time.Duration.between(
                task.getStartedAt(), now).toSeconds()));
        record.setTokens(estimateTokens(prepared.jd())
                + prepared.sourceSnapshot().size() * 120);
        record.setCreatedAt(now);
        diagnoseMapper.insert(record);

        return new TaskResult(record.getId(), null);
    }

    /**
     * 根据岗位技能生成 5/6 道面试题，结果在任务成功后可直接轮询获取。
     */
    private PreparedTask prepareInterviewGen(AiTask task) {
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        String jd = String.valueOf(input.getOrDefault("jd", ""));
        String focus = String.valueOf(input.getOrDefault("focus", "comprehensive"));
        List<Map<String, Object>> abilities = castList(input.get("abilities"));
        List<String> skills = extractSkills(jd);
        if (skills.isEmpty()) {
            skills = List.of("Java", "MySQL", "项目经历");
        }
        List<Map<String, Object>> questions = new ArrayList<>();
        int count = jd.length() >= 50 ? 6 : 5;
        List<String> categories = List.of("深挖", "八股", "行为");
        for (int i = 0; i < count; i++) {
            String skill = skills.get(i % skills.size());
            String category = categories.get(i % categories.size());
            String question = switch (category) {
                case "深挖" -> "请结合项目说明你在 " + skill + " 方面做过的最有挑战的一次优化。";
                case "八股" -> "请解释 " + skill + " 的核心原理，以及在生产环境中常见的坑。";
                default -> "讲一次你在团队协作中推动技术方案落地的经历，你承担了什么角色？";
            };
            questions.add(Map.of(
                    "no", i + 1,
                    "category", category,
                    "question", question
            ));
        }

        AiGateway.AiResponse response = aiGateway.chat(task.getUserId(), "interview_gen",
                "你是资深技术面试官。只输出 JSON 对象，格式为："
                        + "{\"questions\":[{\"no\":1,\"category\":\"深挖|八股|行为\","
                        + "\"question\":\"题目\"}]}。"
                        + "题目数量必须是 " + count + " 道；深挖题要结合候选人的真实经历，"
                        + "八股题要覆盖 JD 核心技能，行为题要考察协作和落地能力。"
                        + "\n面试侧重：" + focus
                        + "\n岗位 JD：\n" + limit(jd, 5000)
                        + "\n已确认能力条目：\n" + limit(jsonUtils.write(abilities), 6000),
                String.valueOf(task.getId()));
        if (!response.degraded()) {
            List<Map<String, Object>> aiQuestions = aiJsonParser.readObject(response.text())
                    .map(value -> castList(value.get("questions")))
                    .orElseGet(() -> aiJsonParser.readArray(response.text()).orElse(List.of()));
            List<Map<String, Object>> normalized = normalizeAiQuestions(aiQuestions);
            if (normalized.size() >= 5 && normalized.size() <= 6) {
                questions = normalized;
            }
        }
        return new InterviewGenPrepared(questions);
    }

    /** 题单只在成功终态落库，避免失败任务留下不可用面试记录。 */
    private TaskResult persistInterviewGen(AiTask task, InterviewGenPrepared prepared) {
        Map<String, Object> input = jsonUtils.readMap(task.getInputSnapshot());
        LocalDateTime now = LocalDateTime.now(clock);
        MockInterviewRecord record = new MockInterviewRecord();
        record.setUserId(task.getUserId());
        record.setDeliveryId(toLong(input.get("deliveryId")));
        record.setJobTargetId(toLong(input.get("jobTargetId")));
        record.setQuestionsJson(jsonUtils.write(prepared.questions()));
        record.setAnswersJson("[]");
        record.setFeedbackJson("[]");
        record.setRequestLogJson("[]");
        record.setProgressIndex(0);
        record.setArchived(0);
        record.setStatus("created");
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        interviewMapper.insert(record);

        return new TaskResult(record.getId(), null);
    }

    /**
     * 让模型按六类字段契约输出结构化能力条目。
     *
     * <p>旧协议只返回 title + 一段 text，后端只能把所有内容塞进 description，
     * 所以前端教育/实习/项目表单里的学校、公司、岗位、时间段必然为空。这里把
     * 协议升级为 fields 对象，并在落库前逐条校验必填字段。</p>
     */
    private List<ParsedEntry> parseEntriesWithAi(AiTask task, String text) {
        String prompt = """
                你是资深简历解析器。输入可能来自 Word 文本框，段落顺序可能错乱，
                请按语义重新归类，不要照抄原始顺序。

                只输出一个合法 JSON 对象，不要输出解释，不要使用 Markdown 代码块。
                格式：
                {"entries":[
                  {"entryType":"education","title":"","fields":{"school":"","major":"","degree":"","period":"","gpa":""}},
                  {"entryType":"internship","title":"","fields":{"company":"","role":"","tech":"","period":"","description":"","result":""}},
                  {"entryType":"project","title":"","fields":{"name":"","role":"","tech":"","period":"","description":"","result":""}},
                  {"entryType":"skill","title":"","fields":{"level":"","years":""}},
                  {"entryType":"certificate","title":"","fields":{"level":"","date":""}},
                  {"entryType":"other","title":"","fields":{"description":""}}
                ]}

                规则：
                1. entryType 只能是 education/internship/project/skill/certificate/other。
                2. fields 只能使用上面列出的键，禁止新增键。
                3. 不得编造简历里没有的信息；没有的字段返回空字符串。
                4. education 的学校、专业、时间必须有值；degree 只填本科/硕士/大专/博士等原文。
                5. internship 必须有公司、岗位、时间；工作内容放 description，成果放 result。
                6. project 必须有项目名称和角色；技术栈放 tech，时间放 period，描述放 description，成果放 result。
                7. skill 必须逐项输出：每个技能单独一条，title 写技能名（如 Java、Spring Boot、MySQL），
                   不要输出“后端开发技能”这种分类大组。level 只能从 了解/熟悉/熟练/精通 中选一个；
                   years 只有简历明确写年限时才填 0-80 的整数，否则空字符串。
                8. certificate 的 title 写证书/荣誉名称，level 写级别（国家级/省级/校级/其他），
                   date 写取得时间；必须有 level 和 date。
                9. 主修课程、自我评价、个人优势等无法归入前五类的内容，用 other，
                   title 概括，description 保留原文。
                10. period/date 保留简历原文格式，例如 2024.12-2025.02、27届。
                11. 最多 30 条。若某条缺少必填字段，宁可不输出，也不要编造。

                简历文本：
                """ + limit(text, 9000);
        AiGateway.AiResponse response = aiGateway.chat(task.getUserId(), "resume_parse",
                prompt,
                String.valueOf(task.getId()));
        if (response.degraded()) {
            return List.of();
        }
        Optional<Map<String, Object>> root = aiJsonParser.readObject(response.text());
        List<Map<String, Object>> rows = root
                .map(value -> castList(value.get("entries")))
                .orElse(List.of());
        /*
         * 同一批内的重复不在解析层吞掉，统一交给 persistResumeParse 的
         * seenInBatch 计数，这样 resultData.skipped 才能反映真实跳过数量。
         */
        List<ParsedEntry> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (result.size() >= 30) {
                break;
            }
            String entryType = String.valueOf(row.getOrDefault("entryType", "other"));
            if (!AbilityFieldContract.supports(entryType)) {
                continue;
            }
            Map<String, Object> rawFields = castMap(row.get("fields"));
            if (rawFields.isEmpty()) {
                /*
                 * 兼容少数模型把 fields 展开到顶层的输出；但必须剔除控制字段，
                 * 防止 entryType/title 被当成业务字段写进 detail_json。
                 */
                rawFields = new LinkedHashMap<>(row);
                rawFields.remove("entryType");
                rawFields.remove("title");
                rawFields.remove("text");
                rawFields.remove("sourceText");
            }
            AbilityFieldContract.Normalized normalized =
                    AbilityFieldContract.normalize(entryType, rawFields, false);
            if (!normalized.valid()) {
                log.debug("跳过无法结构化的简历条目 type={} reason={}",
                        entryType, normalized.message());
                continue;
            }
            String rawTitle = String.valueOf(row.getOrDefault("title", "")).trim();
            String title = AbilityFieldContract.buildTitle(
                    entryType, rawTitle, normalized.detail());
            if (title.isBlank()) {
                continue;
            }
            ParsedEntry entry = new ParsedEntry(entryType, limit(title, 500), normalized.detail());
            result.add(entry);
        }
        return result;
    }

    /**
     * 将模型题单规范化成数据库/前端约定的中文字段；不合法题单整体丢弃。
     */
    private List<Map<String, Object>> normalizeAiQuestions(List<Map<String, Object>> rows) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String question = String.valueOf(row.getOrDefault("question", "")).trim();
            if (question.isBlank()) {
                continue;
            }
            String category = switch (String.valueOf(row.getOrDefault("category", ""))) {
                case "深挖", "technical_deep_dive" -> "深挖";
                case "八股", "fundamentals" -> "八股";
                case "行为", "behavioral" -> "行为";
                default -> null;
            };
            if (category == null) {
                continue;
            }
            result.add(Map.of(
                    "no", result.size() + 1,
                    "category", category,
                    "question", limit(question, 500)
            ));
        }
        return result;
    }

    private Integer intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? null : Integer.valueOf(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * 诊断维度必须是固定的四个 key；权重由服务端固定，模型只能影响评分和文案。
     */
    private List<Map<String, Object>> normalizeAiDims(List<Map<String, Object>> rows) {
        Map<String, Integer> scoreByKey = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.getOrDefault("key", ""));
            Integer score = intValue(row.get("score"));
            if (!Set.of("skill", "project", "education", "expression").contains(key)
                    || score == null || score < 0 || score > 100) {
                continue;
            }
            scoreByKey.putIfAbsent(key, score);
        }
        if (scoreByKey.size() != 4) {
            return List.of();
        }
        return List.of(
                dim("skill", "技能匹配", 0.35, scoreByKey.get("skill")),
                dim("project", "项目经历", 0.30, scoreByKey.get("project")),
                dim("education", "教育背景", 0.20, scoreByKey.get("education")),
                dim("expression", "表达质量", 0.15, scoreByKey.get("expression"))
        );
    }

    /**
     * 诊断条目必须和原始快照一一对应，避免模型编造 entryId 或漏掉用户经历。
     */
    private List<Map<String, Object>> normalizeAiItems(List<Map<String, Object>> rows,
                                                       List<Map<String, Object>> sourceSnapshot) {
        Map<Long, Map<String, Object>> sourceById = new LinkedHashMap<>();
        for (Map<String, Object> source : sourceSnapshot) {
            sourceById.put(toLong(source.get("entryId")), source);
        }
        Map<Long, Map<String, Object>> byEntryId = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Long entryId;
            try {
                entryId = nullableLong(row.get("entryId"));
            } catch (RuntimeException exception) {
                continue;
            }
            if (entryId == null || !sourceById.containsKey(entryId)) {
                continue;
            }
            String original = String.valueOf(sourceById.get(entryId).getOrDefault("text", ""));
            String rewrite = String.valueOf(row.getOrDefault("rewrite", "")).trim();
            String problem = String.valueOf(row.getOrDefault("problem", "")).trim();
            String suggestion = String.valueOf(row.getOrDefault("suggestion", "")).trim();
            if (rewrite.isBlank()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("entryId", entryId);
            item.put("original", original);
            item.put("rewrite", limit(rewrite, 2000));
            item.put("problem", problem.isBlank() ? "模型未返回问题描述。" : limit(problem, 500));
            item.put("suggestion", suggestion.isBlank()
                    ? "建议补充动作、技术方案和量化结果。" : limit(suggestion, 500));
            item.put("verdict", "rewritten");
            item.put("adopted", false);
            byEntryId.putIfAbsent(entryId, item);
        }
        if (byEntryId.size() != sourceById.size()) {
            return List.of();
        }
        return new ArrayList<>(byEntryId.values());
    }

    private Map<String, Object> toTaskData(AiTask task) {
        boolean expired = task.getCreatedAt() != null
                && task.getCreatedAt().isBefore(LocalDateTime.now(clock).minusDays(RESULT_KEEP_DAYS));
        Object resultData = null;
        if (!expired && "SUCCESS".equals(task.getStatus()) && task.getResultJson() != null) {
            resultData = jsonUtils.readMap(task.getResultJson());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getId());
        data.put("taskType", task.getTaskType());
        data.put("status", task.getStatus());
        data.put("progress", task.getProgress());
        data.put("failReason", task.getFailReason());
        data.put("bizId", task.getBizId());
        data.put("resultId", expired ? null : task.getResultRef());
        data.put("resultData", resultData);
        data.put("resultExpired", expired);
        data.put("readFlag", task.getReadFlag());
        data.put("createdAt", task.getCreatedAt());
        data.put("finishedAt", task.getFinishedAt());
        return data;
    }

    private List<ParsedEntry> parseEntries(String text) {
        List<ParsedEntry> result = new ArrayList<>();
        String[] blocks = text.split("\\n{2,}");
        for (String block : blocks) {
            String clean = block.replaceAll("\\s+", " ").trim();
            if (clean.length() < 8) {
                continue;
            }
            String type = classify(clean);
            String title = buildTitle(clean, type);
            Map<String, Object> detail;
            if ("skill".equals(type)) {
                /*
                 * 本地后备规则只能可靠判断“这是一条技能”，无法像模型一样拆出
                 * 公司/岗位/时间段。技能至少给出合法 level，其他类型统一落到
                 * other，避免生成公司、岗位全空的假实习条目。
                 */
                detail = new LinkedHashMap<>();
                detail.put("level", localSkillLevel(clean));
                detail.put("years", "");
            } else {
                type = "other";
                detail = Map.of("description", limit(clean, 2000));
            }
            result.add(new ParsedEntry(type, limit(title, 500), detail));
            if (result.size() >= 30) {
                break;
            }
        }
        if (result.isEmpty()) {
            result.add(new ParsedEntry("other", "简历导入内容",
                    Map.of("description", limit(text, 2000))));
        }
        return result;
    }

    private String localSkillLevel(String text) {
        if (text.contains("精通")) {
            return "精通";
        }
        if (text.contains("熟练") || text.contains("掌握")) {
            return "熟练";
        }
        if (text.contains("熟悉")) {
            return "熟悉";
        }
        return "了解";
    }

    private String classify(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (text.contains("大学") || text.contains("学院") || lower.contains("gpa")) {
            return "education";
        }
        if (text.contains("实习") || text.contains("公司")) {
            return "internship";
        }
        if (text.contains("项目") || lower.contains("项目负责人")) {
            return "project";
        }
        if (text.contains("技能") || text.contains("熟悉") || text.contains("掌握")) {
            return "skill";
        }
        if (text.contains("证书") || text.contains("六级") || text.contains("认证")) {
            return "certificate";
        }
        return "other";
    }

    private String buildTitle(String text, String type) {
        String[] pieces = text.split("[，。；：|]");
        String base = pieces.length == 0 ? text : pieces[0];
        base = base.trim();
        if (base.length() > 80) {
            base = base.substring(0, 80);
        }
        return base.isBlank() ? "未命名" + type : base;
    }

    private int typeOrder(String type) {
        return switch (type) {
            case "education" -> 1;
            case "internship" -> 2;
            case "project" -> 3;
            case "skill" -> 4;
            case "certificate" -> 5;
            default -> 6;
        };
    }

    /**
     * 文档规定的去重键：用户 + 类型 + 标题 + 时间段。
     * 用户维度由查询条件保证，这里只拼后三段。
     */
    private String entryKey(String entryType, String title, Map<String, Object> detail) {
        String type = entryType == null ? "" : entryType.trim();
        String period = detail == null || !AbilityFieldContract.supports(type)
                ? "" : AbilityFieldContract.dedupePeriod(type, detail);
        return type + "\u0000"
                + (title == null ? "" : title.trim().toLowerCase(Locale.ROOT))
                + "\u0000"
                + period.trim().toLowerCase(Locale.ROOT);
    }

    private SnapshotRow snapshotRow(AbilityEntry entry, int order) {
        return new SnapshotRow(
                entry.getId(),
                entry.getEntryType(),
                entry.getTitle(),
                jsonUtils.readMap(entry.getDetailJson()),
                order);
    }

    private List<Map<String, Object>> snapshotJson(List<SnapshotRow> rows) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (SnapshotRow row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("entryId", row.entryId());
            item.put("order", row.order());
            item.put("title", row.title());
            item.put("text", AbilityFieldContract.text(row.entryType(), row.detail()));
            items.add(item);
        }
        return items;
    }

    /**
     * 上传解析版本的可读预览。
     *
     * <p>不再把 Word 抽取原文直接塞进 content_md，而是按六类分组重新排版。
     * 这样即使原文件文本框的 XML 顺序错乱，预览仍按“教育→实习→项目→技能→
     * 证书→其他”的阅读顺序展示。</p>
     */
    private String buildParsedMarkdown(String name, List<SnapshotRow> rows) {
        String title = name == null || name.isBlank() ? "个人简历" : name.trim();
        StringBuilder markdown = new StringBuilder("# ").append(title).append("\n\n");

        for (String entryType : AbilityFieldContract.typeOrder()) {
            List<SnapshotRow> group = rows.stream()
                    .filter(row -> entryType.equals(row.entryType()))
                    .toList();
            if (group.isEmpty()) {
                continue;
            }
            markdown.append("## ").append(AbilityFieldContract.sectionTitle(entryType))
                    .append("\n\n");
            for (SnapshotRow row : group) {
                if (AbilityFieldContract.SKILL.equals(entryType)
                        || AbilityFieldContract.CERTIFICATE.equals(entryType)) {
                    markdown.append("- ").append(row.title());
                    String summary = AbilityFieldContract.summary(entryType, row.detail());
                    if (!summary.isBlank()) {
                        markdown.append("：").append(summary);
                    }
                    markdown.append("\n");
                    continue;
                }

                markdown.append("### ").append(row.title()).append("\n");
                for (AbilityFieldContract.FieldSpec field
                        : AbilityFieldContract.markdownFields(entryType)) {
                    String value = AbilityFieldContract.clean(row.detail().get(field.key()));
                    if (value.isBlank()) {
                        continue;
                    }
                    markdown.append("- ").append(field.label()).append("：")
                            .append(value).append("\n");
                }
                markdown.append("\n");
            }
            markdown.append("\n");
        }
        return markdown.toString().trim() + "\n";
    }

    private String buildResumeMarkdown(String nickname, String target,
                                       List<Map<String, Object>> items) {
        StringBuilder markdown = new StringBuilder("# ").append(nickname).append("\n\n");
        if (!target.isBlank()) {
            markdown.append("## 求职意向\n").append(target).append("\n\n");
        }
        for (Map<String, Object> item : items) {
            markdown.append("## ").append(item.get("title")).append("\n")
                    .append("- ").append(item.get("text")).append("\n\n");
        }
        return markdown.toString();
    }

    private List<String> extractSkills(String jd) {
        List<String> result = new ArrayList<>();
        for (String skill : KNOWN_SKILLS) {
            if (jd.toLowerCase(Locale.ROOT).contains(skill.toLowerCase(Locale.ROOT))) {
                result.add(skill);
            }
        }
        return result;
    }

    private int scoreSkills(List<Map<String, Object>> entries, List<String> jdSkills) {
        if (jdSkills.isEmpty()) {
            return 72;
        }
        String resumeText = jsonUtils.write(entries).toLowerCase(Locale.ROOT);
        long matched = jdSkills.stream()
                .filter(skill -> resumeText.contains(skill.toLowerCase(Locale.ROOT)))
                .count();
        return (int) Math.min(98, 45 + Math.round(53.0 * matched / jdSkills.size()));
    }

    private int scoreProjects(List<Map<String, Object>> entries) {
        long count = entries.stream().filter(row ->
                "project".equals(String.valueOf(row.get("entryType")))
                        || "internship".equals(String.valueOf(row.get("entryType")))).count();
        long quantified = entries.stream().filter(row ->
                NUMBER_PATTERN.matcher(String.valueOf(row.get("text"))).find()).count();
        return (int) Math.min(96, 45 + count * 10 + quantified * 5);
    }

    private int scoreEducation(List<Map<String, Object>> entries) {
        boolean hasEducation = entries.stream().anyMatch(row ->
                "education".equals(String.valueOf(row.get("entryType")))
                        || String.valueOf(row.get("title")).contains("大学")
                        || String.valueOf(row.get("title")).contains("学院"));
        return hasEducation ? 80 : 58;
    }

    private int scoreExpression(List<Map<String, Object>> entries) {
        int totalLength = entries.stream()
                .mapToInt(row -> String.valueOf(row.get("text")).length()).sum();
        int quantified = (int) entries.stream()
                .filter(row -> NUMBER_PATTERN.matcher(String.valueOf(row.get("text"))).find())
                .count();
        return Math.min(94, 50 + Math.min(20, totalLength / 40) + quantified * 4);
    }

    private Map<String, Object> dim(String key, String name, double weight, int score) {
        Map<String, Object> dim = new LinkedHashMap<>();
        dim.put("key", key);
        dim.put("name", name);
        dim.put("weight", weight);
        dim.put("score", score);
        return dim;
    }

    /** 按固定权重从四个规范维度复算总分，模型返回的 score 字段不参与。 */
    private int weightedTotal(List<Map<String, Object>> dims) {
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (Map<String, Object> dim : dims) {
            Integer score = intValue(dim.get("score"));
            scores.put(String.valueOf(dim.get("key")), score == null ? 0 : score);
        }
        int skill = scores.getOrDefault("skill", 0);
        int project = scores.getOrDefault("project", 0);
        int education = scores.getOrDefault("education", 0);
        int expression = scores.getOrDefault("expression", 0);
        return BigDecimal.valueOf(skill * 0.35 + project * 0.30
                        + education * 0.20 + expression * 0.15)
                .setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private String rewrite(String original) {
        String clean = original.replaceAll("^(参与|负责|完成)", "").trim();
        if (NUMBER_PATTERN.matcher(clean).find()) {
            return "主导" + clean;
        }
        return "负责" + clean + "，并补充可量化的业务结果。";
    }

    private int estimateTokens(String text) {
        return text == null ? 0 : Math.max(1, text.length() / 3);
    }

    private List<Map<String, Object>> castList(Object value) {
        if (value instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    map.forEach((key, content) -> row.put(String.valueOf(key), content));
                    result.add(row);
                }
            }
            return result;
        }
        return List.of();
    }

    private Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, content) -> result.put(String.valueOf(key), content));
            return result;
        }
        return Map.of();
    }

    private Long toLong(Object value) {
        if (value == null) {
            throw new IllegalArgumentException("缺少ID");
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(String.valueOf(value));
    }

    private Long nullableLong(Object value) {
        return value == null ? null : toLong(value);
    }

    private String safeMessage(Exception exception) {
        if (exception.getMessage() == null || exception.getMessage().isBlank()) {
            return "任务执行失败";
        }
        return exception.getMessage();
    }

    private String limit(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private record ParsedEntry(String entryType, String title, Map<String, Object> detail) {
    }

    /** prepare 阶段产出的纯内存结果，所有业务表写入统一留到 persist 阶段。 */
    private sealed interface PreparedTask permits ResumeParsePrepared,
            ResumeGeneratePrepared, DiagnosisPrepared, InterviewGenPrepared {
    }

    private record ResumeParsePrepared(Long resumeId, String text,
                                       List<ParsedEntry> entries) implements PreparedTask {
    }

    private record ResumeGeneratePrepared(List<Map<String, Object>> items,
                                          String contentMd,
                                          boolean degraded) implements PreparedTask {
    }

    private record DiagnosisPrepared(String jd,
                                     List<Map<String, Object>> sourceSnapshot,
                                     int total,
                                     List<Map<String, Object>> dims,
                                     List<Map<String, Object>> items,
                                     boolean degraded) implements PreparedTask {
    }

    private record InterviewGenPrepared(List<Map<String, Object>> questions)
            implements PreparedTask {
    }

    private record SnapshotRow(Long entryId, String entryType, String title,
                               Map<String, Object> detail, int order) {
    }

    private record TaskResult(Long resultRef, String resultJson) {
    }

    /**
     * 小型工厂只用于把运行期错误信息包装成统一业务异常，避免在深层私有方法重复 new。
     */
    private static final class BizExceptionFactory {
        private final String message;

        private BizExceptionFactory(String message) {
            this.message = message;
        }

        private BizException build() {
            return BizException.business(message);
        }
    }
}
