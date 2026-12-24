package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LostReportsTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final LostReports lost = new LostReports(clock);

    @Test
    void nothingIsAskedForWhenNothingWasLost() {
        assertThat(lost.takeDue()).isEmpty();
    }

    @Test
    void everyLostReportIsAskedForOnceAndNoMoreOftenThanTheInterval() {
        lost.add(NetworkReport.MODERATION_STATE);
        lost.add(NetworkReport.VOICE_MUTE_ROSTER);

        assertThat(lost.takeDue()).contains(NetworkResendRequest.newBuilder()
            .setModerationState(true).setVoiceMuteRoster(true).build());
        assertThat(lost.takeDue()).isEmpty();

        lost.add(NetworkReport.HOSTED_PLAYERS);
        assertThat(lost.takeDue()).isEmpty();

        clock.advance(NetworkLimits.RESEND_REQUEST_INTERVAL);
        assertThat(lost.takeDue()).contains(NetworkResendRequest.newBuilder().setHostedPlayers(true).build());
        clock.advance(NetworkLimits.RESEND_REQUEST_INTERVAL);
        assertThat(lost.takeDue()).isEmpty();
    }

    @Test
    void aSnapshotThatLostAPartIsNotCompleteAndANewOneIs() {
        HostedPlayersEvent last = HostedPlayersEvent.newBuilder().setSnapshotComplete(true).build();
        HostedPlayersEvent whole = HostedPlayersEvent.newBuilder().setReplace(true).setSnapshotComplete(true).build();
        assertThat(lost.withoutFalseCompletion(last)).isEqualTo(last);

        lost.add(NetworkReport.HOSTED_PLAYERS);

        assertThat(lost.withoutFalseCompletion(last).getSnapshotComplete()).isFalse();
        assertThat(lost.withoutFalseCompletion(whole)).isEqualTo(whole);
        assertThat(lost.withoutFalseCompletion(last)).isEqualTo(last);
        assertThat(lost.takeDue()).isEmpty();
    }

    @Test
    void anUnreadableReportIsNotAskedForAgain() {
        lost.hostedPlayersUnreadable();

        assertThat(lost.takeDue()).isEmpty();
        assertThat(lost.withoutFalseCompletion(HostedPlayersEvent.newBuilder().setSnapshotComplete(true).build())
            .getSnapshotComplete()).isFalse();
    }
}
