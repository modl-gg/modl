package gg.modl.backend.update.guard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.update.state.Heartbeat;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StartupDeadlineTest {
    private static final Instant START = Instant.parse("2026-12-13T10:00:00Z");
    private static final UpdateTransaction UPDATE = UpdateTransaction.builder("t", TransactionKind.MANUAL, ReleaseVersion.parse("3.0.0"),
        ReleaseVersion.parse("3.0.1"), START).build().starting();

    private static final DeploymentProfile SUPERVISED = new DeploymentProfile.SupervisedJar(LauncherProtocol.parse("version=3.0.0"));
    private static final int TWO_TICKS_MILLIS = 2_200;

    @TempDir
    Path data;

    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final MutableClock clock = new MutableClock(START);

    @Test
    void anUnsupervisedStartPastTheLimitIsReportedOnceAndKeepsRunning() throws Exception {
        StartupDeadline deadline = deadline(new DeploymentProfile.Docker());
        deadline.begin();

        clock.set(START.plus(Duration.ofMinutes(14)));
        assertThat(deadline.reportIfLate(UPDATE)).isFalse();
        clock.set(START.plus(Duration.ofMinutes(16)));
        assertThat(deadline.reportIfLate(UPDATE)).isTrue();
        clock.set(START.plus(Duration.ofMinutes(30)));
        assertThat(deadline.reportIfLate(UPDATE)).isFalse();

        verify(notice, times(1)).publish(anyString(), any(Object[].class));
    }

    @Test
    void aRecentHeartbeatOfThisAttemptExtendsTheDeadline() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        StartupDeadline deadline = new StartupDeadline(notice, new DeploymentProfile.Unmanaged(), files, clock);
        deadline.begin();
        clock.set(START.plus(Duration.ofMinutes(40)));
        files.writePending(UPDATE.withHeartbeat(Heartbeat.at(clock.instant(), 1800)));

        clock.set(START.plus(Duration.ofMinutes(69)));

        assertThat(deadline.reportIfLate(UPDATE)).isFalse();
        clock.set(START.plus(Duration.ofMinutes(71)));
        assertThat(deadline.reportIfLate(UPDATE)).isTrue();
    }

    @Test
    void aSupervisedStartLeavesTheDeadlineOfAnInstalledUpdateToItsSupervisor() {
        StartupDeadline launched = deadline(SUPERVISED);

        launched.begin();
        clock.set(START.plus(Duration.ofMinutes(16)));
        launched.enforce(UpdateTransaction.builder("t", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.1"),
            START).build().starting());

        verify(notice, after(TWO_TICKS_MILLIS).never()).publish(anyString(), any(Object[].class));
        launched.cancel();
    }

    @Test
    void aJarReplacedByHandIsReportedAlthoughItsStartIsSupervised() {
        StartupDeadline launched = deadline(SUPERVISED);

        launched.begin();
        clock.set(START.plus(Duration.ofMinutes(16)));
        launched.enforce(UPDATE);

        verify(notice, timeout(10_000).times(1)).publish(anyString(), any(Object[].class));
        launched.cancel();
    }

    private StartupDeadline deadline(DeploymentProfile profile) {
        return new StartupDeadline(notice, profile, new UpdateFiles(data), clock);
    }

    static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
