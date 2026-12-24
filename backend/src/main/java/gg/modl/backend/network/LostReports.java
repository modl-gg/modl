package gg.modl.backend.network;

import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class LostReports {
    private final Clock clock;
    private final Set<NetworkReport> lost = EnumSet.noneOf(NetworkReport.class);
    private boolean hostedPlayersIncomplete;
    private @Nullable Instant askedAt;

    LostReports(Clock clock) {
        this.clock = clock;
    }

    synchronized void add(NetworkReport report) {
        lost.add(report);
        if (report == NetworkReport.HOSTED_PLAYERS) {
            hostedPlayersIncomplete = true;
        }
    }

    synchronized void hostedPlayersUnreadable() {
        hostedPlayersIncomplete = true;
    }

    synchronized HostedPlayersEvent withoutFalseCompletion(HostedPlayersEvent event) {
        if (event.getReplace()) {
            hostedPlayersIncomplete = false;
            lost.remove(NetworkReport.HOSTED_PLAYERS);
        }
        return hostedPlayersIncomplete && event.getSnapshotComplete()
            ? event.toBuilder().setSnapshotComplete(false).build()
            : event;
    }

    synchronized Optional<NetworkResendRequest> takeDue() {
        Instant now = clock.instant();
        if (lost.isEmpty() || (askedAt != null && now.isBefore(askedAt.plus(NetworkLimits.RESEND_REQUEST_INTERVAL)))) {
            return Optional.empty();
        }
        NetworkResendRequest request = NetworkResendRequest.newBuilder()
            .setHostedPlayers(lost.contains(NetworkReport.HOSTED_PLAYERS))
            .setModerationState(lost.contains(NetworkReport.MODERATION_STATE))
            .setVoiceMuteRoster(lost.contains(NetworkReport.VOICE_MUTE_ROSTER))
            .build();
        lost.clear();
        askedAt = now;
        return Optional.of(request);
    }
}
