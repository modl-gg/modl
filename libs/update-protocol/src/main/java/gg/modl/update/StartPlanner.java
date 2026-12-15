package gg.modl.update;

import org.jspecify.annotations.Nullable;

public final class StartPlanner {
    private StartPlanner() {
    }

    public static StartPlan plan(ReleaseVersion base, TransactionKind kind, UpdateState state) {
        boolean deletePending = state.pendingAlreadyCommitted();
        UpdateTransaction pending = state.pending();
        if (pending != null && pending.kind() == kind && appliesTo(base, kind, pending)) {
            return fromPending(base, pending);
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

    private static StartPlan fromPending(ReleaseVersion base, UpdateTransaction pending) {
        if (pending.direction() == UpdateDirection.ROLLBACK) {
            return rollback(base, pending, null);
        }
        if (pending.exhausted()) {
            if (!pending.rollbackAllowed()) {
                return stranded(pending);
            }
            UpdateTransaction rolledBack = pending.rollingBack();
            return rollback(base, rolledBack, rolledBack);
        }
        if (pending.toArtifact() == null) {
            return StartPlan.refused("The update to modl " + pending.to() + " names no artifact. Replace the modl jar with modl "
                + pending.to() + " or move updates/pending.json away.");
        }
        return StartPlan.pendingTarget(pending.to(), pending.toArtifact(), pending.nextAttempt());
    }

    private static StartPlan stranded(UpdateTransaction pending) {
        return StartPlan.stranded("The update from modl " + pending.from() + " to " + pending.to() + " did not finish and may have"
            + " changed the database, and no pre-update backup exists, so modl stopped trying it. Replace the modl jar with modl "
            + pending.to() + " to finish it, or restore your own database backup, move updates/pending.json away, and start modl "
            + pending.from() + ".", pending);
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
