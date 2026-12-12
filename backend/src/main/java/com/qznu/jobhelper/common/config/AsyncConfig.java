package com.qznu.jobhelper.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * AI 异步任务线程池。
 *
 * <p>课堂演示使用固定大小线程池即可；生产环境可替换为消息队列。
 * 任务线程不共享 Web 请求 ThreadLocal，userId 必须通过参数显式传入。</p>
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    /**
     * AI 任务专用线程池。
     *
     * <p>核心线程 4、最大线程 8、队列 200，用于限制同一时刻的外部模型调用数量。
     * 关闭时等待最多 10 秒，尽量让已接收的任务完成或进入可补偿状态。</p>
     */
    @Bean(name = "taskExecutor")
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("ai-task-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }
}
