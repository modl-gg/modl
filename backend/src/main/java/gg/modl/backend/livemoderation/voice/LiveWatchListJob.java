package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.network.NetworkWatchLists;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LiveWatchListJob {
    private final LiveModerationSettingsStore settings;
    private final LiveVoiceCoverage coverage;
    private final WatchedSpeakers speakers;
    private final NetworkWatchLists network;
    private final ScheduledDatabaseJobs scheduled;

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT10S")
    public void publish() {
        scheduled.run("live voice watch lists", this::refresh);
    }

    void refresh() {
        LiveModerationSettings current = settings.current();
        LiveVoiceScope scope = coverage.refresh(current);
        List<String> watched = speakers.refresh(current);
        network.publish(watched, scope == LiveVoiceScope.EVERYONE);
    }
}
