package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.embedded.payload.LibraryRetention;
import gg.modl.update.state.StartPlan;
import gg.modl.update.state.StartPlanner;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateState;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;

import java.util.Set;

final class PayloadPlan {
    enum Source {
        PINNED,
        RELEASE
    }

    private final StartPlan start;
    private final Set<ReleaseVersion> versionsInUse;
    private final LibraryRetention libraries;

    private PayloadPlan(StartPlan start, Set<ReleaseVersion> versionsInUse, LibraryRetention libraries) {
        this.start = start;
        this.versionsInUse = versionsInUse;
        this.libraries = libraries;
    }

    static PayloadPlan of(StartPlan start, Set<ReleaseVersion> versionsInUse) {
        if (start.target() == StartPlan.Target.REFUSED) throw new EmbeddedServerException(start.refusal());
        LibraryRetention libraries = start.target() == StartPlan.Target.PENDING ? LibraryRetention.KEEP_OTHERS
                : LibraryRetention.REMOVE_STALE;
        return new PayloadPlan(start, versionsInUse, libraries);
    }

    static PayloadPlan deferringTheUpdate(ReleaseVersion base, UpdateState state) {
        return new PayloadPlan(StartPlanner.forCommand(base, TransactionKind.EMBEDDED, state), state.versionsInUse(base),
                LibraryRetention.KEEP_OTHERS);
    }

    StartPlan start() {
        return start;
    }

    Source source() {
        return start.usesBase() ? Source.PINNED : Source.RELEASE;
    }

    ReleaseVersion version() {
        return start.version();
    }

    boolean attemptsUpdate() {
        return start.target() == StartPlan.Target.PENDING;
    }

    boolean rollsBack() {
        return start.target() == StartPlan.Target.ROLLBACK;
    }

    boolean runsCommittedUpdate() {
        return start.target() == StartPlan.Target.COMMITTED;
    }

    boolean runsInstalledVersion() {
        return start.runsInstalledVersion();
    }

    String transactionId() {
        UpdateTransaction attempt = start.pendingToWrite();
        if (attempt == null) throw new IllegalStateException("only an update attempt has a transaction");
        return attempt.id();
    }

    LibraryRetention libraries() {
        return libraries;
    }

    Set<ReleaseVersion> versionsInUse() {
        return versionsInUse;
    }

    String describe() {
        return "modl " + version();
    }
}
