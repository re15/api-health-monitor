package com.healthmonitor.config;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class ExecutorConfig {

    /**
     * Bounded pool that runs HTTP checks. If the queue is full the dispatcher's thread runs the
     * check itself (CallerRuns), which naturally slows dispatching instead of dropping work.
     */
    @Bean
    ThreadPoolTaskExecutor checkExecutor(AppProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.monitor().workerThreads());
        executor.setMaxPoolSize(properties.monitor().workerThreads());
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("check-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }

    /** Small pool for sending email / webhook alerts without blocking checks. */
    @Bean
    ThreadPoolTaskExecutor alertExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("alert-");
        return executor;
    }
}
