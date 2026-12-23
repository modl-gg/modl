package gg.modl.backend.livemoderation.ingest;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class LiveScreeningPool {
    static final String THREAD_NAME = "modl-live-screening";
    private static final long IDLE_SECONDS = 30;

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, IDLE_SECONDS, TimeUnit.SECONDS,
        new SynchronousQueue<>(), Thread.ofPlatform().daemon().name(THREAD_NAME).factory(), new ThreadPoolExecutor.AbortPolicy());

    public LiveScreeningPool() {
        executor.allowCoreThreadTimeOut(true);
    }

    public boolean submit(Runnable window) {
        try {
            executor.execute(window);
            return true;
        } catch (RejectedExecutionException busy) {
            return false;
        }
    }

    @PreDestroy
    public void stop() {
        executor.shutdownNow();
    }
}
