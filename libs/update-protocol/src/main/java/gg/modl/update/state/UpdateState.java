package gg.modl.update.state;

import gg.modl.update.version.ReleaseVersion;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;

public final class UpdateState {
    private final @Nullable UpdateTransaction pending;
    private final @Nullable CommittedUpdate committed;
    private final boolean pendingAlreadyCommitted;

    UpdateState(@Nullable UpdateTransaction pending, @Nullable CommittedUpdate committed, boolean pendingAlreadyCommitted) {
        this.pending = pending;
        this.committed = committed;
        this.pendingAlreadyCommitted = pendingAlreadyCommitted;
    }

    public @Nullable UpdateTransaction pending() {
        return pending;
    }

    public @Nullable CommittedUpdate committed() {
        return committed;
    }

    public boolean pendingAlreadyCommitted() {
        return pendingAlreadyCommitted;
    }

    public Set<ReleaseVersion> versionsInUse(ReleaseVersion base) {
        Set<ReleaseVersion> inUse = new HashSet<ReleaseVersion>();
        inUse.add(base);
        if (committed != null) {
            inUse.add(committed.version());
        }
        if (pending != null) {
            inUse.add(pending.from());
            inUse.add(pending.to());
        }
        return Collections.unmodifiableSet(inUse);
    }
}
