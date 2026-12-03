package gg.modl.backend.realtime.dispatch;

import gg.modl.backend.realtime.config.RealtimeProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class RealtimeDispatchExecutor {
    private static final String DROPPED_EVENTS_COUNTER = "modl.realtime.dispatch.dropped";

    private final ExecutorService[] workers;
    private final Counter[] dropped;

    public RealtimeDispatchExecutor(RealtimeProperties properties, MeterRegistry meterRegistry) {
        int workerCount = properties.getDispatchWorkers();
        this.workers = new ExecutorService[workerCount];
        this.dropped = new Counter[workerCount];
        for (int index = 0; index < workerCount; index++) {
            workers[index] = createWorker(index, properties.getDispatchQueueCapacity());
            dropped[index] = Counter.builder(DROPPED_EVENTS_COUNTER)
                .tag("worker", Integer.toString(index))
                .register(meterRegistry);
        }
    }

    public boolean tryExecute(String serverId, Runnable task) {
        int workerIndex = Math.floorMod(serverId.hashCode(), workers.length);
        try {
            workers[workerIndex].execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            dropped[workerIndex].increment();
            return false;
        }
    }

    private ExecutorService createWorker(int workerIndex, int queueCapacity) {
        return new ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(queueCapacity),
            daemonThreadFactory(workerIndex),
            new ThreadPoolExecutor.AbortPolicy()
        );
    }

    private ThreadFactory daemonThreadFactory(int workerIndex) {
        return runnable -> {
            Thread thread = new Thread(runnable, "realtime-dispatch-" + workerIndex);
            thread.setDaemon(true);
            return thread;
        };
    }

    @PreDestroy
    public void shutdown() {
        for (ExecutorService worker : workers) {
            worker.shutdownNow();
        }
    }
}
