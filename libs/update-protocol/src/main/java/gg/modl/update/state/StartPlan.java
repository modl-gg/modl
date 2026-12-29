package gg.modl.update.state;

import gg.modl.update.version.ReleaseVersion;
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
    private final @Nullable UpdateTransaction stranded;

    private StartPlan(Target target, @Nullable ReleaseVersion version, @Nullable String artifact, @Nullable UpdateTransaction pendingToWrite,
                      boolean deletePending, @Nullable String refusal, @Nullable UpdateTransaction stranded) {
        this.target = target;
        this.version = version;
        this.artifact = artifact;
        this.pendingToWrite = pendingToWrite;
        this.deletePending = deletePending;
        this.refusal = refusal;
        this.stranded = stranded;
    }

    static StartPlan base(ReleaseVersion base, boolean deletePending) {
        return new StartPlan(Target.BASE, base, null, null, deletePending, null, null);
    }

    static StartPlan committed(ReleaseVersion version, String artifact, boolean deletePending) {
        return new StartPlan(Target.COMMITTED, version, artifact, null, deletePending, null, null);
    }

    static StartPlan pendingTarget(ReleaseVersion version, String artifact, UpdateTransaction attempt) {
        return new StartPlan(Target.PENDING, version, artifact, attempt, false, null, null);
    }

    static StartPlan rollbackTarget(ReleaseVersion version, String artifact, @Nullable UpdateTransaction write) {
        return new StartPlan(Target.ROLLBACK, version, artifact, write, false, null, null);
    }

    static StartPlan rollbackToBase(ReleaseVersion base, @Nullable UpdateTransaction write) {
        return new StartPlan(Target.ROLLBACK, base, null, write, false, null, null);
    }

    static StartPlan refused(String refusal) {
        return new StartPlan(Target.REFUSED, null, null, null, false, refusal, null);
    }

    static StartPlan stranded(String refusal, UpdateTransaction stranded) {
        return new StartPlan(Target.REFUSED, null, null, null, false, refusal, stranded);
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

    public boolean runsInstalledVersion() {
        return target == Target.COMMITTED || target == Target.ROLLBACK;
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

    public @Nullable UpdateTransaction stranded() {
        return stranded;
    }

    public String refusal() {
        if (refusal == null) {
            throw new IllegalStateException("Only a refused start plan has a refusal");
        }
        return refusal;
    }
}
