package gg.modl.backend.update.guard;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.guard.UpgradeDecision.Action;
import gg.modl.backend.update.guard.UpgradeDecision.Proceed;
import gg.modl.backend.update.guard.UpgradeDecision.Refuse;
import gg.modl.backend.update.guard.UpgradeDecision.Resume;
import gg.modl.backend.update.guard.UpgradeDecision.RollBack;
import gg.modl.backend.update.guard.UpgradeDecision.Upgrade;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UnrecoverableUpdate;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class UpgradeDecisionTest {
    static final String DATABASE = "database-1";
    static final String OLD = "3.0.0";
    static final String NEW = "3.0.1";
    static final String NEWEST = "3.0.2";
    static final String STAGED_ARTIFACT = "versions/3.0.1/modl-server-3.0.1.jar";
    static final String BACKUP = "pre-update-1.zip";
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Path PENDING_FILE = Paths.get("data", "updates", "pending.json").toAbsolutePath();

    @Test
    void anotherDatabaseIsRefused() {
        UpdateTransaction pending = UpdateTransaction.builder("pending", TransactionKind.JAR, version(OLD), version(NEW), NOW)
            .databaseId("database-2").build().backingUp().migrating(true);

        assertThat(decide(NEW, pending, true, OLD)).isInstanceOfSatisfying(Refuse.class,
            refuse -> assertThat(refuse.message()).contains(PENDING_FILE.toString()));
    }

    @Test
    void theOldVersionRollsBackWithoutRestoringBeforeMigration() {
        for (UpdateTransaction pending : new UpdateTransaction[] {stagedManually(), staged().backingUp()}) {
            assertThat(decide(OLD, pending, true, OLD))
                .isInstanceOfSatisfying(RollBack.class, rollBack -> assertThat(rollBack.restore()).isFalse());
        }
    }

    @Test
    void aSupervisedHostThatStartsTheOldVersionBeforeTheAttemptKeepsTheStagedUpdate() {
        for (TransactionKind kind : new TransactionKind[] {TransactionKind.JAR, TransactionKind.EMBEDDED}) {
            assertThat(decide(OLD, staged(kind), true, OLD)).isInstanceOfSatisfying(Proceed.class,
                proceed -> assertThat(proceed.freshInstall()).isFalse());
        }
    }

    @Test
    void aStagedUpdateIsOnlyKeptWhileTheOldVersionCouldStartWithoutIt() {
        assertThat(decide(OLD, staged(), true, NEW)).isInstanceOf(RollBack.class);
        assertThat(decide(OLD, staged().rollingBack(), true, OLD)).isInstanceOf(RollBack.class);
        UpdateTransaction exhausted = staged();
        while (!exhausted.exhausted()) {
            exhausted = exhausted.nextAttempt();
        }
        assertThat(decide(OLD, exhausted, true, OLD)).isInstanceOf(RollBack.class);
    }

    @Test
    void theOldVersionRestoresOnceTheDatabaseMayHaveChanged() {
        for (UpdateTransaction pending : new UpdateTransaction[] {backedUp(), backedUp().starting(), backedUp().rollingBack()}) {
            assertThat(decide(OLD, pending, true, NEW))
                .isInstanceOfSatisfying(RollBack.class, rollBack -> assertThat(rollBack.restore()).isTrue());
        }
    }

    @Test
    void aBackupIsRestoredEvenWhenNoMigrationRanBecauseTheNewVersionMayHaveWrittenData() {
        UpdateTransaction started = staged().backingUp().migrating(false, BACKUP, "a".repeat(64)).starting();

        assertThat(decide(OLD, started, true, NEW))
            .isInstanceOfSatisfying(RollBack.class, rollBack -> assertThat(rollBack.restore()).isTrue());
    }

    @Test
    void theOldVersionRollsBackAWipedDatabaseInsteadOfInstallingFresh() {
        assertThat(decide(OLD, backedUp().rollingBack(), false, null))
            .isInstanceOfSatisfying(RollBack.class, rollBack -> assertThat(rollBack.restore()).isTrue());
    }

    @Test
    void theOldVersionWithoutBackupOnlyReturnsWhenTheSchemaDidNotChange() {
        assertThat(decide(OLD, staged().migrating(false).starting(), true, NEW))
            .isInstanceOfSatisfying(RollBack.class, rollBack -> assertThat(rollBack.restore()).isFalse());
        UpdateTransaction started = staged().migrating(true).starting();
        assertThat(decide(OLD, started, true, NEW)).isEqualTo(new Refuse(UnrecoverableUpdate.refusalFor(started, PENDING_FILE).orElseThrow()));
        assertThat(decide(OLD, staged().migrating(true), true, OLD)).isInstanceOf(Refuse.class);
    }

    @Test
    void aRollbackFromBeforeTheMigrationNeedsNoBackup() {
        for (UpdateTransaction pending : new UpdateTransaction[] {staged().rollingBack(), staged().backingUp().rollingBack()}) {
            assertThat(decide(OLD, pending, true, OLD))
                .isInstanceOfSatisfying(RollBack.class, rollBack -> assertThat(rollBack.restore()).isFalse());
        }
    }

    @Test
    void theNewVersionDoesNotContinueAnUpdateThatIsRollingBack() {
        assertThat(decide(NEW, backedUp().rollingBack(), true, NEW)).isInstanceOfSatisfying(Refuse.class,
            refuse -> assertThat(refuse.message()).contains("rolled back").contains(OLD));
    }

    @Test
    void theNewVersionBacksUpBeforeItMigrates() {
        for (UpdateTransaction pending : new UpdateTransaction[] {staged(), staged().backingUp()}) {
            assertThat(decide(NEW, pending, true, OLD)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
                assertThat(upgrade.backUp()).isTrue();
                assertThat(upgrade.restoreFirst()).isFalse();
            });
        }
    }

    @Test
    void theStagedArtifactKeepsItsSupervisedKindAndAnyOtherStartIsManual() {
        assertThat(decide(NEW, staged(), true, OLD, STAGED_ARTIFACT)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
            assertThat(upgrade.transaction().kind()).isEqualTo(TransactionKind.JAR);
            assertThat(upgrade.transaction().databaseId()).isEqualTo(DATABASE);
        });
        assertThat(decide(NEW, staged(), true, OLD, null)).isInstanceOfSatisfying(Upgrade.class,
            upgrade -> assertThat(upgrade.transaction().kind()).isEqualTo(TransactionKind.MANUAL));
    }

    @Test
    void theMinimumVersionAlsoAppliesToAStagedUpdate() {
        UpdateTransaction pending = UpdateTransaction.builder("pending", TransactionKind.JAR, version("2.9.0"), version(NEW), NOW).build();

        assertThat(decide(NEW, pending, true, "2.9.0")).isInstanceOf(Refuse.class);
    }

    @Test
    void anInterruptedMigrationReusesItsBackupAndNeverTakesAnother() {
        assertThat(decide(NEW, backedUp(), true, OLD)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
            assertThat(upgrade.backUp()).isFalse();
            assertThat(upgrade.restoreFirst()).isTrue();
            assertThat(upgrade.transaction().backup()).isEqualTo(BACKUP);
        });
    }

    @Test
    void anInterruptedMigrationWithoutBackupIsNotBackedUpEither() {
        assertThat(decide(NEW, staged().migrating(true), true, OLD)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
            assertThat(upgrade.backUp()).isFalse();
            assertThat(upgrade.restoreFirst()).isFalse();
        });
    }

    @Test
    void aStartThatFinishedMigratingResumes() {
        assertThat(decide(NEW, backedUp().starting(), true, NEW)).isInstanceOf(Resume.class);
    }

    @Test
    void aNewerVersionRestoresAndReplacesTheTransactionWithoutEverLookingUntouched() {
        assertThat(decide(NEWEST, backedUp().starting(), true, NEW)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
            assertThat(upgrade.restoreFirst()).isTrue();
            assertThat(upgrade.backUp()).isFalse();
            assertThat(upgrade.transaction().phase()).isEqualTo(UpdatePhase.MIGRATING);
            assertThat(upgrade.transaction().from()).isEqualTo(version(OLD));
            assertThat(upgrade.transaction().to()).isEqualTo(version(NEWEST));
            assertThat(upgrade.transaction().kind()).isEqualTo(TransactionKind.MANUAL);
            assertThat(upgrade.transaction().backup()).isEqualTo(BACKUP);
        });
    }

    @Test
    void aNewerVersionBacksUpADatabaseTheUpdateNeverTouched() {
        assertThat(decide(NEWEST, staged(), true, OLD)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
            assertThat(upgrade.restoreFirst()).isFalse();
            assertThat(upgrade.backUp()).isTrue();
        });
    }

    @Test
    void anyOtherVersionIsRefusedWithBothUsableVersions() {
        assertThat(decide("2.9.9", backedUp().starting(), true, NEW)).isInstanceOfSatisfying(Refuse.class,
            refuse -> assertThat(refuse.message()).contains(OLD, NEW));
    }

    @Test
    void aDatabaseWithoutModlTablesIsAFreshInstall() {
        assertThat(decide(NEW, null, true, NEW)).isEqualTo(new Proceed(false));
        assertThat(decide(NEW, null, false, null)).isEqualTo(new Proceed(true));
    }

    @Test
    void aManualUpgradeIsAManualTransactionWithABackup() {
        assertThat(decide(NEW, null, true, OLD)).isInstanceOfSatisfying(Upgrade.class, upgrade -> {
            assertThat(upgrade.backUp()).isTrue();
            assertThat(upgrade.transaction().kind()).isEqualTo(TransactionKind.MANUAL);
            assertThat(upgrade.transaction().databaseId()).isEqualTo(DATABASE);
        });
    }

    @Test
    void aTooOldDatabaseIsToldWhatToInstallFirst() {
        assertThat(decide(NEW, null, true, "2.9.0")).isInstanceOfSatisfying(Refuse.class,
            refuse -> assertThat(refuse.message()).contains("Install modl 3.0.0 first"));
    }

    @Test
    void aNewerVersionSupersedingAnUnfinishedUpdateStillNeedsTheMinimum() {
        for (UpdateTransaction pending : new UpdateTransaction[] {staged(), backedUp()}) {
            assertThat(decideWithMinimum("4.0.0", "3.2.0", pending)).isInstanceOfSatisfying(Refuse.class,
                refuse -> assertThat(refuse.message()).contains("Install modl 3.2.0 first").contains("last used by modl " + OLD));
            assertThat(decideWithMinimum("4.0.0", OLD, pending)).isInstanceOfSatisfying(Upgrade.class,
                upgrade -> assertThat(upgrade.transaction().from()).isEqualTo(version(OLD)));
        }
    }

    @Test
    void anUnversionedDevelopmentDatabaseSkipsTheMinimum() {
        assertThat(decide(NEW, null, true, null)).isInstanceOfSatisfying(Upgrade.class,
            upgrade -> assertThat(upgrade.transaction().from()).isEqualTo(version("0.0.0")));
    }

    @Test
    void aDowngradeNeedsTheSwitchAndAKnownSchema() {
        assertThat(decide(OLD, null, true, NEW)).isInstanceOf(Refuse.class);
        assertThat(downgrade(false)).isEqualTo(new Proceed(false));
        assertThat(downgrade(true)).isInstanceOf(Refuse.class);
    }

    @Test
    void anUnreadableRecordedVersionFailsClosed() {
        assertThat(decide(NEW, null, true, "dev")).isInstanceOf(Refuse.class);
    }

    static Action decide(String current, @Nullable UpdateTransaction pending, boolean tables, @Nullable String lastRun) {
        return decide(current, pending, tables, lastRun, STAGED_ARTIFACT);
    }

    static Action decide(String current, @Nullable UpdateTransaction pending, boolean tables, @Nullable String lastRun,
                         @Nullable String runningArtifact) {
        return UpgradeDecision.decide(new UpgradeDecision.Inputs(version(current), version(OLD), pending, PENDING_FILE, runningArtifact,
            tables, lastRun, DATABASE, false, false, "created", NOW));
    }

    private static Action decideWithMinimum(String current, String minimum, UpdateTransaction pending) {
        return UpgradeDecision.decide(new UpgradeDecision.Inputs(version(current), version(minimum), pending, PENDING_FILE, null, true,
            NEW, DATABASE, false, false, "created", NOW));
    }

    private static Action downgrade(boolean schemaAboveBinary) {
        return UpgradeDecision.decide(new UpgradeDecision.Inputs(version(OLD), version(OLD), null, PENDING_FILE, null, true, NEW,
            DATABASE, schemaAboveBinary, true, "created", NOW));
    }

    static UpdateTransaction staged() {
        return staged(TransactionKind.JAR);
    }

    static UpdateTransaction stagedManually() {
        return staged(TransactionKind.MANUAL);
    }

    static UpdateTransaction staged(TransactionKind kind) {
        return UpdateTransaction.builder("pending", kind, version(OLD), version(NEW), NOW)
            .toArtifact(STAGED_ARTIFACT)
            .databaseId(DATABASE)
            .build();
    }

    static UpdateTransaction backedUp() {
        return staged().backingUp().migrating(true, BACKUP, "a".repeat(64));
    }

    static ReleaseVersion version(String text) {
        return ReleaseVersion.parse(text);
    }
}
