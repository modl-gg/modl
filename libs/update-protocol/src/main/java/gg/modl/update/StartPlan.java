package gg.modl.update;

import org.jspecify.annotations.Nullable;

public final class StartPlan {
    public enum Target {
        BASE,
        PENDING,
        ROLLBACK,
        COMMITTED,
        REFUSED
    }

    private final Target target;
    private final @Nullable ReleaseVersion version;
    private final @Nullable String artifact;
    private final @Nullable UpdateTransaction pendingToWrite;
    private final boolean deletePending;
    private final @Nullable String refusal;

    private StartPlan(Target target, @Nullable ReleaseVersion version, @Nullable String artifact, @Nullable UpdateTransaction pendingToWrite,
                      boolean deletePending, @Nullable String refusal) {
        this.target = target;
        this.version = version;
        this.artifact = artifact;
        this.pendingToWrite = pendingToWrite;
        this.deletePending = deletePending;
        this.refusal = refusal;
    }

    static StartPlan base(ReleaseVersion base, boolean deletePending) {
        return new StartPlan(Target.BASE, base, null, null, deletePending, null);
    }

    static StartPlan committed(ReleaseVersion version, String artifact, boolean deletePending) {
        return new StartPlan(Target.COMMITTED, version, artifact, null, deletePending, null);
    }

    static StartPlan pendingTarget(ReleaseVersion version, String artifact, UpdateTransaction attempt) {
        return new StartPlan(Target.PENDING, version, artifact, attempt, false, null);
    }

    static StartPlan rollbackTarget(ReleaseVersion version, String artifact, @Nullable UpdateTransaction write) {
        return new StartPlan(Target.ROLLBACK, version, artifact, write, false, null);
    }

    static StartPlan rollbackToBase(ReleaseVersion base, @Nullable UpdateTransaction write) {
        return new StartPlan(Target.ROLLBACK, base, null, write, false, null);
    }

    static StartPlan refused(String refusal) {
        return new StartPlan(Target.REFUSED, null, null, null, false, refusal);
    }

    public Target target() {
        return target;
    }

    public ReleaseVersion version() {
        if (version == null) {
            throw new IllegalStateException("A refused start plan names no version");
        }
        return version;
    }

    public @Nullable String artifact() {
        return artifact;
    }

    public boolean usesBase() {
        return artifact == null && target != Target.REFUSED;
    }

    public boolean supervisedWithDeadline() {
        return target == Target.PENDING;
    }

    public @Nullable UpdateTransaction pendingToWrite() {
        return pendingToWrite;
    }

    public boolean deletePending() {
        return deletePending;
    }

    public String refusal() {
        if (refusal == null) {
            throw new IllegalStateException("Only a refused start plan has a refusal");
        }
        return refusal;
    }
}
