package gg.modl.backend.update.launcher;

import static gg.modl.backend.update.launcher.LauncherFixture.BASE;
import static gg.modl.backend.update.launcher.LauncherFixture.NOW;
import static gg.modl.backend.update.launcher.LauncherFixture.TARGET;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.state.CommittedUpdate;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.state.InstalledUpdateNotice;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UnrecoverableUpdate;
import gg.modl.update.state.UpdateDirection;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateLauncherSupervisionTest {
    private static final String BACKUP = "pre-update-1.zip";

    @TempDir
    Path temp;

    @Test
    void aStagedUpdateStartsTheVerifiedTargetAndEndsWithItsCommit() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        fixture.thenTheSupervisorIsStopped((files, deadline) -> {
            assertThat(deadline).isNotNull();
            UpdateTransaction attempt = files.readPending();
            assertThat(attempt.attempts()).isEqualTo(1);
            commit(files);
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString());
        assertThat(fixture.files.readPending()).isNull();
        assertThat(fixture.files.readState().committed().version()).isEqualTo(TARGET);
    }

    @Test
    void aCommittedUpdateKeepsStartingTheNewVersionAcrossRestarts() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        fixture.then((files, deadline) -> {
            commit(files);
            return new ChildExit(LauncherProtocol.RESTART_EXIT_CODE, false);
        }).thenTheSupervisorIsStopped((files, deadline) -> {
            assertThat(deadline).as("a committed start has no update deadline").isNull();
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString(), TARGET.toString());
    }

    @Test
    void everyStartRemovesOnlyTheVersionsNoLongerInUse() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        Path abandoned = Files.createDirectories(fixture.files.versionDirectory(ReleaseVersion.parse("3.0.5")));
        fixture.then((files, deadline) -> {
            assertThat(files.versionDirectory(TARGET)).as("the pending update keeps its version").isDirectory();
            assertThat(abandoned).doesNotExist();
            commit(files);
            return new ChildExit(LauncherProtocol.RESTART_EXIT_CODE, false);
        }).thenTheSupervisorIsStopped((files, deadline) -> new ChildExit(0, false));

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.files.versionDirectory(TARGET)).isDirectory();
        assertThat(abandoned).doesNotExist();
    }

    @Test
    void aRestartForAnUpdateWithoutAStagedUpdateStopsWithAReason() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.then((files, deadline) -> new ChildExit(LauncherProtocol.RESTART_FOR_UPDATE_EXIT_CODE, false));

        assertThat(fixture.supervise()).isEqualTo(UpdateLauncher.FAILURE);

        assertThat(fixture.launched).containsExactly(BASE.toString());
        assertThat(fixture.console()).contains("modl asked to restart for an update, but").contains("holds none");
    }

    @Test
    void aTamperedDownloadIsNeverStartedAndReturnsToTheBaseVersion() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        UpdateTransaction staged = fixture.staged();
        Files.write(fixture.files.resolve(staged.toArtifact()), new byte[] {9, 9});
        fixture.thenTheSupervisorIsStopped((files, deadline) -> {
            finishRollback(files);
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(BASE.toString());
        assertThat(fixture.console()).contains("The downloaded modl 3.0.1 is unusable").contains("returning to modl 3.0.0");
    }

    @Test
    void anInstalledUpdateKeepsStartingAndRunningCommandsAfterItsKeyWasRevoked() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        installTarget(fixture);
        fixture.revokeTheSigner();
        fixture.then((files, deadline) -> new ChildExit(0, false)).then((files, deadline) -> new ChildExit(0, false));

        assertThat(fixture.supervise()).isZero();
        assertThat(fixture.runCommand()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString(), TARGET.toString());
    }

    @Test
    void anUpdateWhoseKeyWasRevokedBeforeItsFirstStartIsRolledBack() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        fixture.revokeTheSigner();
        fixture.thenTheSupervisorIsStopped((files, deadline) -> {
            assertThat(files.readPending().direction()).isEqualTo(UpdateDirection.ROLLBACK);
            assertThat(files.readPending().attempts()).isZero();
            finishRollback(files);
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(BASE.toString());
        assertThat(fixture.console()).contains("The downloaded modl 3.0.1 is unusable").contains("does not verify");
    }

    @Test
    void aRollbackToAnInstalledVersionStartsAfterItsKeyWasRevoked() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        String installed = fixture.stageTarget();
        UpdateTransaction newer = UpdateTransaction.builder("newer", TransactionKind.JAR, TARGET, ReleaseVersion.parse("3.0.2"), NOW)
            .fromArtifact(installed)
            .toArtifact(fixture.files.relativeArtifact(ReleaseVersion.parse("3.0.2"), ArtifactKind.SERVER))
            .build();
        fixture.files.writePending(newer.rollingBack());
        fixture.revokeTheSigner();
        fixture.thenTheSupervisorIsStopped((files, deadline) -> {
            finishRollback(files);
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString());
    }

    @Test
    void anUpdateThatCannotBeCopiedYetStartsTheCurrentVersionAndIsTriedAgain() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        UpdateTransaction staged = fixture.staged();
        Files.writeString(fixture.files.runDirectory(), "not a directory");
        fixture.then((files, deadline) -> {
            assertThat(deadline).isNull();
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(BASE.toString());
        assertThat(fixture.files.readPending()).isEqualTo(staged);
        assertThat(fixture.console()).contains("The update to modl 3.0.1 cannot be prepared (")
            .contains("Starting modl 3.0.0; modl tries the update again on the next start.");

        Files.delete(fixture.files.runDirectory());
        fixture.then((files, deadline) -> {
            commit(files);
            return new ChildExit(0, false);
        });
        assertThat(fixture.supervise()).isZero();
        assertThat(fixture.launched).containsExactly(BASE.toString(), TARGET.toString());
    }

    @Test
    void anUpdateThatChangedTheDatabaseIsNeverReplacedByTheOldVersionWhenItCannotBeCopied() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        write(fixture.files, t -> t.migrating(true));
        UpdateTransaction started = fixture.files.readPending();
        Files.writeString(fixture.files.runDirectory(), "not a directory");

        assertThat(fixture.supervise()).isEqualTo(UpdateLauncher.FAILURE);

        assertThat(fixture.launched).isEmpty();
        assertThat(fixture.files.readPending()).isEqualTo(started);
        assertThat(fixture.console()).contains("modl cannot start: The update to modl 3.0.1 cannot be prepared (");
    }

    @Test
    void anInstalledUpdateThatRunsInPlaceOfTheJarIsNamed() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        installTarget(fixture);
        fixture.then((files, deadline) -> new ChildExit(0, false)).then((files, deadline) -> new ChildExit(0, false));
        String notice = InstalledUpdateNotice.text(TARGET, BASE, fixture.files.committedFile());

        fixture.supervise();
        assertThat(fixture.console()).containsOnlyOnce(notice);

        fixture.runCommand();
        assertThat(fixture.console().split(Pattern.quote(notice), -1)).hasSize(3);
    }

    @Test
    void anAttemptThatMadeNoProgressIsRecordedAsTimedOutAndRolledBack() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        fixture.then((files, deadline) -> {
            write(files, UpdateTransaction::backingUp);
            return new ChildExit(143, true);
        }).thenTheSupervisorIsStopped((files, deadline) -> {
            UpdateTransaction rollingBack = files.readPending();
            assertThat(rollingBack.direction()).isEqualTo(UpdateDirection.ROLLBACK);
            assertThat(rollingBack.failure()).isEqualTo(UpdateLauncher.TIMED_OUT_REASON);
            assertThat(rollingBack.exhausted()).isTrue();
            finishRollback(files);
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString(), BASE.toString());
        assertThat(fixture.console()).contains("The update to modl 3.0.1 did not start; returning to modl 3.0.0");
    }

    @Test
    void theChildCrashingAfterEachStateWriteEitherReturnsSafelyOrStopsWithTheWayBack() throws Exception {
        List<Step> steps = List.of(
            new Step("staged", t -> t, true),
            new Step("backing up", UpdateTransaction::backingUp, true),
            new Step("migrated without schema changes", t -> t.backingUp().migrating(false), true),
            new Step("migrating with a backup", t -> t.backingUp().migrating(true, BACKUP, "a".repeat(64)), true),
            new Step("starting with a backup", t -> t.backingUp().migrating(true, BACKUP, "a".repeat(64)).starting(), true),
            new Step("migrating without a backup", t -> t.migrating(true), false),
            new Step("starting without a backup", t -> t.migrating(true).starting(), false));
        for (Step step : steps) {
            Path directory = temp.resolve("child-" + steps.indexOf(step));
            Files.createDirectories(directory);
            LauncherFixture fixture = new LauncherFixture(directory);
            fixture.staged();
            fixture.then((files, deadline) -> {
                write(files, step.write());
                return new ChildExit(1, false);
            });
            if (step.returns()) {
                fixture.thenTheSupervisorIsStopped((files, deadline) -> {
                    UpdateTransaction rollingBack = files.readPending();
                    assertThat(rollingBack.direction()).as(step.name()).isEqualTo(UpdateDirection.ROLLBACK);
                    if (rollingBack.databaseMayHaveChanged()) {
                        assertThat(rollingBack.backup()).as(step.name()).isNotNull();
                    }
                    finishRollback(files);
                    return new ChildExit(0, false);
                });
                assertThat(fixture.supervise()).as(step.name()).isZero();
                assertThat(fixture.launched).as(step.name()).containsExactly(TARGET.toString(), BASE.toString());
            } else {
                assertThat(fixture.supervise()).as(step.name()).isEqualTo(1);
                assertThat(fixture.launched).as(step.name()).containsExactly(TARGET.toString());
                assertThat(fixture.console()).as(step.name())
                    .contains(UnrecoverableUpdate.refusalFor(fixture.files.readPending(), fixture.files.pendingFile()).orElseThrow());
                assertThat(fixture.files.readPending().direction()).as(step.name()).isEqualTo(UpdateDirection.FORWARD);
            }
        }
    }

    @Test
    void anUpdateThatUsedUpItsAttemptsWithoutABackupIsNeverStartedAgain() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        for (int attempt = 1; attempt <= UpdateTransaction.MAX_ATTEMPTS; attempt++) {
            fixture.then((files, deadline) -> {
                write(files, t -> t.phase() == UpdatePhase.STAGED ? t.migrating(true) : t);
                return new ChildExit(1, false);
            });
            assertThat(fixture.supervise()).isEqualTo(1);
        }
        UpdateTransaction exhausted = fixture.files.readPending();
        assertThat(exhausted.exhausted()).isTrue();

        assertThat(fixture.supervise()).isEqualTo(1);
        assertThat(fixture.supervise()).isEqualTo(1);

        assertThat(fixture.launched).hasSize(UpdateTransaction.MAX_ATTEMPTS).containsOnly(TARGET.toString());
        assertThat(fixture.files.readPending()).isEqualTo(exhausted);
        assertThat(fixture.console()).contains(UnrecoverableUpdate.refusalFor(exhausted, fixture.files.pendingFile()).orElseThrow());
        FailedUpdate failure = fixture.files.readLastFailure();
        assertThat(failure.from()).isEqualTo(BASE);
        assertThat(failure.to()).isEqualTo(TARGET);
        assertThat(failure.restored()).isFalse();
    }

    @Test
    void theSupervisorDyingAfterEachStateWriteResumesFromWhatIsOnDisk() throws Exception {
        List<UnaryOperator<UpdateTransaction>> writes = List.of(
            t -> t,
            fromStaged(UpdateTransaction::backingUp),
            fromStaged(t -> t.backingUp().migrating(true, BACKUP, "a".repeat(64))),
            fromStaged(t -> t.backingUp().migrating(true, BACKUP, "a".repeat(64)).starting()));
        for (UnaryOperator<UpdateTransaction> write : writes) {
            Path directory = temp.resolve("supervisor-" + writes.indexOf(write));
            Files.createDirectories(directory);
            LauncherFixture fixture = new LauncherFixture(directory);
            fixture.staged();
            for (int attempt = 1; attempt <= UpdateTransaction.MAX_ATTEMPTS; attempt++) {
                int expected = attempt;
                fixture.thenTheSupervisorIsStopped((files, deadline) -> {
                    assertThat(files.readPending().attempts()).isEqualTo(expected);
                    write(files, write);
                    return new ChildExit(137, false);
                });
                fixture.supervise();
            }
            fixture.thenTheSupervisorIsStopped((files, deadline) -> {
                assertThat(files.readPending().direction()).isEqualTo(UpdateDirection.ROLLBACK);
                finishRollback(files);
                return new ChildExit(0, false);
            });

            assertThat(fixture.supervise()).isZero();

            assertThat(fixture.launched).hasSize(UpdateTransaction.MAX_ATTEMPTS + 1).endsWith(BASE.toString())
                .startsWith(TARGET.toString(), TARGET.toString(), TARGET.toString());
            assertThat(fixture.files.readPending()).isNull();
        }
    }

    @Test
    void aCommandBesideAStagedUpdateRunsInProcessAndRewritesNothing() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        UpdateTransaction staged = fixture.staged();
        byte[] before = Files.readAllBytes(fixture.files.pendingFile());

        assertThat(fixture.runCommand()).isEqualTo(UpdateLauncher.IN_PROCESS);

        assertThat(Files.readAllBytes(fixture.files.pendingFile())).isEqualTo(before);
        assertThat(fixture.files.readPending()).isEqualTo(staged);
        assertThat(fixture.launched).isEmpty();
    }

    @Test
    void aCommandAfterACommittedUpdateRunsTheVerifiedNewVersion() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        installTarget(fixture);
        fixture.then((files, deadline) -> {
            assertThat(deadline).isNull();
            return new ChildExit(0, false);
        });

        assertThat(fixture.runCommand()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString());
    }

    @Test
    void aServerThatRanOutOfMemoryStartsAgainAfterAPauseAndOnlyThreeTimesAnHour() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        for (int start = 0; start <= OutOfMemoryRestarts.MOST; start++) {
            fixture.then((files, deadline) -> new ChildExit(ChildExit.OUT_OF_MEMORY, false));
        }

        assertThat(fixture.supervise()).isEqualTo(ChildExit.OUT_OF_MEMORY);

        assertThat(fixture.launched).hasSize(OutOfMemoryRestarts.MOST + 1).containsOnly(BASE.toString());
        assertThat(fixture.arguments.getFirst()).isEmpty();
        assertThat(fixture.arguments.subList(1, fixture.arguments.size())).containsOnly(List.of("-Dmodl.ran-out-of-memory=true"));
        assertThat(fixture.pauses).hasSize(OutOfMemoryRestarts.MOST).containsOnly(OutOfMemoryRestarts.DELAY);
        assertThat(fixture.console()).contains("modl ran out of memory and starts again in 10 seconds")
            .contains("modl ran out of memory again after 3 restarts within an hour and stops.");
    }

    @Test
    void anUpdateThatRunsOutOfMemoryWhileItStartsIsRolledBackInsteadOfRetried() throws Exception {
        LauncherFixture fixture = new LauncherFixture(temp);
        fixture.staged();
        fixture.then((files, deadline) -> {
            write(files, UpdateTransaction::backingUp);
            return new ChildExit(ChildExit.OUT_OF_MEMORY, false);
        }).thenTheSupervisorIsStopped((files, deadline) -> {
            finishRollback(files);
            return new ChildExit(0, false);
        });

        assertThat(fixture.supervise()).isZero();

        assertThat(fixture.launched).containsExactly(TARGET.toString(), BASE.toString());
        assertThat(fixture.pauses).isEmpty();
    }

    private static void installTarget(LauncherFixture fixture) throws IOException {
        fixture.files.writeCommitted(CommittedUpdate.of(fixture.staged(), NOW));
        fixture.files.deletePending();
    }

    private static void commit(UpdateFiles files) throws IOException {
        UpdateTransaction pending = files.readPending();
        files.writeCommitted(CommittedUpdate.of(pending.backingUp().migrating(false).starting(), NOW));
        files.deletePending();
    }

    private static UnaryOperator<UpdateTransaction> fromStaged(UnaryOperator<UpdateTransaction> change) {
        return t -> t.phase() == UpdatePhase.STAGED ? change.apply(t) : t;
    }

    private static void write(UpdateFiles files, UnaryOperator<UpdateTransaction> change) throws IOException {
        files.writePending(change.apply(files.readPending()));
    }

    private static void finishRollback(UpdateFiles files) throws IOException {
        UpdateTransaction pending = files.readPending();
        files.writeLastFailure(FailedUpdate.of(pending, NOW, pending.databaseMayHaveChanged()));
        files.deletePending();
    }

    private record Step(String name, UnaryOperator<UpdateTransaction> write, boolean returns) {
    }
}
