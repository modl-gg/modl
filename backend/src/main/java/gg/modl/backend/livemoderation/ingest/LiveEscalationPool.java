package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class LiveEscalationPool {
    static final String THREAD_PREFIX = "modl-live-escalation-";
    static final int QUEUED_CALLS = 16;
    private static final long IDLE_SECONDS = 30;

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, IDLE_SECONDS, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(QUEUED_CALLS), Thread.ofPlatform().daemon().name(THREAD_PREFIX, 0).factory(),
        new ThreadPoolExecutor.AbortPolicy());

    public LiveEscalationPool() {
        executor.allowCoreThreadTimeOut(true);
    }

    public synchronized boolean submit(int concurrentCalls, Runnable call) {
        resize(Math.max(1, Math.min(LiveUsageLimits.MAX_CONCURRENT_CALLS, concurrentCalls)));
        try {
            executor.execute(call);
            return true;
        } catch (RejectedExecutionException full) {
            return false;
        }
    }

    @PreDestroy
    public void stop() {
        executor.shutdownNow();
    }

    private void resize(int size) {
        if (size > executor.getMaximumPoolSize()) {
            executor.setMaximumPoolSize(size);
            executor.setCorePoolSize(size);
        } else if (size < executor.getMaximumPoolSize()) {
            executor.setCorePoolSize(size);
            executor.setMaximumPoolSize(size);
        }
    }
}
