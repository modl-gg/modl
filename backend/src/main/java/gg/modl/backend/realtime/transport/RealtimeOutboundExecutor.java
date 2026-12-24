package gg.modl.backend.realtime.transport;

import gg.modl.backend.realtime.config.RealtimeProperties;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class RealtimeOutboundExecutor {
    private static final long SHUTDOWN_GRACE_SECONDS = 2;
    private static final long IDLE_WORKER_SECONDS = 60;

    private final Executor workers;
    private final Executor closers;

    @Autowired
    public RealtimeOutboundExecutor(RealtimeProperties properties) {
        this(boundedWorkers(properties.getOutboundMaxWorkers(), properties.getOutboundQueueCapacity()),
            closeWorkers(properties.getOutboundMaxWorkers()));
    }

    public RealtimeOutboundExecutor(Executor workers, Executor closers) {
        this.workers = workers;
        this.closers = closers;
    }

    boolean tryExecute(Runnable drain) {
        try {
            workers.execute(drain);
            return true;
        } catch (RejectedExecutionException rejected) {
            return false;
        }
    }

    void close(Runnable close) {
        try {
            closers.execute(close);
        } catch (RejectedExecutionException stopping) {
            log.debug("A realtime connection is left to the server shutdown to close", stopping);
        }
    }

    @PreDestroy
    public void shutdown() throws InterruptedException {
        stop(workers);
        stop(closers);
    }

    private static void stop(Executor executor) throws InterruptedException {
        if (executor instanceof ExecutorService service) {
            service.shutdown();
            service.awaitTermination(SHUTDOWN_GRACE_SECONDS, TimeUnit.SECONDS);
        }
    }

    static ExecutorService boundedWorkers(int maxWorkers, int queueCapacity) {
        return workers(maxWorkers, new LinkedBlockingQueue<>(queueCapacity), "realtime-outbox-");
    }

    static ExecutorService closeWorkers(int maxWorkers) {
        return workers(maxWorkers, new LinkedBlockingQueue<>(), "realtime-close-");
    }

    private static ExecutorService workers(int maxWorkers, BlockingQueue<Runnable> queue, String namePrefix) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(maxWorkers, maxWorkers, IDLE_WORKER_SECONDS, TimeUnit.SECONDS,
            queue, daemonThreads(namePrefix), new ThreadPoolExecutor.AbortPolicy());
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    private static ThreadFactory daemonThreads(String namePrefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, namePrefix + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
