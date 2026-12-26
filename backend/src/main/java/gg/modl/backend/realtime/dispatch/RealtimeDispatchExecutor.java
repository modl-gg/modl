package gg.modl.backend.realtime.dispatch;

import gg.modl.backend.realtime.config.RealtimeProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class RealtimeDispatchExecutor {
    private static final String DROPPED_EVENTS_COUNTER = "modl.realtime.dispatch.dropped";
    private static final String THREAD_NAME = "realtime-dispatch";

    private final ExecutorService worker;
    private final Counter dropped;

    public RealtimeDispatchExecutor(RealtimeProperties properties, MeterRegistry meterRegistry) {
        this.worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(properties.getDispatchQueueCapacity()), RealtimeDispatchExecutor::daemon,
            new ThreadPoolExecutor.AbortPolicy());
        this.dropped = Counter.builder(DROPPED_EVENTS_COUNTER).register(meterRegistry);
    }

    public boolean tryExecute(Runnable task) {
        try {
            worker.execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            dropped.increment();
            return false;
        }
    }

    @PreDestroy
    public void shutdown() {
        worker.shutdownNow();
    }

    private static Thread daemon(Runnable task) {
        Thread thread = new Thread(task, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    }
}
