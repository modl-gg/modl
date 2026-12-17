package gg.modl.backend.infrastructure.util;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.concurrent.Executor;

public final class Caches {
    private static final Executor CALLING_THREAD = Runnable::run;

    private Caches() {
    }

    public static Caffeine<Object, Object> newBuilder() {
        return newBuilder(CALLING_THREAD);
    }

    public static Caffeine<Object, Object> newBuilder(Executor maintenance) {
        return Caffeine.newBuilder().executor(maintenance);
    }
}
