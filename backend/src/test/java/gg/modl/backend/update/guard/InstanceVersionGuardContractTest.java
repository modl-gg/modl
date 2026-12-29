package gg.modl.backend.update.guard;

import static gg.modl.backend.database.jooq.Tables.INSTANCE_STATE;
import static gg.modl.backend.database.jooq.Tables.SETTINGS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.database.expiry.ExpiringRowsConfiguration;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.database.backup.BackupConfiguration;
import gg.modl.backend.database.backup.UpgradeBackups;
import gg.modl.backend.database.sql.DataSourceConfiguration;
import gg.modl.backend.database.sql.DatabaseMigration;
import gg.modl.backend.database.sql.FlywayConfiguration;
import gg.modl.backend.database.sql.JooqConfiguration;
import gg.modl.backend.database.sql.MaintenanceConfiguration;
import gg.modl.backend.database.sql.SqlDatabaseProperties;
import gg.modl.backend.database.sql.UnitOfWorkConfiguration;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.infrastructure.startup.AttemptProgress;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.commit.UpdateGate;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.RunningArtifact;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateTransaction;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import org.jooq.DSLContext;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class InstanceVersionGuardContractTest {
    private static final String OLD = "3.0.0";
    private static final String NEW = "3.0.1";
    private static final String STALLED = "The built-in panel made no progress.";

    @TempDir
    Path root;

    private final MutableClock clock = new MutableClock(SqlTestDatabase.START);
    private final List<Long> reported = new CopyOnWriteArrayList<>();
    private SqlDatabaseProperties database;
    private DataDirectoryProperties directory;
    private volatile boolean stallDuringMigration;

    @SqlContractTest
    void aFailedUpgradeIsUndoneByTheOldVersionWithTheDataFromBeforeIt(DialectTarget target) throws Exception {
        prepare(target);
        try (AnnotationConfigApplicationContext old = boot(OLD)) {
            assertThat(old.getBean(UpdateGate.class).closed()).isFalse();
            writeSetting(old, "kept");
        }
        try (AnnotationConfigApplicationContext upgraded = boot(NEW)) {
            assertThat(upgraded.getBean(UpdateGate.class).closed()).isTrue();
            assertThat(lastRunVersion(upgraded)).isEqualTo(NEW);
            writeSetting(upgraded, "written-by-the-failed-version");
        }
        UpdateTransaction unfinished = files().readPending();
        assertThat(unfinished.phase()).isEqualTo(UpdatePhase.STARTING);
        assertThat(unfinished.backup()).startsWith(UpgradeBackups.PREFIX);
        assertThat(directory.backups().resolve(unfinished.backup())).isRegularFile();

        try (AnnotationConfigApplicationContext rolledBack = boot(OLD)) {
            assertThat(rolledBack.getBean(UpdateGate.class).closed()).isFalse();
            assertThat(lastRunVersion(rolledBack)).isEqualTo(OLD);
            assertThat(settings(rolledBack)).containsExactly("kept");
        }
        assertThat(files().readPending()).isNull();
        assertThat(files().readLastFailure().restored()).isTrue();
    }

    @SqlContractTest
    void aRestartOfTheNewVersionResumesWithoutASecondBackup(DialectTarget target) throws Exception {
        prepare(target);
        boot(OLD).close();
        boot(NEW).close();
        String backup = files().readPending().backup();

        try (AnnotationConfigApplicationContext resumed = boot(NEW)) {
            assertThat(resumed.getBean(UpdateGate.class).closed()).isTrue();
        }

        assertThat(files().readPending().backup()).isEqualTo(backup);
        try (Stream<Path> archives = Files.list(directory.backups())) {
            assertThat(archives.filter(file -> file.getFileName().toString().startsWith(UpgradeBackups.PREFIX))).hasSize(1);
        }
    }

    @SqlContractTest
    void everyLongStepReportsProgressAndRecordsAHeartbeatOfTheAttempt(DialectTarget target) throws Exception {
        prepare(target);
        boot(OLD).close();
        reported.clear();

        boot(NEW).close();

        assertThat(reported).as("backup, migration, and the rest of the start").hasSizeGreaterThanOrEqualTo(3);
        UpdateTransaction unfinished = files().readPending();
        assertThat(unfinished.heartbeat()).isNotNull();
        assertThat(unfinished.heartbeat().budgetSeconds()).isEqualTo(InstanceVersionGuard.REST_OF_START.toSeconds());
    }

    @SqlContractTest
    void aRestoreKeepsReportingProgressToTheHost(DialectTarget target) throws Exception {
        prepare(target);
        boot(OLD).close();
        boot(NEW).close();
        UpdateTransaction started = files().readPending();
        files().writePending(UpdateTransaction.builder(started.id(), started.kind(), started.from(), started.to(), started.createdAt())
            .databaseId(started.databaseId())
            .build()
            .backingUp()
            .migrating(true, started.backup(), started.backupSha256()));
        reported.clear();

        boot(NEW).close();

        assertThat(reported).as("the restore and the migration after it").hasSizeGreaterThanOrEqualTo(2);
        reported.clear();

        boot(OLD).close();

        assertThat(reported).isNotEmpty();
        assertThat(files().readLastFailure().restored()).isTrue();
    }

    @SqlContractTest
    void aStallRecordedByTheHostDuringTheMigrationSurvivesTheStartingWrite(DialectTarget target) throws Exception {
        prepare(target);
        boot(OLD).close();
        stallDuringMigration = true;

        boot(NEW).close();

        UpdateTransaction unfinished = files().readPending();
        assertThat(unfinished.phase()).isEqualTo(UpdatePhase.STARTING);
        assertThat(unfinished.exhausted()).isTrue();
        assertThat(unfinished.failure()).isEqualTo(STALLED);
    }

    @SqlContractTest
    void aFailedBackupLeavesTheDataAndTheVersionUntouched(DialectTarget target) throws Exception {
        prepare(target);
        try (AnnotationConfigApplicationContext old = boot(OLD)) {
            writeSetting(old, "kept");
        }
        Files.createDirectories(directory.backups().getParent());
        Files.writeString(directory.backups(), "a file where the folder should be");

        assertThatThrownBy(() -> boot(NEW).close()).hasStackTraceContaining("Nothing was changed");

        assertThat(files().readPending()).isNull();
        try (AnnotationConfigApplicationContext old = boot(OLD)) {
            assertThat(lastRunVersion(old)).isEqualTo(OLD);
            assertThat(settings(old)).containsExactly("kept");
        }
    }

    @SqlContractTest
    void anOlderVersionIsRefusedOnceTheUpdateCommitted(DialectTarget target) throws Exception {
        prepare(target);
        boot(OLD).close();
        boot(NEW).close();
        files().deletePending();

        assertThatThrownBy(() -> boot(OLD).close()).hasStackTraceContaining("which is newer than this modl");
    }

    @SqlContractTest
    void aDamagedBackupFailsClosed(DialectTarget target) throws Exception {
        prepare(target);
        boot(OLD).close();
        boot(NEW).close();
        Files.writeString(directory.backups().resolve(files().readPending().backup()), "damaged");

        assertThatThrownBy(() -> boot(OLD).close()).hasStackTraceContaining("missing or damaged");
        assertThat(files().readPending()).isNotNull();
    }

    private void prepare(DialectTarget target) {
        database = TestDialects.freshDatabase(target);
        directory = new DataDirectoryProperties(root.resolve("data").toString());
    }

    private UpdateFiles files() {
        return new UpdateFiles(directory.root());
    }

    private AnnotationConfigApplicationContext boot(String version) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(SqlDatabaseProperties.class, () -> database);
        context.registerBean(DataDirectoryProperties.class, () -> directory);
        context.registerBean(OperatorNotice.class, OperatorNotice::new);
        context.registerBean(Clock.class, () -> clock);
        context.registerBean(WriteAttemptHook.class, () -> WriteAttemptHook.NONE);
        context.registerBean(UpdateFiles.class, this::files);
        context.registerBean(ReleaseBuild.class, () -> ReleaseBuild.of(ReleaseVersion.parse(version), ReleaseVersion.parse(OLD)));
        context.registerBean(UpdateProperties.class, UpdateProperties::defaults);
        context.registerBean(DeploymentProfile.class, DeploymentProfile.Unmanaged::new);
        context.registerBean(RunningArtifact.class, () -> new RunningArtifact(null));
        context.registerBean(AttemptProgress.class, () -> new RecordedAttemptProgress(files(), this::report, clock));
        context.registerBean(BulkWorkPause.class, () -> BulkWorkPause.NEVER);
        context.register(DataSourceConfiguration.class, FlywayConfiguration.class, JooqConfiguration.class,
            UnitOfWorkConfiguration.class, ExpiringRowsConfiguration.class, ScheduledDatabaseJobs.class, MaintenanceConfiguration.class,
            BackupConfiguration.class, UpgradeBackups.class, UpgradeRecovery.class, UpdateGate.class, StartupDeadline.class, UpdateOutcomes.class,
            InstanceVersionGuard.class);
        try {
            context.refresh();
            context.getBean(DatabaseMigration.class);
            return context;
        } catch (RuntimeException e) {
            context.close();
            throw e;
        }
    }

    private void report(long budgetSeconds) {
        reported.add(budgetSeconds);
        if (!stallDuringMigration) {
            return;
        }
        try {
            UpdateTransaction pending = files().readPending();
            if (pending != null && pending.phase() == UpdatePhase.MIGRATING) {
                files().updatePending(pending.id(), current -> current.timedOut(clock.instant(), STALLED));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void writeSetting(AnnotationConfigApplicationContext context, String type) {
        context.getBean(UnitOfWork.class).write(() -> {
            context.getBean(DSLContext.class).insertInto(SETTINGS)
                .set(SETTINGS.TYPE, type)
                .set(SETTINGS.DATA_JSON, "{}")
                .set(SETTINGS.VERSION, 1L)
                .set(SETTINGS.UPDATED_AT, SqlTestDatabase.START)
                .execute();
        });
    }

    private static List<String> settings(AnnotationConfigApplicationContext context) {
        return context.getBean(DSLContext.class).select(SETTINGS.TYPE).from(SETTINGS).fetch(SETTINGS.TYPE);
    }

    private static String lastRunVersion(AnnotationConfigApplicationContext context) {
        return context.getBean(DSLContext.class).select(INSTANCE_STATE.LAST_RUN_VERSION).from(INSTANCE_STATE)
            .fetchSingle(INSTANCE_STATE.LAST_RUN_VERSION);
    }
}
