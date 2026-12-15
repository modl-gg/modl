package gg.modl.backend.update.guard;

import gg.modl.update.ReleaseVersion;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdateDirection;
import gg.modl.update.UpdatePhase;
import gg.modl.update.UpdateTransaction;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public final class UpgradeDecision {
    static final ReleaseVersion BEFORE_FIRST_RELEASE = ReleaseVersion.parse("0.0.0");

    private UpgradeDecision() {
    }

    public record Inputs(
        ReleaseVersion current,
        ReleaseVersion minUpgradeFrom,
        @Nullable UpdateTransaction pending,
        @Nullable String runningArtifact,
        boolean hasModlTables,
        @Nullable String lastRunVersion,
        String databaseId,
        boolean schemaAboveBinary,
        boolean allowDowngrade,
        String newTransactionId,
        Instant now
    ) {
    }

    public sealed interface Action permits Proceed, Refuse, RollBack, Upgrade, Resume {
    }

    public record Proceed(boolean freshInstall) implements Action {
    }

    public record Refuse(String message) implements Action {
    }

    public record RollBack(UpdateTransaction pending, boolean restore) implements Action {
    }

    public record Upgrade(UpdateTransaction transaction, boolean backUp, boolean restoreFirst) implements Action {
    }

    public record Resume(UpdateTransaction transaction) implements Action {
    }

    public static Action decide(Inputs in) {
        UpdateTransaction pending = in.pending();
        if (pending != null) {
            return withPending(in, pending);
        }
        return withoutPending(in);
    }

    private static Action withoutPending(Inputs in) {
        if (!in.hasModlTables()) {
            return new Proceed(true);
        }
        if (in.lastRunVersion() == null) {
            return new Upgrade(newTransaction(in, BEFORE_FIRST_RELEASE), true, false);
        }
        ReleaseVersion recorded = ReleaseVersion.tryParse(in.lastRunVersion());
        if (recorded == null) {
            return new Refuse("The database records an unknown modl version (" + in.lastRunVersion() + "). Use the modl version that"
                + " last ran on it.");
        }
        if (recorded.equals(in.current())) {
            return new Proceed(false);
        }
        if (in.current().isNewerThan(recorded)) {
            if (tooOldFor(recorded, in)) {
                return new Refuse(installFirst(recorded, in));
            }
            return new Upgrade(newTransaction(in, recorded), true, false);
        }
        if (in.allowDowngrade() && !in.schemaAboveBinary()) {
            return new Proceed(false);
        }
        return new Refuse("This database was last used by modl " + recorded + ", which is newer than this modl " + in.current()
            + ". Start modl " + recorded + " again, or restore a backup made by modl " + in.current() + " into an empty"
            + " database with this version's restore command.");
    }

    public static Action returnTo(UpdateTransaction pending) {
        if (pending.backup() != null && pending.phase().mayHaveChangedDatabase()) {
            return new RollBack(pending, true);
        }
        if (!pending.databaseMayHaveChanged()) {
            return new RollBack(pending, false);
        }
        return new Refuse("The update from modl " + pending.from() + " to " + pending.to() + " may have changed the database and no"
            + " pre-update backup exists. Restore your own backup, or start modl " + pending.to() + " again.");
    }

    private static Action withPending(Inputs in, UpdateTransaction pending) {
        String recordedDatabase = pending.databaseId();
        if (recordedDatabase != null && !recordedDatabase.equals(in.databaseId())) {
            return new Refuse("updates/pending.json belongs to another database than the one configured. Configure that database"
                + " again, or move updates/pending.json away if you know the update never touched this database.");
        }
        ReleaseVersion current = in.current();
        if (current.equals(pending.from())) {
            Action deferred = deferring(in, pending);
            return deferred != null ? deferred : returnTo(pending);
        }
        if (pending.direction() == UpdateDirection.ROLLBACK) {
            return new Refuse("The update from modl " + pending.from() + " to " + pending.to() + " is being rolled back. Start modl "
                + pending.from() + " to finish returning to it.");
        }
        if (current.equals(pending.to())) {
            return continueTo(in, pending);
        }
        if (current.isNewerThan(pending.from()) && current.isNewerThan(pending.to())) {
            if (tooOldFor(pending.from(), in)) {
                return new Refuse(installFirst(pending.from(), in));
            }
            UpdateTransaction replacement = UpdateTransaction.replacing(pending, in.newTransactionId(), current, in.now(),
                in.databaseId());
            boolean changed = pending.databaseMayHaveChanged();
            return new Upgrade(replacement, pending.backup() == null && !changed, changed && pending.backup() != null);
        }
        return new Refuse("An update from modl " + pending.from() + " to " + pending.to() + " is unfinished. Start modl "
            + pending.from() + " to roll it back, or modl " + pending.to() + " to finish it.");
    }

    private static @Nullable Action deferring(Inputs in, UpdateTransaction pending) {
        if (!pending.kind().supervised() || pending.direction() != UpdateDirection.FORWARD || pending.phase() != UpdatePhase.STAGED
            || pending.exhausted()) {
            return null;
        }
        Action withoutPending = withoutPending(in);
        return withoutPending instanceof Proceed ? withoutPending : null;
    }

    private static Action continueTo(Inputs in, UpdateTransaction pending) {
        UpdateTransaction adopted = pending.adopted(in.databaseId(), runsStagedArtifact(in, pending));
        UpdatePhase phase = pending.phase();
        if (phase == UpdatePhase.UNKNOWN) {
            return new Refuse("updates/pending.json records the update to modl " + pending.to() + " in a phase this modl does not"
                + " know. Start the modl version that wrote it, or move updates/pending.json away.");
        }
        if (phase.beforeMigration()) {
            if (tooOldFor(pending.from(), in)) {
                return new Refuse(installFirst(pending.from(), in));
            }
            return new Upgrade(adopted, true, false);
        }
        if (phase == UpdatePhase.STARTING) {
            return new Resume(adopted);
        }
        return new Upgrade(adopted, false, pending.databaseMayHaveChanged() && pending.backup() != null);
    }

    private static boolean runsStagedArtifact(Inputs in, UpdateTransaction pending) {
        String staged = pending.toArtifact();
        return pending.kind().supervised() && staged != null && staged.equals(in.runningArtifact());
    }

    private static UpdateTransaction newTransaction(Inputs in, ReleaseVersion from) {
        return UpdateTransaction.builder(in.newTransactionId(), TransactionKind.MANUAL, from, in.current(), in.now())
            .databaseId(in.databaseId())
            .build();
    }

    private static boolean tooOldFor(ReleaseVersion from, Inputs in) {
        return !BEFORE_FIRST_RELEASE.equals(from) && from.isOlderThan(in.minUpgradeFrom());
    }

    private static String installFirst(ReleaseVersion recorded, Inputs in) {
        return "modl " + in.current() + " upgrades databases from modl " + in.minUpgradeFrom() + " or newer, but this one was last"
            + " used by modl " + recorded + ". Install modl " + in.minUpgradeFrom() + " first, start it once, then this version.";
    }
}
