package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.state.CommittedUpdate;
import gg.modl.update.state.InstalledUpdateNotice;
import gg.modl.update.state.StartPlan;
import gg.modl.update.state.StartPlanner;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UnrecoverableUpdate;
import gg.modl.update.state.UpdateDirection;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateState;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.time.Clock;
import java.util.Optional;

public final class StartJournal {
    static final String RESTART_REMEDY = "Restart the Minecraft server to finish or roll back the update.";

    private final UpdateFiles files;
    private final Clock clock;
    private final PluginLogger logger;
    private volatile @Nullable String attempt;
    private volatile boolean touchesUpdate;

    public StartJournal(UpdateFiles files, Clock clock, PluginLogger logger) {
        this.files = files;
        this.clock = clock;
        this.logger = logger;
    }

    UpdateState read() throws IOException {
        return files.readState();
    }

    PayloadPlan plan(ReleaseVersion base) throws IOException {
        UpdateState state = read();
        StartPlan start = StartPlanner.plan(base, TransactionKind.EMBEDDED, state, files.pendingFile());
        UpdateTransaction stranded = start.stranded();
        if (stranded != null) recordStranded(stranded);
        return PayloadPlan.of(start, state.versionsInUse(base));
    }

    private void recordStranded(UpdateTransaction stranded) {
        try {
            files.recordStranded(stranded, clock.instant());
        } catch (IOException unwritable) {
            logger.debug("The failed update could not be recorded in " + files.lastFailureFile() + ": " + unwritable.getMessage());
        }
    }

    void newLaunch() {
        attempt = null;
        touchesUpdate = false;
    }

    void planned(PayloadPlan plan) {
        if (plan.attemptsUpdate() || plan.rollsBack()) touchesUpdate = true;
    }

    boolean launchTouchesUpdate() {
        return touchesUpdate;
    }

    void begin(PayloadPlan plan) throws IOException {
        if (plan.start().deletePending()) files.deletePending();
        UpdateTransaction write = plan.start().pendingToWrite();
        if (write != null) files.writePending(write);
        if (plan.attemptsUpdate()) attempt = plan.transactionId();
    }

    Optional<String> rollBackAfterStartFailure(String transactionId, String reason) throws IOException {
        UpdateTransaction recorded = files.updatePending(transactionId,
                pending -> pending.direction() == UpdateDirection.FORWARD && pending.rollbackAllowed()
                        ? pending.rollingBack().failed(reason)
                        : pending);
        if (recorded == null) return Optional.of(files.pendingFile() + " no longer records the update. " + RESTART_REMEDY);
        if (recorded.direction() == UpdateDirection.ROLLBACK) return Optional.empty();
        return UnrecoverableUpdate.refusalFor(recorded, files.pendingFile());
    }

    String installedUpdateNotice(ReleaseVersion installed, ReleaseVersion base) {
        return InstalledUpdateNotice.text(installed, base, files.committedFile());
    }

    boolean committed(String transactionId) throws IOException {
        CommittedUpdate committed = files.readCommitted();
        return committed != null && committed.transactionId().equals(transactionId);
    }

    ReleaseVersion running(ReleaseVersion base) throws IOException {
        return StartPlanner.forCommand(base, TransactionKind.EMBEDDED, read()).version();
    }

    boolean hasStagedUpdate() throws IOException {
        UpdateTransaction pending = files.readState().pending();
        return pending != null && pending.kind() == TransactionKind.EMBEDDED && pending.direction() == UpdateDirection.FORWARD
                && pending.phase() == UpdatePhase.STAGED;
    }

    public void recordStall(String reason) {
        String stalled = attempt;
        if (stalled == null) return;
        try {
            files.updatePending(stalled, pending -> pending.direction() == UpdateDirection.ROLLBACK
                    ? pending
                    : pending.timedOut(clock.instant(), reason));
        } catch (IOException unwritable) {
            logger.warning("The stalled update could not be recorded (" + unwritable.getMessage()
                    + "). " + RESTART_REMEDY);
        }
    }
}
