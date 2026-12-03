package gg.modl.backend.infrastructure.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    private static final Duration APPLICATION_TASK_TERMINATION_TIMEOUT = Duration.ofSeconds(20);

    @Bean
    public SimpleAsyncTaskExecutor applicationTaskExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("modl-async-");
        executor.setVirtualThreads(true);
        executor.setTaskTerminationTimeout(APPLICATION_TASK_TERMINATION_TIMEOUT.toMillis());
        return executor;
    }

    @Bean(defaultCandidate = false)
    public ThreadPoolTaskExecutor emailTaskExecutor(
        @Value("${modl.email.executor.core-pool-size:2}") int corePoolSize,
        @Value("${modl.email.executor.max-pool-size:8}") int maxPoolSize,
        @Value("${modl.email.executor.queue-capacity:500}") int queueCapacity,
        @Value("${modl.email.executor.await-termination-seconds:20}") int awaitTerminationSeconds
    ) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("email-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(awaitTerminationSeconds);
        return executor;
    }
}
