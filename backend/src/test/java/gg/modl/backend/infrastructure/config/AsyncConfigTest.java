package gg.modl.backend.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class AsyncConfigTest {

    @Test
    void closingTheApplicationExecutorWaitsForRunningTasksAndRefusesNewOnes() throws InterruptedException {
        SimpleAsyncTaskExecutor executor = new AsyncConfig().applicationTaskExecutor();
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean finished = new AtomicBoolean();
        executor.execute(() -> {
            started.countDown();
            try {
                Thread.sleep(200);
                finished.set(true);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));

        executor.close();

        assertTrue(finished.get());
        assertThrows(TaskRejectedException.class, () -> executor.execute(() -> finished.set(false)));
    }

    @Test
    void theApplicationExecutorRunsEachTaskOnAVirtualThread() throws InterruptedException {
        SimpleAsyncTaskExecutor executor = new AsyncConfig().applicationTaskExecutor();
        CountDownLatch ran = new CountDownLatch(1);
        AtomicBoolean virtual = new AtomicBoolean();
        try {
            executor.execute(() -> {
                virtual.set(Thread.currentThread().isVirtual());
                ran.countDown();
            });
            assertTrue(ran.await(5, TimeUnit.SECONDS));
        } finally {
            executor.close();
        }

        assertTrue(virtual.get());
    }

    @Test
    void aBlockedJobDelaysNoOtherJob() throws InterruptedException {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(AsyncConfig.class, Jobs.class)) {
            Jobs jobs = context.getBean(Jobs.class);
            try {
                assertTrue(jobs.blocking.await(5, TimeUnit.SECONDS));
                assertTrue(jobs.ticks.await(5, TimeUnit.SECONDS));
            } finally {
                jobs.release.countDown();
            }
        }
    }

    @Test
    void anAsyncMethodWithoutAnExecutorNameKeepsTheApplicationExecutor() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(AsyncConfig.class, Work.class)) {
            CompletableFuture<String> thread = context.getBean(Work.class).threadName();

            assertThat(thread.orTimeout(5, TimeUnit.SECONDS).join()).startsWith("modl-async-");
        }
    }

    @Test
    void everyScheduledJobFindsAThread() {
        ThreadPoolTaskScheduler scheduler = new AsyncConfig().taskScheduler();

        assertThat(AsyncConfig.SCHEDULER_THREADS).isGreaterThanOrEqualTo(scheduledMethods());
        assertThat(scheduler.getThreadNamePrefix()).isEqualTo("modl-schedule-");
    }

    private static int scheduledMethods() {
        String scheduled = Scheduled.class.getName();
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return true;
            }
        };
        scanner.addIncludeFilter((reader, readers) -> reader.getAnnotationMetadata().hasAnnotatedMethods(scheduled));
        int methods = scanner.findCandidateComponents("gg.modl.backend").stream()
            .map(definition -> ((AnnotatedBeanDefinition) definition).getMetadata())
            .mapToInt((AnnotationMetadata type) -> type.getAnnotatedMethods(scheduled).size())
            .sum();
        assertThat(methods).isPositive();
        return methods;
    }

    static class Jobs {
        private final CountDownLatch blocking = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch ticks = new CountDownLatch(3);

        @Scheduled(fixedDelay = 10)
        void block() throws InterruptedException {
            blocking.countDown();
            release.await();
        }

        @Scheduled(fixedDelay = 10)
        void tick() throws InterruptedException {
            if (blocking.await(5, TimeUnit.SECONDS)) {
                ticks.countDown();
            }
        }
    }

    static class Work {
        @Async
        public CompletableFuture<String> threadName() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }
    }
}
