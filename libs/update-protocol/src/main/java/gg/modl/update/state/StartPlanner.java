package gg.modl.update.state;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Optional;

public final class StartPlanner {
    private StartPlanner() {
    }

    public static StartPlan plan(ReleaseVersion base, TransactionKind kind, UpdateState state, Path pendingFile) {
        boolean deletePending = state.pendingAlreadyCommitted();
        UpdateTransaction pending = state.pending();
        if (pending != null && pending.kind() == kind && appliesTo(base, kind, pending)) {
            return fromPending(base, pending, pendingFile);
        }
        return committedOrBase(base, kind, state.committed(), deletePending);
    }

    public static StartPlan forCommand(ReleaseVersion base, TransactionKind kind, UpdateState state) {
        return committedOrBase(base, kind, state.committed(), false);
    }

    private static StartPlan committedOrBase(ReleaseVersion base, TransactionKind kind, @Nullable CommittedUpdate committed,
                                             boolean deletePending) {
        if (committed != null && committed.kind() == kind && committed.artifact() != null && committed.version().isNewerThan(base)
            && (!sameLineOnly(kind) || committed.version().compatibleWith(base))) {
            return StartPlan.committed(committed.version(), committed.artifact(), deletePending);
        }
        return StartPlan.base(base, deletePending);
    }

    private static boolean sameLineOnly(TransactionKind kind) {
        return kind == TransactionKind.EMBEDDED;
    }

    private static boolean appliesTo(ReleaseVersion base, TransactionKind kind, UpdateTransaction pending) {
        if (!base.isOlderThan(pending.to())) {
            return false;
        }
        return !sameLineOnly(kind) || pending.to().compatibleWith(base);
    }

    private static StartPlan fromPending(ReleaseVersion base, UpdateTransaction pending, Path pendingFile) {
        if (pending.direction() == UpdateDirection.ROLLBACK) {
            return rollback(base, pending, null);
        }
        if (pending.exhausted()) {
            Optional<String> refusal = UnrecoverableUpdate.refusalFor(pending, pendingFile);
            if (refusal.isPresent()) {
                return StartPlan.stranded(refusal.get(), pending);
            }
            UpdateTransaction rolledBack = pending.rollingBack();
            return rollback(base, rolledBack, rolledBack);
        }
        if (pending.toArtifact() == null) {
            return StartPlan.refused("The update to modl " + pending.to() + " names no artifact. Replace the modl jar with modl "
                + pending.to() + " or move " + pendingFile + " away.");
        }
        return StartPlan.pendingTarget(pending.to(), pending.toArtifact(), pending.nextAttempt());
    }

    private static StartPlan rollback(ReleaseVersion base, UpdateTransaction pending, @Nullable UpdateTransaction write) {
        if (pending.fromArtifact() != null) {
            return StartPlan.rollbackTarget(pending.from(), pending.fromArtifact(), write);
        }
        if (base.equals(pending.from())) {
            return StartPlan.rollbackToBase(base, write);
        }
        return StartPlan.refused("The update from modl " + pending.from() + " to " + pending.to() + " must be rolled back by modl "
            + pending.from() + ", but this is modl " + base + ". Start modl " + pending.from() + " to restore the database.");
    }
}
