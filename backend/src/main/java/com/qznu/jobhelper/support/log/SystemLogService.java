package com.qznu.jobhelper.support.log;

import com.qznu.jobhelper.support.log.entity.SystemLog;
import com.qznu.jobhelper.support.log.mapper.SystemLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * 审计日志写入服务。
 *
 * <p>日志失败不能改变主业务结果，因此异常只记录到应用日志。</p>
 */
@Slf4j
@Service
public class SystemLogService {

    /**
     * system_log.action 的冻结白名单。
     * 在写入层再次校验，保证未来新增业务代码误用动作名时不会污染审计数据。
     */
    private static final Set<String> ALLOWED_ACTIONS = Set.of(
            "login", "login_fail", "quota_adjust", "delete_all",
            "user_disable", "user_enable", "file_clean", "log_clean",
            "circuit_break");

    private final SystemLogMapper systemLogMapper;
    private final Clock clock;
    private final TransactionTemplate requiresNew;

    public SystemLogService(SystemLogMapper systemLogMapper,
                            PlatformTransactionManager transactionManager,
                            Clock clock) {
        this.systemLogMapper = systemLogMapper;
        this.clock = clock;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 使用独立事务写审计日志。
     *
     * <p>REQUIRES_NEW 保证主业务事务回滚时审计仍然保留；反过来，
     * 审计写入失败也只记录应用日志，不改变主业务结果。</p>
     *
     * @param userId   操作用户，系统任务可为 null
     * @param username 用户名快照
     * @param action   冻结的九类审计动作之一
     * @param success  是否成功
     * @param ip       客户端 IP
     * @param remark   脱敏后的摘要，最多 500 字
     */
    public void write(Long userId, String username, String action,
                      boolean success, String ip, String remark) {
        try {
            if (!ALLOWED_ACTIONS.contains(action)) {
                log.error("拒绝写入非法系统日志动作 action={}", action);
                return;
            }
            requiresNew.executeWithoutResult(status -> {
                SystemLog item = new SystemLog();
                item.setUserId(userId);
                item.setUsername(username);
                item.setAction(action);
                item.setSuccess(success ? 1 : 0);
                item.setIp(ip);
                item.setRemark(limit(remark, 500));
                item.setCreatedAt(LocalDateTime.now(clock));
                systemLogMapper.insert(item);
            });
        } catch (Exception exception) {
            log.error("写系统日志失败 action={}", action, exception);
        }
    }

    private String limit(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }
}
