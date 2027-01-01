package gg.modl.minecraft.core.embedded;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class HostThread {
    private HostThread() {
    }

    public static ExecutorService start(String name) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
                runnable -> {
                    Thread thread = new Thread(runnable, name);
                    thread.setDaemon(true);
                    thread.setContextClassLoader(HostThread.class.getClassLoader());
                    return thread;
                });
        executor.prestartAllCoreThreads();
        return executor;
    }
}
