package com.qznu.jobhelper.user.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.delivery.mapper.DeliveryRecordMapper;
import com.qznu.jobhelper.delivery.mapper.JobTargetMapper;
import com.qznu.jobhelper.diagnosis.entity.ResumeDiagnoseRecord;
import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.resume.mapper.UserResumeMapper;
import com.qznu.jobhelper.support.file.FileStorage;
import com.qznu.jobhelper.support.log.SystemLogService;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiCallLog;
import com.qznu.jobhelper.task.entity.AiTask;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import com.qznu.jobhelper.task.mapper.AiTaskMapper;
import com.qznu.jobhelper.user.entity.User;
import com.qznu.jobhelper.user.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账号注销与个人数据清理。
 *
 * <p>账号行保留为逻辑删除，用于审计和防止用户名复用；业务数据按模块边界物理删除。
 * 用户级协调锁防止注销与异步任务结算、管理员配额重置并发；数据库用户行锁防止
 * 注销过程中还有请求创建新业务数据。</p>
 *
 * <p>文件 IO 不在数据库事务内执行：先在事务中收集文件相对路径，提交成功后再删除，
 * 避免数据库回滚但文件已经被删掉。审计同样在提交后以独立事务写入。</p>
 */
@Slf4j
@Service
public class AccountPurgeService {

    private final UserMapper userMapper;
    private final AbilityEntryMapper abilityEntryMapper;
    private final UserResumeMapper userResumeMapper;
    private final DeliveryRecordMapper deliveryRecordMapper;
    private final JobTargetMapper jobTargetMapper;
    private final ResumeDiagnoseRecordMapper diagnoseMapper;
    private final MockInterviewRecordMapper interviewMapper;
    private final AiTaskMapper aiTaskMapper;
    private final AiCallLogMapper aiCallLogMapper;
    private final SystemLogService systemLogService;
    private final QuotaService quotaService;
    private final FileStorage fileStorage;
    private final UserOperationCoordinator coordinator;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    /**
     * 注销是全模块级联操作，因此集中注入各业务 Mapper 和配额/任务端口。
     */
    public AccountPurgeService(UserMapper userMapper,
                               AbilityEntryMapper abilityEntryMapper,
                               UserResumeMapper userResumeMapper,
                               DeliveryRecordMapper deliveryRecordMapper,
                               JobTargetMapper jobTargetMapper,
                               ResumeDiagnoseRecordMapper diagnoseMapper,
                               MockInterviewRecordMapper interviewMapper,
                               AiTaskMapper aiTaskMapper,
                               AiCallLogMapper aiCallLogMapper,
                               SystemLogService systemLogService,
                               QuotaService quotaService,
                               FileStorage fileStorage,
                               UserOperationCoordinator coordinator,
                               PlatformTransactionManager transactionManager,
                               Clock clock) {
        this.userMapper = userMapper;
        this.abilityEntryMapper = abilityEntryMapper;
        this.userResumeMapper = userResumeMapper;
        this.deliveryRecordMapper = deliveryRecordMapper;
        this.jobTargetMapper = jobTargetMapper;
        this.diagnoseMapper = diagnoseMapper;
        this.interviewMapper = interviewMapper;
        this.aiTaskMapper = aiTaskMapper;
        this.aiCallLogMapper = aiCallLogMapper;
        this.systemLogService = systemLogService;
        this.quotaService = quotaService;
        this.fileStorage = fileStorage;
        this.coordinator = coordinator;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public Map<String, Object> purge(
            Long userId, String confirmedUsername, String ip) {
        return coordinator.withLock(userId,
                () -> transactionTemplate.execute(status -> {
                    User user = userMapper.selectByIdForUpdate(userId);
                    if (user == null
                            || !Integer.valueOf(0).equals(user.getDeleted())
                            || !Integer.valueOf(1).equals(user.getStatus())) {
                        throw ForbiddenException.accountInvalid();
                    }
                    return purgeLockedUser(
                            user,
                            confirmedUsername,
                            userId,
                            user.getUsername(),
                            "用户主动注销并清理个人数据",
                            ip);
                }));
    }

    public Map<String, Object> purgeByAdmin(
            Long adminId,
            Long targetId,
            String confirmedUsername,
            String ip) {
        if (adminId.equals(targetId)) {
            throw BizException.badRequest("不能删除当前登录的管理员账号");
        }

        return coordinator.withLock(targetId,
                () -> transactionTemplate.execute(status -> {
                    User target = userMapper.selectByIdForUpdate(targetId);
                    if (target == null) {
                        throw BizException.notFound("用户不存在");
                    }
                    if (Integer.valueOf(1).equals(target.getDeleted())) {
                        throw BizException.business("该账号已注销，不能重复删除");
                    }
                    if ("admin".equals(target.getRole())) {
                        throw BizException.badRequest("不能删除管理员账号");
                    }

                    User admin = userMapper.selectAnyById(adminId);
                    if (admin == null || !"admin".equals(admin.getRole())) {
                        throw ForbiddenException.forbidden();
                    }

                    return purgeLockedUser(
                            target,
                            confirmedUsername,
                            adminId,
                            admin.getUsername(),
                            "管理员删除用户并清理个人数据，targetUserId=" + targetId,
                            ip);
                }));
    }

    private Map<String, Object> purgeLockedUser(
            User user,
            String confirmedUsername,
            Long auditUserId,
            String auditUsername,
            String auditRemark,
            String ip) {
        if (!user.getUsername().equals(confirmedUsername)) {
            throw BizException.badRequest("用户名不匹配");
        }

        Long userId = user.getId();
        LocalDateTime now = LocalDateTime.now(clock);
        if (userMapper.markDeleted(userId, now) != 1) {
            throw BizException.business("该账号已注销，不能重复删除");
        }

        Set<String> filePaths = new LinkedHashSet<>(
                userResumeMapper.selectFilePathsByUserId(userId));
        refundUnfinishedTasks(userId);

        diagnoseMapper.update(null, new LambdaUpdateWrapper<ResumeDiagnoseRecord>()
                .eq(ResumeDiagnoseRecord::getUserId, userId)
                .set(ResumeDiagnoseRecord::getUserId, null)
                .set(ResumeDiagnoseRecord::getUsernameSnapshot, "已注销")
                .set(ResumeDiagnoseRecord::getResumeId, null)
                .set(ResumeDiagnoseRecord::getJobTargetId, null)
                .set(ResumeDiagnoseRecord::getDeliveryId, null)
                .set(ResumeDiagnoseRecord::getTaskId, null)
                .set(ResumeDiagnoseRecord::getReportJson, null));

        interviewMapper.physicalDeleteByUserId(userId);
        deliveryRecordMapper.physicalDeleteByUserId(userId);
        jobTargetMapper.physicalDeleteByUserId(userId);
        abilityEntryMapper.physicalDeleteByUserId(userId);
        userResumeMapper.physicalDeleteByUserId(userId);
        aiTaskMapper.physicalDeleteByUserId(userId);

        aiCallLogMapper.update(null, new LambdaUpdateWrapper<AiCallLog>()
                .eq(AiCallLog::getUserId, userId)
                .set(AiCallLog::getUserId, null));

        registerAfterCommit(() -> {
            filePaths.forEach(fileStorage::deleteQuietly);
            quotaService.resetToday(userId);
            systemLogService.write(
                    auditUserId,
                    auditUsername,
                    "delete_all",
                    true,
                    ip,
                    auditRemark);
        });
        return Map.of("deleted", true);
    }

    /**
     * 注销前处理该用户所有非成功任务。
     *
     * <p>任务行已被 FOR UPDATE 锁住，Worker 的终态写入会等待注销事务结束。
     * 只要原凭证存在，就按凭证中的日期/代次退款；已退款或已过期凭证可继续删除。</p>
     */
    private void refundUnfinishedTasks(Long userId) {
        List<AiTask> tasks = aiTaskMapper.selectByUserIdForUpdate(userId);
        for (AiTask task : tasks) {
            if ("SUCCESS".equals(task.getStatus())
                    || "refunded".equals(task.getQuotaState())) {
                continue;
            }
            String operationId = String.valueOf(task.getId());
            QuotaService.QuotaCharge charge = quotaService.findCharge(operationId);
            if (charge == null) {
                /*
                 * 未绑定计费快照的 QUEUED 预留可以视为未扣费；但只要任务已经
                 * 标了 charged 或保存了日期/代次，凭证缺失就不能静默删除，
                 * 否则用户可能被扣了配额却没有退款。
                 */
                boolean hasChargeEvidence = "charged".equals(task.getQuotaState())
                        || task.getQuotaDate() != null
                        || task.getQuotaGeneration() != null;
                if (hasChargeEvidence) {
                    throw new IllegalStateException(
                            "注销退款凭证缺失 taskId=" + task.getId());
                }
                log.warn("注销时任务尚未绑定计费快照，按未扣费处理 taskId={}", task.getId());
                continue;
            }
            QuotaService.RefundStatus result = quotaService.refund(
                    userId, operationId, task.getTaskType());
            if (result == QuotaService.RefundStatus.CONFLICT
                    || result == QuotaService.RefundStatus.UNAVAILABLE) {
                throw new IllegalStateException("注销退款未确认 taskId=" + task.getId());
            }
            if (result == QuotaService.RefundStatus.NO_VOUCHER) {
                throw new IllegalStateException("注销退款凭证丢失 taskId=" + task.getId());
            }
            if (result == QuotaService.RefundStatus.REFUNDED
                    || result == QuotaService.RefundStatus.ALREADY_REFUNDED
                    || result == QuotaService.RefundStatus.STALE) {
                aiCallLogMapper.update(null, new LambdaUpdateWrapper<AiCallLog>()
                        .eq(AiCallLog::getOperationId, operationId)
                        .set(AiCallLog::getQuotaState, "refunded"));
            }
        }
    }

    /**
     * 事务同步器在提交后执行回调；如果未来改成非事务调用，直接执行以保证清理仍发生。
     */
    private void registerAfterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        action.run();
                    }
                });
    }
}
