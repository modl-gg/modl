package gg.modl.backend.update.launcher;

import gg.modl.backend.infrastructure.util.FailureDescriptions;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.backend.update.install.VerifiedArtifacts;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.state.InstalledUpdateNotice;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.StartPlan;
import gg.modl.update.state.StartPlanner;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UnrecoverableUpdate;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateState;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.state.VerifiedCopy;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

public final class UpdateLauncher {
    public static final int IN_PROCESS = -1;
    static final int FAILURE = 1;
    static final String TIMED_OUT_REASON = "The update made no progress while starting";

    private final UpdateFiles files;
    private final ReleaseVersion base;
    private final ReleaseTrust trust;
    private final Path baseJar;
    private final ChildRunner runner;
    private final Function<Path, List<String>> command;
    private final PrintStream out;
    private final Clock clock;
    private final Pause pause;
    private final OutOfMemoryRestarts outOfMemoryRestarts;
    private boolean ranOutOfMemory;

    UpdateLauncher(UpdateFiles files, ReleaseVersion base, ReleaseTrust trust, Path baseJar, ChildRunner runner,
                   Function<Path, List<String>> command, PrintStream out, Clock clock, Pause pause) {
        this.files = files;
        this.base = base;
        this.trust = trust;
        this.baseJar = baseJar;
        this.runner = runner;
        this.command = command;
        this.out = out;
        this.clock = clock;
        this.pause = pause;
        this.outOfMemoryRestarts = new OutOfMemoryRestarts(clock);
    }

    public static int superviseServer(String[] args, LauncherSettings settings, Path baseJar) {
        return create(args, settings, baseJar).map(UpdateLauncher::superviseServer).orElse(FAILURE);
    }

    public static int runCommand(String[] args, LauncherSettings settings, Path baseJar) {
        return create(args, settings, baseJar).map(UpdateLauncher::runCommand).orElse(FAILURE);
    }

    private static Optional<UpdateLauncher> create(String[] args, LauncherSettings settings, Path baseJar) {
        UpdateFiles files = new UpdateFiles(settings.dataDirectory());
        ReleaseTrust trust = ReleaseTrust.of(ReleaseKeys.bundled(), files);
        ReleaseVersion base = ReleaseBuild.current().version();
        LauncherProtocol.Descriptor descriptor;
        try {
            descriptor = LauncherProtocol.Descriptor.ofThisLauncher(base, trust.keys().keyIds(), settings.dataDirectory());
        } catch (UpdateStateException e) {
            System.err.println("modl cannot start: " + e.getMessage());
            return Optional.empty();
        }
        ChildRunner runner = new SupervisedServer(descriptor.format(), System.err);
        return Optional.of(new UpdateLauncher(files, base, trust, baseJar, runner,
            jar -> ServerProcessCommand.forCurrentJvm(jar, args), System.err, Clock.systemUTC(), Thread::sleep));
    }

    int runCommand() {
        StartPlan plan;
        try {
            plan = StartPlanner.forCommand(base, TransactionKind.JAR, files.readState());
        } catch (UpdateStateException e) {
            return IN_PROCESS;
        }
        if (plan.usesBase()) {
            return IN_PROCESS;
        }
        announceInstalledUpdate(plan);
        try (PreparedStart start = prepared(plan)) {
            return runner.run(command.apply(start.jar()), null).code();
        } catch (IOException e) {
            out.println("modl cannot run the command: " + unusable(plan.version(), e));
            return FAILURE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return FAILURE;
        }
    }

    int superviseServer() {
        try {
            while (true) {
                StartPlan plan = nextPlan();
                if (plan.target() == StartPlan.Target.REFUSED) {
                    out.println("modl cannot start: " + plan.refusal());
                    recordStranded(plan);
                    return FAILURE;
                }
                announceInstalledUpdate(plan);
                Optional<PreparedStart> start = prepare(plan);
                if (start.isEmpty()) {
                    continue;
                }
                StartPlan started = start.get().plan();
                Optional<Integer> finished = afterExit(started, launch(start.get()));
                if (finished.isPresent()) {
                    return finished.get();
                }
            }
        } catch (IOException e) {
            out.println("modl cannot start: " + e.getMessage());
            return FAILURE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return FAILURE;
        }
    }

    private void recordStranded(StartPlan plan) {
        UpdateTransaction stranded = plan.stranded();
        if (stranded == null) {
            return;
        }
        try {
            files.recordStranded(stranded, clock.instant());
        } catch (IOException unwritable) {
            out.println("modl could not record the failed update in " + files.lastFailureFile() + " (" + unwritable.getMessage() + ")");
        }
    }

    private StartPlan nextPlan() throws IOException {
        UpdateState state = files.readState();
        StartPlan plan = StartPlanner.plan(base, TransactionKind.JAR, state, files.pendingFile());
        if (plan.deletePending()) {
            files.deletePending();
        }
        removeVersionsNotInUse(files.readState());
        return plan;
    }

    private void removeVersionsNotInUse(UpdateState state) {
        List<Path> remaining = files.deleteVersionsExcept(state.versionsInUse(base));
        if (!remaining.isEmpty()) {
            out.println("modl could not remove the earlier update files in " + remaining);
        }
    }

    private void announceInstalledUpdate(StartPlan plan) {
        if (plan.target() == StartPlan.Target.COMMITTED) {
            out.println(InstalledUpdateNotice.text(plan.version(), base, files.committedFile()));
        }
    }

    private Optional<PreparedStart> prepare(StartPlan plan) throws IOException {
        try {
            return Optional.of(prepared(plan));
        } catch (ArtifactMismatchException | NoSuchFileException unusable) {
            rollBackUnusable(plan, unusable);
            return Optional.empty();
        } catch (IOException unprepared) {
            if (plan.target() != StartPlan.Target.PENDING) {
                throw unprepared;
            }
            return Optional.of(currentVersionInstead(plan, unprepared));
        }
    }

    private PreparedStart prepared(StartPlan plan) throws IOException {
        if (plan.usesBase()) {
            return new PreparedStart(plan, baseJar, null);
        }
        VerifiedCopy copy = VerifiedArtifacts.copy(files, plan, ArtifactKind.SERVER, trust);
        return new PreparedStart(plan, copy.file(), copy);
    }

    private PreparedStart currentVersionInstead(StartPlan plan, IOException problem) throws IOException {
        String unprepared = "The update to modl " + plan.version() + " cannot be prepared (" + FailureDescriptions.describe(problem) + ").";
        UpdateState state = files.readState();
        UpdateTransaction pending = state.pending();
        if (pending == null || pending.phase() != UpdatePhase.STAGED) {
            throw new IOException(unprepared + " It is unfinished, so no other version may start; fix this and start modl again.", problem);
        }
        StartPlan current = StartPlanner.forCommand(base, TransactionKind.JAR, state);
        out.println(unprepared + " Starting modl " + current.version() + "; modl tries the update again on the next start.");
        try {
            return prepared(current);
        } catch (IOException unusable) {
            throw new IOException(unusable(current.version(), unusable), unusable);
        }
    }

    private ChildExit launch(PreparedStart start) throws IOException, InterruptedException {
        try (start) {
            StartPlan plan = start.plan();
            UpdateTransaction attempt = plan.pendingToWrite();
            if (attempt != null) {
                files.replacePending(attempt);
            }
            return runner.run(commandFor(start.jar()), deadlineFor(plan));
        }
    }

    private List<String> commandFor(Path jar) {
        List<String> arguments = new ArrayList<>(command.apply(jar));
        if (ranOutOfMemory) {
            ranOutOfMemory = false;
            arguments.add(1, "-D" + LauncherProtocol.RAN_OUT_OF_MEMORY + "=true");
        }
        return List.copyOf(arguments);
    }

    private @Nullable AttemptDeadline deadlineFor(StartPlan plan) {
        UpdateTransaction attempt = plan.pendingToWrite();
        return plan.supervisedWithDeadline() && attempt != null
            ? new AttemptDeadline(files, attempt.id(), clock.instant(), clock)
            : null;
    }

    private Optional<Integer> afterExit(StartPlan plan, ChildExit exit) throws IOException, InterruptedException {
        if (runner.stopping()) {
            return Optional.of(exit.code());
        }
        if (exit.restartRequested()) {
            return Optional.empty();
        }
        if (exit.restartForUpdate()) {
            if (files.readState().pending() == null) {
                out.println("modl asked to restart for an update, but " + files.pendingFile() + " holds none");
                return Optional.of(FAILURE);
            }
            return Optional.empty();
        }
        UpdateTransaction attempted = plan.pendingToWrite();
        if (plan.target() != StartPlan.Target.PENDING || attempted == null) {
            return afterRunning(exit);
        }
        UpdateState state = files.readState();
        UpdateTransaction unfinished = state.pending();
        if (unfinished == null || !unfinished.id().equals(attempted.id()) || state.pendingAlreadyCommitted()) {
            return afterRunning(exit);
        }
        return rollBackUnfinished(unfinished, exit) ? Optional.empty() : Optional.of(exit.code() == 0 ? FAILURE : exit.code());
    }

    private Optional<Integer> afterRunning(ChildExit exit) throws InterruptedException {
        if (!exit.outOfMemory()) {
            return Optional.of(exit.code());
        }
        if (!outOfMemoryRestarts.mayRestart()) {
            out.println("modl ran out of memory again after " + OutOfMemoryRestarts.MOST
                + " restarts within an hour and stops. Give it more memory with -Xmx and start it again.");
            return Optional.of(exit.code());
        }
        out.println("modl ran out of memory and starts again in " + OutOfMemoryRestarts.DELAY.toSeconds() + " seconds");
        ranOutOfMemory = true;
        pause.sleep(OutOfMemoryRestarts.DELAY);
        return runner.stopping() ? Optional.of(exit.code()) : Optional.empty();
    }

    boolean rollBackUnfinished(UpdateTransaction unfinished, ChildExit exit) throws IOException {
        UpdateTransaction pending = unfinished;
        if (exit.timedOut()) {
            UpdateTransaction recorded = files.updatePending(unfinished.id(), current -> current.timedOut(clock.instant(), TIMED_OUT_REASON));
            pending = recorded != null ? recorded : unfinished.timedOut(clock.instant(), TIMED_OUT_REASON);
        }
        Optional<String> refusal = UnrecoverableUpdate.refusalFor(pending, files.pendingFile());
        if (refusal.isPresent()) {
            out.println(refusal.get());
            return false;
        }
        files.updatePending(pending.id(), UpdateTransaction::rollingBack);
        out.println("The update to modl " + pending.to() + " did not start; returning to modl " + pending.from());
        return true;
    }

    private void rollBackUnusable(StartPlan plan, IOException problem) throws IOException {
        UpdateTransaction pending = files.readState().pending();
        if (plan.target() != StartPlan.Target.PENDING || pending == null || !pending.rollbackAllowed()) {
            throw new IOException(unusable(plan.version(), problem), problem);
        }
        out.println("The downloaded modl " + plan.version() + " is unusable (" + FailureDescriptions.describe(problem) + "); returning to modl "
            + pending.from());
        files.updatePending(pending.id(), UpdateTransaction::rollingBack);
    }

    private String unusable(ReleaseVersion version, IOException problem) {
        return "modl " + version + " in " + files.root() + " is unusable (" + FailureDescriptions.describe(problem) + "). Replace "
            + baseJar.getFileName() + " with modl " + version + " or newer.";
    }

    @FunctionalInterface
    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private record PreparedStart(StartPlan plan, Path jar, @Nullable VerifiedCopy copy) implements AutoCloseable {
        @Override
        public void close() {
            if (copy != null) {
                copy.close();
            }
        }
    }
}
