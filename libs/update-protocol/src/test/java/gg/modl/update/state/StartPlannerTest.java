package gg.modl.update.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.state.StartPlan.Target;
import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StartPlannerTest {
    private static final ReleaseVersion V300 = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion V301 = ReleaseVersion.parse("3.0.1");
    private static final ReleaseVersion V302 = ReleaseVersion.parse("3.0.2");
    private static final ReleaseVersion V310 = ReleaseVersion.parse("3.1.0");
    private static final String TO_ARTIFACT = "versions/3.0.1/modl-server-3.0.1.jar";
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final Path PENDING_FILE = Paths.get("data", "updates", "pending.json").toAbsolutePath();

    @Test
    void committedTransactionWinsOverPending() {
        CommittedUpdate committed = CommittedUpdate.of(staged(V300, V301).starting(), NOW);

        StartPlan plan = jar(V300, new UpdateState(null, committed, true));

        assertEquals(Target.COMMITTED, plan.target());
        assertEquals(TO_ARTIFACT, plan.artifact());
        assertTrue(plan.deletePending());
    }

    @Test
    void replacedBaseThatIsNewerOrEqualIsUsed() {
        UpdateTransaction pending = staged(V300, V301);

        assertEquals(Target.BASE, jar(V301, state(pending)).target());
        assertEquals(Target.BASE, jar(V302, state(pending)).target());
    }

    @Test
    void jarUpdatesMayCrossTheLine() {
        UpdateTransaction pending = UpdateTransaction.builder("t", TransactionKind.JAR, V300, V310, NOW)
            .toArtifact("versions/3.1.0/modl-server-3.1.0.jar").build();

        assertEquals(Target.PENDING, jar(V300, state(pending)).target());
    }

    @Test
    void embeddedNeverCrossesTheLine() {
        UpdateTransaction pending = UpdateTransaction.builder("t", TransactionKind.EMBEDDED, V300, V310, NOW)
            .toArtifact("versions/3.1.0/modl-embedded-3.1.0.zip").build();

        assertEquals(Target.BASE, StartPlanner.plan(V300, TransactionKind.EMBEDDED, state(pending), PENDING_FILE).target());
    }

    @Test
    void embeddedNeverRunsAnotherVersionUnderAPrereleaseOrAPrereleaseUnderAStableBase() {
        ReleaseVersion candidate = ReleaseVersion.parse("3.0.1-rc.1");
        UpdateTransaction intoCandidate = UpdateTransaction.builder("t", TransactionKind.EMBEDDED, V300, candidate, NOW)
            .toArtifact("versions/3.0.1-rc.1/modl-embedded-3.0.1-rc.1.zip").build();
        CommittedUpdate finalUnderCandidate = new CommittedUpdate("t", TransactionKind.EMBEDDED, V301,
            "versions/3.0.1/modl-embedded-3.0.1.zip", NOW);

        assertEquals(Target.BASE, StartPlanner.plan(V300, TransactionKind.EMBEDDED, state(intoCandidate), PENDING_FILE).target());
        assertEquals(Target.BASE, StartPlanner.plan(candidate, TransactionKind.EMBEDDED,
            new UpdateState(null, finalUnderCandidate, false), PENDING_FILE).target());
    }

    @Test
    void rollbackStartsTheFromArtifact() {
        UpdateTransaction pending = UpdateTransaction.builder("t", TransactionKind.JAR, V301, V302, NOW)
            .fromArtifact(TO_ARTIFACT).toArtifact("versions/3.0.2/modl-server-3.0.2.jar").build().rollingBack();

        StartPlan plan = jar(V300, state(pending));

        assertEquals(Target.ROLLBACK, plan.target());
        assertEquals(V301, plan.version());
        assertNull(plan.pendingToWrite());
    }

    @Test
    void rollbackWithoutFromArtifactNeedsTheBaseVersion() {
        StartPlan matching = jar(V300, state(staged(V300, V301).rollingBack()));
        assertEquals(Target.ROLLBACK, matching.target());
        assertTrue(matching.usesBase());

        assertEquals(Target.REFUSED, jar(V300, state(staged(V301, V302).rollingBack())).target());
    }

    @Test
    void exhaustedAttemptsRollBackWhenABackupExists() {
        UpdateTransaction pending = exhausted(staged(V300, V301).migrating(true, "pre-update-1.zip", HASH).starting());

        StartPlan plan = jar(V300, state(pending));

        assertEquals(Target.ROLLBACK, plan.target());
        assertEquals(UpdateDirection.ROLLBACK, plan.pendingToWrite().direction());
    }

    @Test
    void anUpdateThatNeverReachedMigrationRollsBackWithAnUntouchedDatabase() {
        for (UpdateTransaction pending : new UpdateTransaction[] {staged(V300, V301), staged(V300, V301).backingUp()}) {
            StartPlan plan = jar(V300, state(exhausted(pending)));

            assertEquals(Target.ROLLBACK, plan.target());
            assertEquals(false, plan.pendingToWrite().schemaChanges());
            assertTrue(plan.pendingToWrite().rollbackAllowed());
        }
        assertNull(staged(V300, V301).migrating(false).rollingBack().backup());
    }

    @Test
    void aMigrationWithoutSchemaChangesRollsBackWithoutABackup() {
        StartPlan plan = jar(V300, state(exhausted(staged(V300, V301).migrating(false).starting())));

        assertEquals(Target.ROLLBACK, plan.target());
    }

    @Test
    void exhaustedAttemptsWithoutABackupStopTryingAndNameBothWaysOut() {
        UpdateTransaction pending = exhausted(staged(V300, V301).migrating(true).starting());

        for (TransactionKind kind : new TransactionKind[] {TransactionKind.JAR, TransactionKind.EMBEDDED}) {
            StartPlan plan = StartPlanner.plan(V300, kind, state(ofKind(pending, kind)), PENDING_FILE);

            assertEquals(Target.REFUSED, plan.target());
            assertNull(plan.pendingToWrite());
            assertFalse(plan.deletePending());
            assertEquals(ofKind(pending, kind), plan.stranded());
            assertEquals(UnrecoverableUpdate.refusalFor(ofKind(pending, kind), PENDING_FILE).get(), plan.refusal());
            assertTrue(plan.refusal().contains("Replace this modl with modl 3.0.1"), plan.refusal());
            assertTrue(plan.refusal().contains("move " + PENDING_FILE + " away, and start modl 3.0.0"), plan.refusal());
        }
    }

    @Test
    void anUpdateWithAttemptsLeftIsTriedAgainEvenWithoutABackup() {
        UpdateTransaction once = staged(V300, V301).nextAttempt().migrating(true);

        StartPlan plan = jar(V300, state(once));

        assertEquals(Target.PENDING, plan.target());
        assertEquals(2, plan.pendingToWrite().attempts());
        assertNull(plan.stranded());
    }

    @Test
    void pendingTargetCountsTheAttemptAndIsSupervised() {
        StartPlan plan = jar(V300, state(staged(V300, V301)));

        assertEquals(Target.PENDING, plan.target());
        assertEquals(TO_ARTIFACT, plan.artifact());
        assertEquals(1, plan.pendingToWrite().attempts());
        assertTrue(plan.supervisedWithDeadline());
    }

    @Test
    void committedArtifactMustBeNewer() {
        CommittedUpdate committed = new CommittedUpdate("t", TransactionKind.JAR, V301, TO_ARTIFACT, NOW);
        assertEquals(Target.COMMITTED, jar(V300, new UpdateState(null, committed, false)).target());
        assertEquals(Target.BASE, jar(V301, new UpdateState(null, committed, false)).target());

        CommittedUpdate otherLine = new CommittedUpdate("t", TransactionKind.EMBEDDED, V310, "versions/3.1.0/modl-embedded-3.1.0.zip",
            NOW);
        assertEquals(Target.BASE, StartPlanner.plan(V300, TransactionKind.EMBEDDED, new UpdateState(null, otherLine, false),
            PENDING_FILE).target());
    }

    @Test
    void withoutTheCommittedRecordTheStartedVersionRuns() {
        CommittedUpdate committed = new CommittedUpdate("t", TransactionKind.JAR, V302, "versions/3.0.2/modl-server-3.0.2.jar", NOW);
        UpdateState installed = new UpdateState(null, committed, false);
        UpdateState movedAway = new UpdateState(null, null, false);

        assertEquals(V302, jar(V301, installed).version());
        assertEquals(V302, StartPlanner.forCommand(V301, TransactionKind.JAR, installed).version());
        for (StartPlan plan : new StartPlan[] {jar(V301, movedAway), StartPlanner.forCommand(V301, TransactionKind.JAR, movedAway)}) {
            assertEquals(Target.BASE, plan.target());
            assertEquals(V301, plan.version());
        }
    }

    @Test
    void onlyACommittedVersionAndARollbackTargetCountAsInstalled() {
        CommittedUpdate committed = new CommittedUpdate("t", TransactionKind.JAR, V301, TO_ARTIFACT, NOW);

        assertTrue(jar(V300, new UpdateState(null, committed, false)).runsInstalledVersion());
        assertTrue(jar(V300, state(staged(V300, V301).rollingBack())).runsInstalledVersion());
        assertFalse(jar(V300, state(staged(V300, V301))).runsInstalledVersion());
        assertFalse(jar(V300, new UpdateState(null, null, false)).runsInstalledVersion());
        assertFalse(jar(V300, state(staged(V301, V302).rollingBack())).runsInstalledVersion());
    }

    @Test
    void aManualOrUnknownKindIsLeftToTheGuard() {
        UpdateTransaction manual = UpdateTransaction.builder("t", TransactionKind.MANUAL, V300, V301, NOW).build();
        StartPlan plan = jar(V300, state(manual));

        assertEquals(Target.BASE, plan.target());
        assertFalse(plan.deletePending());
    }

    @Test
    void aCommandNeverRunsInAnUncommittedUpdateAndWritesNothing() {
        UpdateTransaction staged = staged(V300, V301);
        for (UpdateTransaction pending : new UpdateTransaction[] {staged, staged.backingUp(), staged.migrating(true), staged.starting(),
            staged.rollingBack()}) {
            StartPlan plan = StartPlanner.forCommand(V300, TransactionKind.JAR, state(pending));

            assertEquals(Target.BASE, plan.target());
            assertNull(plan.pendingToWrite());
            assertFalse(plan.deletePending());
        }
    }

    @Test
    void aCommandRunsTheCommittedVersionWhileTheNextUpdateIsPending() {
        CommittedUpdate committed = new CommittedUpdate("earlier", TransactionKind.JAR, V301, TO_ARTIFACT, NOW);
        UpdateTransaction next = UpdateTransaction.builder("t", TransactionKind.JAR, V301, V302, NOW).build().migrating(true);

        StartPlan plan = StartPlanner.forCommand(V300, TransactionKind.JAR, new UpdateState(next, committed, false));

        assertEquals(Target.COMMITTED, plan.target());
        assertEquals(TO_ARTIFACT, plan.artifact());
        assertNull(plan.pendingToWrite());
    }

    @Test
    void aTimedOutAttemptRollsBackOnTheNextStart() {
        UpdateTransaction attempt = staged(V300, V301).nextAttempt().migrating(true, "pre-update-1.zip", HASH);

        StartPlan plan = jar(V300, state(attempt.timedOut(NOW, "no progress for 15 minutes")));

        assertEquals(Target.ROLLBACK, plan.target());
        assertEquals(UpdateDirection.ROLLBACK, plan.pendingToWrite().direction());
        assertEquals("no progress for 15 minutes", plan.pendingToWrite().failure());
    }

    @Test
    void aTimedOutAttemptThatCannotRollBackIsNotTriedAgain() {
        UpdateTransaction attempt = staged(V300, V301).nextAttempt().migrating(true).timedOut(NOW, "stalled");

        StartPlan plan = jar(V300, state(attempt));

        assertEquals(Target.REFUSED, plan.target());
        assertEquals(attempt, plan.stranded());
    }

    private static StartPlan jar(ReleaseVersion base, UpdateState state) {
        return StartPlanner.plan(base, TransactionKind.JAR, state, PENDING_FILE);
    }

    private static UpdateTransaction staged(ReleaseVersion from, ReleaseVersion to) {
        return UpdateTransaction.builder("t", TransactionKind.JAR, from, to, NOW)
            .toArtifact("versions/" + to + "/modl-server-" + to + ".jar").build();
    }

    private static UpdateTransaction ofKind(UpdateTransaction jar, TransactionKind kind) {
        if (kind == TransactionKind.JAR) {
            return jar;
        }
        UpdateTransaction embedded = UpdateTransaction.builder(jar.id(), kind, jar.from(), jar.to(), NOW)
            .toArtifact("versions/" + jar.to() + "/modl-embedded-" + jar.to() + ".zip").build().migrating(true).starting();
        return exhausted(embedded);
    }

    private static UpdateTransaction exhausted(UpdateTransaction pending) {
        UpdateTransaction attempted = pending;
        while (!attempted.exhausted()) {
            attempted = attempted.nextAttempt();
        }
        return attempted;
    }

    private static UpdateState state(UpdateTransaction pending) {
        return new UpdateState(pending, null, false);
    }
}
