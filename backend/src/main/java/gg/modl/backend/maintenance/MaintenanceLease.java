package gg.modl.backend.maintenance;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class MaintenanceLease implements AutoCloseable {
    private final MaintenanceKind kind;
    private final Consumer<MaintenanceLease> release;
    private final AtomicBoolean held = new AtomicBoolean(true);

    MaintenanceLease(MaintenanceKind kind, Consumer<MaintenanceLease> release) {
        this.kind = kind;
        this.release = release;
    }

    public MaintenanceKind kind() {
        return kind;
    }

    public boolean held() {
        return held.get();
    }

    @Override
    public void close() {
        if (held.compareAndSet(true, false)) {
            release.accept(this);
        }
    }
}
