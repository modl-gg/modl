package gg.modl.backend.database.sql;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

final class RetainedLocks {
    static final String KEEPER_THREAD = "modl-retained-locks";

    private static final List<Object> RETAINED = new ArrayList<>();
    private static @Nullable CompletableFuture<Void> keeper;

    private RetainedLocks() {
    }

    static synchronized void retain(Object lockHolder) {
        if (RETAINED.isEmpty()) {
            CompletableFuture<Void> period = new CompletableFuture<>();
            keeper = period;
            Thread.ofPlatform().daemon().name(KEEPER_THREAD).start(() -> keepReachableUntil(period));
        }
        RETAINED.add(lockHolder);
    }

    static synchronized void forget(Object lockHolder) {
        CompletableFuture<Void> period = keeper;
        if (RETAINED.remove(lockHolder) && RETAINED.isEmpty() && period != null) {
            keeper = null;
            period.complete(null);
        }
    }

    private static void keepReachableUntil(CompletableFuture<Void> period) {
        period.join();
    }

    static synchronized int size() {
        return RETAINED.size();
    }
}
