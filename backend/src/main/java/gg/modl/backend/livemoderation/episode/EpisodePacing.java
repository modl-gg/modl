package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import java.time.Duration;
import java.util.Collections;
import java.util.Set;
import java.util.function.Function;

public record EpisodePacing(Duration cooldown, Function<String, Set<LiveAlertKind>> owedAlerts) {
    public static EpisodePacing of(LiveModerationSettings settings, LiveAlerts alerts) {
        return new EpisodePacing(Duration.ofSeconds(settings.escalation().limits().playerCooldownSeconds()),
            playerId -> alerts.owed(settings.outcomes().alerts(), playerId));
    }

    boolean owesAlert(String playerId, Set<LiveAlertKind> kinds) {
        return !kinds.isEmpty() && !Collections.disjoint(kinds, owedAlerts.apply(playerId));
    }
}
