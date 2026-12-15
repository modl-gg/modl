package gg.modl.backend.maintenance;

import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class MaintenanceOperations implements BulkWorkPause {
    private final ObjectProvider<MaintenanceActivity> activities;
    private final ReentrantLock lock = new ReentrantLock();
    private final Map<MaintenanceKind, AtomicInteger> leases = leaseCounts();

    public MaintenanceOperations(ObjectProvider<MaintenanceActivity> activities) {
        this.activities = activities;
    }

    public MaintenanceLease acquire(MaintenanceKind kind) {
        return begin(kind, lease -> lease);
    }

    public <T> T begin(MaintenanceKind kind, Function<MaintenanceLease, T> start) {
        lock.lock();
        try {
            firstConflict(kind).ifPresent(conflict -> {
                throw conflict.refusal();
            });
            MaintenanceLease lease = new MaintenanceLease(kind, this::release);
            leaseCount(kind).incrementAndGet();
            try {
                return start.apply(lease);
            } catch (RuntimeException | Error e) {
                lease.close();
                throw e;
            }
        } finally {
            lock.unlock();
        }
    }

    public <T> T startDurable(MaintenanceKind kind, Supplier<T> start) {
        lock.lock();
        try {
            firstConflict(kind).ifPresent(conflict -> {
                throw conflict.refusal();
            });
            return start.get();
        } finally {
            lock.unlock();
        }
    }

    public void requireNoConflict(MaintenanceKind kind) {
        firstConflict(kind).ifPresent(conflict -> {
            throw conflict.refusal();
        });
    }

    public Optional<MaintenanceConflict> firstConflict(MaintenanceKind kind) {
        List<MaintenanceConflict> found = conflicts(kind);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    public List<MaintenanceConflict> conflicts(MaintenanceKind starting) {
        List<MaintenanceConflict> found = new ArrayList<>();
        for (MaintenanceKind running : MaintenanceKind.values()) {
            MaintenanceConflicts.between(starting, running).filter(conflict -> active(running)).ifPresent(found::add);
        }
        return found;
    }

    public boolean active(MaintenanceKind kind) {
        return leased(kind) || activities.stream().anyMatch(activity -> activity.kind() == kind && activity.isActive());
    }

    @Override
    public boolean pausesBulkWork() {
        for (MaintenanceKind kind : MaintenanceKind.values()) {
            if (kind.pausesBulkWork() && active(kind)) {
                return true;
            }
        }
        return false;
    }

    private boolean leased(MaintenanceKind kind) {
        return leaseCount(kind).get() > 0;
    }

    private void release(MaintenanceLease lease) {
        lock.lock();
        try {
            leaseCount(lease.kind()).decrementAndGet();
        } finally {
            lock.unlock();
        }
    }

    private AtomicInteger leaseCount(MaintenanceKind kind) {
        return Objects.requireNonNull(leases.get(kind));
    }

    private static Map<MaintenanceKind, AtomicInteger> leaseCounts() {
        Map<MaintenanceKind, AtomicInteger> counts = new EnumMap<>(MaintenanceKind.class);
        for (MaintenanceKind kind : MaintenanceKind.values()) {
            counts.put(kind, new AtomicInteger());
        }
        return counts;
    }
}
