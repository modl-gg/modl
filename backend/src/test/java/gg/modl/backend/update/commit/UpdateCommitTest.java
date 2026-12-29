package gg.modl.backend.update.commit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.sql.DatabaseWorkExecutor;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.guard.StartupDeadline;
import gg.modl.backend.update.guard.UpdateOutcomes;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;

class UpdateCommitTest {
    private static final ReleaseVersion FROM = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion TO = ReleaseVersion.parse("3.0.1");

    @TempDir
    Path temp;

    private final UpdateGate gate = new UpdateGate();
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final UpdateOutcomes outcomes = mock(UpdateOutcomes.class);
    private final LogService logService = mock(LogService.class);
    private final InstanceStateRepository repository = mock(InstanceStateRepository.class);
    private final StartupDeadline deadline = mock(StartupDeadline.class);
    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, 1);

    @AfterEach
    void closeWork() {
        work.close();
    }

    @Test
    void aStartWithoutAnUpdateCommitsAtOnceAndReleasesTheStartupWork() {
        when(outcomes.takeRolledBack()).thenReturn(Optional.empty());

        commit(new UpdateFiles(temp)).commit();

        assertThat(gate.committed()).isTrue();
        verify(events).publishEvent(any(InstanceCommittedEvent.class));
    }

    @Test
    void aHeldUpdateThatCannotCommitNeverReleasesTheStartupWork() throws Exception {
        when(outcomes.takeRolledBack()).thenReturn(Optional.empty());
        UpdateFiles files = new UpdateFiles(temp);
        files.writePending(hold(files).rollingBack());

        assertThatThrownBy(() -> commit(files).commit()).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("changed while modl");

        assertThat(gate.committed()).isFalse();
        verify(events, never()).publishEvent(any(InstanceCommittedEvent.class));
    }

    @Test
    void aRollbackThatCannotBeAuditedStillReleasesTheStartupWork() {
        UpdateTransaction rolledBack = UpdateTransaction.builder("rolled", TransactionKind.MANUAL, FROM, TO, Instant.EPOCH).build()
            .rollingBack();
        when(outcomes.takeRolledBack()).thenReturn(Optional.of(new UpdateOutcomes.RolledBack(rolledBack, true)));
        doThrow(new IllegalStateException("database busy")).when(logService).recordStaffAction(any(), any(), anyString());

        commit(new UpdateFiles(temp)).commit();

        verify(logService).recordStaffAction(any(), any(), anyString());
        assertThat(gate.committed()).isTrue();
        verify(events).publishEvent(any(InstanceCommittedEvent.class));
    }

    @Test
    void anUpdateIsRecordedBeforeTheGateOpensAndTheStartupWorkIsReleased() throws Exception {
        when(outcomes.takeRolledBack()).thenReturn(Optional.empty());
        UpdateFiles files = new UpdateFiles(temp);
        hold(files);
        List<String> steps = new ArrayList<>();
        when(repository.confirmRunningVersion(any(), any())).thenAnswer(call -> {
            steps.add("confirmed, gate closed " + gate.closed());
            return true;
        });
        doAnswer(call -> {
            steps.add("deadline cancelled, gate closed " + gate.closed() + ", committed " + (files.readCommitted() != null));
            return null;
        }).when(deadline).cancel();

        commit(files).commit();

        assertThat(steps).containsExactly("confirmed, gate closed true", "deadline cancelled, gate closed true, committed true");
        assertThat(files.committedFile()).exists();
        assertThat(files.pendingFile()).doesNotExist();
        assertThat(gate.closed()).isFalse();
        assertThat(gate.committed()).isTrue();
        verify(notice).publish("Updated modl from {} to {}", FROM, TO);
        verify(events).publishEvent(any(InstanceCommittedEvent.class));
    }

    @Test
    void anUpdateWhoseDatabaseNeverConfirmsItIsNotRecorded() throws Exception {
        when(outcomes.takeRolledBack()).thenReturn(Optional.empty());
        UpdateFiles files = new UpdateFiles(temp);
        UpdateTransaction held = hold(files);

        assertThatThrownBy(() -> commit(files).commit()).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("did not accept a write");

        verify(repository, atLeastOnce()).confirmRunningVersion(any(), any());
        assertThat(files.readPending()).isEqualTo(held);
        assertThat(files.committedFile()).doesNotExist();
        assertThat(gate.closed()).isTrue();
        assertThat(gate.committed()).isFalse();
        verify(deadline, never()).cancel();
        verify(events, never()).publishEvent(any(InstanceCommittedEvent.class));
    }

    private UpdateTransaction hold(UpdateFiles files) throws IOException {
        UpdateTransaction starting = UpdateTransaction.builder("held", TransactionKind.MANUAL, FROM, TO, Instant.EPOCH).build()
            .migrating(false).starting();
        gate.hold(starting);
        files.writePending(starting);
        return starting;
    }

    private UpdateCommit commit(UpdateFiles files) {
        return new UpdateCommit(gate, files, repository, new ImmediateUnitOfWork(), deadline, outcomes, logService,
            mock(InstanceContext.class), notice, ReleaseBuild.of(TO, FROM), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), events,
            new ScheduledDatabaseJobs(work, gate, BulkWorkPause.NEVER), Duration.ofMillis(200), Duration.ofMillis(10));
    }
}
