package gg.modl.minecraft.core.login;

import org.jspecify.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

public final class Admissions {
    static final long LIFETIME_NANOS = TimeUnit.MINUTES.toNanos(10);
    static final int CAPACITY = 10_000;

    private final LongSupplier nanoClock;
    private final Map<UUID, Admitted> admitted = new LinkedHashMap<>();

    public Admissions() {
        this(System::nanoTime);
    }

    Admissions(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    public synchronized void admit(UUID uuid, Admission admission) {
        long now = nanoClock.getAsLong();
        admitted.remove(uuid);
        admitted.put(uuid, new Admitted(admission, now));
        evict(now);
    }

    public synchronized void forget(UUID uuid) {
        admitted.remove(uuid);
    }

    public synchronized @Nullable Admission take(UUID uuid) {
        Admitted taken = admitted.remove(uuid);
        return taken == null || taken.expiredAt(nanoClock.getAsLong()) ? null : taken.admission;
    }

    private void evict(long now) {
        Iterator<Admitted> oldestFirst = admitted.values().iterator();
        while (oldestFirst.hasNext()) {
            Admitted oldest = oldestFirst.next();
            if (admitted.size() <= CAPACITY && !oldest.expiredAt(now)) return;
            oldestFirst.remove();
        }
    }

    private static final class Admitted {
        private final Admission admission;
        private final long admittedAtNanos;

        private Admitted(Admission admission, long admittedAtNanos) {
            this.admission = admission;
            this.admittedAtNanos = admittedAtNanos;
        }

        private boolean expiredAt(long nowNanos) {
            return nowNanos - admittedAtNanos > LIFETIME_NANOS;
        }
    }
}
