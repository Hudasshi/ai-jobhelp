package com.qznu.jobhelper.common.concurrent;

import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 单 JVM 内的用户级协调锁。
 *
 * <p>本项目当前只部署一个应用实例，使用固定数量的可重入锁按 userId 取模，
 * 可以避免用户注销、配额重置、异步任务结算等操作在同一用户上交叉执行。
 * 固定数组不会随着注册用户数量增长而无限扩张。</p>
 *
 * <p>锁只覆盖短小的协调步骤；文件 IO 和外部 AI 网络调用应尽量放在锁外。
 * 如果以后改为多实例部署，必须替换为分布式锁。</p>
 */
@Component
public class UserOperationCoordinator {

    private static final int LOCK_COUNT = 256;

    private final ReentrantLock[] locks = new ReentrantLock[LOCK_COUNT];

    /**
     * 预创建固定数量的可重入锁，运行期不再扩容，避免临时创建锁带来竞态。
     */
    public UserOperationCoordinator() {
        for (int i = 0; i < LOCK_COUNT; i++) {
            locks[i] = new ReentrantLock();
        }
    }

    /**
     * 在用户级锁内执行有返回值的操作。
     */
    public <T> T withLock(Long userId, Supplier<T> action) {
        Objects.requireNonNull(userId, "userId 不能为空");
        Objects.requireNonNull(action, "action 不能为空");
        ReentrantLock lock = lockFor(userId);
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }

    /**
     * 在用户级锁内执行无返回值的操作。
     */
    public void runWithLock(Long userId, Runnable action) {
        withLock(userId, () -> {
            action.run();
            return null;
        });
    }

    private ReentrantLock lockFor(Long userId) {
        // Math.floorMod 保证负数 userId 也能落到合法下标。
        int index = Math.floorMod(Long.hashCode(userId), LOCK_COUNT);
        return locks[index];
    }
}
