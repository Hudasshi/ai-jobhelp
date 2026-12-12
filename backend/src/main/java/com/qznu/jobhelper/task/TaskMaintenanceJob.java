package com.qznu.jobhelper.task;

import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.resume.entity.UserResume;
import com.qznu.jobhelper.resume.mapper.UserResumeMapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.file.FileStorage;
import com.qznu.jobhelper.support.log.SystemLogService;
import com.qznu.jobhelper.support.log.mapper.SystemLogMapper;
import com.qznu.jobhelper.task.entity.AiTask;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import com.qznu.jobhelper.task.mapper.AiTaskMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.regex.Pattern;

/**
 * AI 任务与数据生命周期维护作业。
 *
 * <p>所有配置项都必须真正生效，而不是只出现在管理端页面：
 * <ul>
 *   <li>{@code ai.task.timeout-min}：任务创建时写入 timeout_at，本作业扫描并退款；</li>
 *   <li>{@code file.keep-days}：清理上传文件并置空 user_resume.file_path；</li>
 *   <li>{@code log.ai.keep-days}：删除过期 ai_call_log；</li>
 *   <li>诊断报告、面试正文、任务正文固定保留 180 天；</li>
 *   <li>失败退款补偿每分钟重试，Redis 暂时故障不会永久吞掉用户配额。</li>
 * </ul>
 *
 * <p>作业本身不持有长事务：每条任务/每个文件独立处理，单条失败不会中断整批。
 * 这样课堂演示时 Redis 或某个文件被占用，也不会让后续数据永远清不掉。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.maintenance.enabled", havingValue = "true")
public class TaskMaintenanceJob {

    private static final int BATCH_SIZE = 100;
    private static final int CLEAN_BATCH_SIZE = 500;
    private static final int MAX_BATCHES = 20;
    private static final int CONTENT_KEEP_DAYS = 180;
    private static final int SYSTEM_LOG_KEEP_DAYS = 180;
    private static final Pattern STORED_FILE_PATTERN = Pattern.compile(
            "^[0-9a-fA-F-]{36}\\.(pdf|docx|txt)$");

    private final AiTaskMapper taskMapper;
    private final AiCallLogMapper aiCallLogMapper;
    private final SystemLogMapper systemLogMapper;
    private final UserResumeMapper userResumeMapper;
    private final ResumeDiagnoseRecordMapper diagnoseMapper;
    private final MockInterviewRecordMapper interviewMapper;
    private final TaskService taskService;
    private final ConfigService configService;
    private final FileStorage fileStorage;
    private final SystemLogService systemLogService;
    private final Clock clock;

    /**
     * 通过构造器注入维护作业所需的 Mapper、配置和存储端口。
     *
     * <p>所有依赖都由 Spring 管理，Clock 也通过 Bean 注入，便于测试中冻结时间。</p>
     */
    public TaskMaintenanceJob(AiTaskMapper taskMapper,
                              AiCallLogMapper aiCallLogMapper,
                              SystemLogMapper systemLogMapper,
                              UserResumeMapper userResumeMapper,
                              ResumeDiagnoseRecordMapper diagnoseMapper,
                              MockInterviewRecordMapper interviewMapper,
                              TaskService taskService,
                              ConfigService configService,
                              FileStorage fileStorage,
                              SystemLogService systemLogService,
                              Clock clock) {
        this.taskMapper = taskMapper;
        this.aiCallLogMapper = aiCallLogMapper;
        this.systemLogMapper = systemLogMapper;
        this.userResumeMapper = userResumeMapper;
        this.diagnoseMapper = diagnoseMapper;
        this.interviewMapper = interviewMapper;
        this.taskService = taskService;
        this.configService = configService;
        this.fileStorage = fileStorage;
        this.systemLogService = systemLogService;
        this.clock = clock;
    }

    /**
     * 每分钟扫描超时任务。真正的终态判断和退款在 TaskService 内完成，
     * 扫描器只负责发现候选，避免扫描与 Worker 之间的覆盖竞态。
     */
    @Scheduled(fixedDelayString = "${app.maintenance.timeout-interval-ms:60000}")
    public void scanTimeouts() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<AiTask> candidates = taskMapper.selectTimedOut(now, BATCH_SIZE);
        int processed = 0;
        for (AiTask candidate : candidates) {
            try {
                if (taskService.timeoutTask(candidate.getId())) {
                    processed++;
                }
            } catch (RuntimeException exception) {
                log.error("超时任务处理失败 taskId={}", candidate.getId(), exception);
            }
        }
        if (processed > 0) {
            log.info("超时任务扫描完成 candidates={} processed={}", candidates.size(), processed);
        }
    }

    /**
     * 每分钟补偿失败交易。任务先提交 FAIL，再退款；Redis 异常时保留 charged，
     * 由这里持续重试，直到凭证明确返回 REFUNDED/ALREADY_REFUNDED/STALE。
     */
    @Scheduled(fixedDelayString = "${app.maintenance.refund-interval-ms:60000}")
    public void compensateRefunds() {
        List<AiTask> candidates = taskMapper.selectRefundPending(BATCH_SIZE);
        int processed = 0;
        for (AiTask candidate : candidates) {
            try {
                if (taskService.compensateRefund(candidate.getId())) {
                    processed++;
                }
            } catch (RuntimeException exception) {
                log.error("失败任务退款补偿异常 taskId={}", candidate.getId(), exception);
            }
        }
        if (processed > 0) {
            log.info("失败任务退款补偿完成 candidates={} processed={}",
                    candidates.size(), processed);
        }
    }

    /**
     * 每日 03:00 清理过期文件。文件删除成功且复核不存在后，才清空 file_path；
     * 删除失败保留路径，下一轮继续重试。
     */
    @Scheduled(cron = "${app.maintenance.daily-cron:0 0 3 * * ?}", zone = "Asia/Shanghai")
    public void cleanExpiredFiles() {
        int keepDays = safeInt("file.keep-days", 90, 1, 3650);
        LocalDateTime cutoff = LocalDateTime.now(clock).minusDays(keepDays);
        int scanned = 0;
        int cleaned = 0;
        int failed = 0;

        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            List<UserResume> rows = userResumeMapper.selectFileCleanCandidates(
                    cutoff, CLEAN_BATCH_SIZE);
            if (rows.isEmpty()) {
                break;
            }
            scanned += rows.size();
            for (UserResume row : rows) {
                try {
                    String relativePath = row.getFilePath();
                    if (relativePath == null || relativePath.isBlank()) {
                        continue;
                    }
                    Path absolute = fileStorage.resolve(relativePath);
                    Files.deleteIfExists(absolute);
                    if (Files.exists(absolute)) {
                        failed++;
                        log.warn("过期文件仍然存在，保留路径等待重试 resumeId={}", row.getId());
                        continue;
                    }
                    if (userResumeMapper.clearFilePath(
                            row.getId(), relativePath, cutoff) > 0) {
                        cleaned++;
                    } else {
                        failed++;
                    }
                } catch (Exception exception) {
                    failed++;
                    log.warn("过期文件清理失败 resumeId={}", row.getId(), exception);
                }
            }
            if (rows.size() < CLEAN_BATCH_SIZE) {
                break;
            }
        }

        try {
            int[] orphan = cleanOrphanFiles();
            scanned += orphan[0];
            cleaned += orphan[1];
            failed += orphan[2];
        } catch (RuntimeException exception) {
            failed++;
            log.error("孤儿文件扫描失败", exception);
        }

        systemLogService.write(null, "system", "file_clean", failed == 0, null,
                "scanned=" + scanned + ",cleaned=" + cleaned
                        + ",failed=" + failed + ",keepDays=" + keepDays);
        log.info("文件清理完成 scanned={} cleaned={} failed={} keepDays={}",
                scanned, cleaned, failed, keepDays);
    }

    /**
     * 删除超过 24 小时且没有任何数据库引用的 UUID 文件。注销后文件删除失败、
     * 或上传回滚留下文件时，这一轮扫描会继续兜底。
     */
    private int[] cleanOrphanFiles() {
        LocalDateTime graceCutoff = LocalDateTime.now(clock).minusHours(24);
        Set<String> referenced = new HashSet<>(userResumeMapper.selectAllFilePaths());
        int scanned = 0;
        int cleaned = 0;
        int failed = 0;
        for (String name : fileStorage.listStoredFileNames()) {
            if (!STORED_FILE_PATTERN.matcher(name).matches() || referenced.contains(name)) {
                continue;
            }
            try {
                Path file = fileStorage.resolve(name);
                if (Files.getLastModifiedTime(file).toInstant()
                        .isAfter(graceCutoff.atZone(clock.getZone()).toInstant())) {
                    continue;
                }
                scanned++;
                Files.deleteIfExists(file);
                if (Files.exists(file)) {
                    failed++;
                    log.warn("孤儿文件仍然存在，等待下一轮重试 file={}", name);
                } else {
                    cleaned++;
                }
            } catch (Exception exception) {
                failed++;
                log.warn("孤儿文件删除失败 file={}", name, exception);
            }
        }
        if (scanned > 0) {
            log.info("孤儿文件扫描完成 scanned={} cleaned={} failed={}",
                    scanned, cleaned, failed);
        }
        return new int[]{scanned, cleaned, failed};
    }

    /**
     * 每日 03:00 清理过期正文和日志。各段独立执行，一段失败只记 -1，不阻断其他段。
     */
    @Scheduled(cron = "${app.maintenance.daily-cron:0 0 3 * * ?}", zone = "Asia/Shanghai")
    public void cleanExpiredLogs() {
        LocalDateTime contentCutoff = LocalDateTime.now(clock).minusDays(CONTENT_KEEP_DAYS);
        int aiKeepDays = safeInt("log.ai.keep-days", 180, 1, 3650);
        LocalDateTime aiCutoff = LocalDateTime.now(clock).minusDays(aiKeepDays);
        LocalDateTime systemCutoff = LocalDateTime.now(clock).minusDays(SYSTEM_LOG_KEEP_DAYS);

        int report = safeCount(() -> cleanDiagnosis(contentCutoff));
        int interview = safeCount(() -> cleanInterview(contentCutoff));
        int task = safeCount(() -> cleanTaskContent(contentCutoff));
        int ai = safeCount(() -> cleanAiLogs(aiCutoff));
        int system = safeCount(() -> cleanSystemLogs(systemCutoff));

        boolean success = report >= 0 && interview >= 0 && task >= 0 && ai >= 0 && system >= 0;
        String remark = "report=" + report + ",interview=" + interview
                + ",task=" + task + ",ai=" + ai + ",system=" + system;
        systemLogService.write(null, "system", "log_clean", success, null, remark);
        log.info("日志/正文清理完成 {}", remark);
    }

    /**
     * 分批清空过期诊断报告正文，保留分数、状态等审计元数据。
     *
     * @param cutoff 早于该时间的报告正文需要清理
     * @return 实际清空的报告数
     */
    private int cleanDiagnosis(LocalDateTime cutoff) {
        int total = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            int changed = diagnoseMapper.clearReportBefore(cutoff, CLEAN_BATCH_SIZE);
            total += changed;
            if (changed < CLEAN_BATCH_SIZE) {
                break;
            }
        }
        return total;
    }

    /**
     * 分批清空过期面试的题目和回答正文，保留会话元数据。
     *
     * @param cutoff 早于该时间的面试正文需要清理
     * @return 实际清空的记录数
     */
    private int cleanInterview(LocalDateTime cutoff) {
        int total = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            int changed = interviewMapper.clearContentBefore(cutoff, CLEAN_BATCH_SIZE);
            total += changed;
            if (changed < CLEAN_BATCH_SIZE) {
                break;
            }
        }
        return total;
    }

    /**
     * 分批清空异步任务输入输出快照，避免任务表无限膨胀。
     *
     * @param cutoff 早于该时间的任务正文需要清理
     * @return 实际清空的任务数
     */
    private int cleanTaskContent(LocalDateTime cutoff) {
        int total = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            List<Long> ids = taskMapper.selectContentCleanCandidates(cutoff, CLEAN_BATCH_SIZE);
            if (ids.isEmpty()) {
                break;
            }
            for (Long id : ids) {
                total += taskMapper.clearContent(id);
            }
            if (ids.size() < CLEAN_BATCH_SIZE) {
                break;
            }
        }
        return total;
    }

    /**
     * 分批删除过期的外部 AI 调用日志。
     *
     * @param cutoff 早于该时间的调用日志需要删除
     * @return 实际删除的行数
     */
    private int cleanAiLogs(LocalDateTime cutoff) {
        int total = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            int changed = aiCallLogMapper.deleteBefore(cutoff, 5000);
            total += changed;
            if (changed < 5000) {
                break;
            }
        }
        return total;
    }

    /**
     * 分批删除过期的系统审计日志。
     *
     * @param cutoff 早于该时间的系统日志需要删除
     * @return 实际删除的行数
     */
    private int cleanSystemLogs(LocalDateTime cutoff) {
        int total = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            int changed = systemLogMapper.deleteBefore(cutoff, 5000);
            total += changed;
            if (changed < 5000) {
                break;
            }
        }
        return total;
    }

    /**
     * 执行一个允许失败的清理片段。
     *
     * <p>返回 -1 而不是抛出异常，让每日清理中的其他片段仍能继续完成；
     * 汇总日志会把 -1 标记为本次任务失败。</p>
     *
     * @param supplier 清理片段
     * @return 清理数量；发生异常时返回 -1
     */
    private int safeCount(IntSupplier supplier) {
        try {
            return supplier.getAsInt();
        } catch (RuntimeException exception) {
            log.error("清理组件执行失败", exception);
            return -1;
        }
    }

    /**
     * 读取带安全边界的整数配置。
     *
     * <p>配置损坏、越界或读取异常时使用调用方给出的保守默认值，保证定时任务
     * 不会因为单条配置错误而停止运行。</p>
     *
     * @param key      配置键
     * @param fallback 读取失败或越界时的默认值
     * @param min      允许的最小值（含）
     * @param max      允许的最大值（含）
     * @return 安全可用的整数配置
     */
    private int safeInt(String key, int fallback, int min, int max) {
        try {
            int value = configService.getInt(key);
            return value < min || value > max ? fallback : value;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }
}
