package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.network.NetworkWatchLists;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class LiveWatchListJobTest {
    private final LiveModerationSettingsStore settings = mock(LiveModerationSettingsStore.class);
    private final LiveVoiceCoverage coverage = mock(LiveVoiceCoverage.class);
    private final WatchedSpeakers speakers = mock(WatchedSpeakers.class);
    private final NetworkWatchLists network = mock(NetworkWatchLists.class);
    private final LiveWatchListJob job = new LiveWatchListJob(settings, coverage, speakers, network, mock(ScheduledDatabaseJobs.class));

    @Test
    void theServersLearnWhoIsWatchedAndWhetherEveryoneIsHeard() {
        LiveModerationSettings observe = LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE);
        when(settings.current()).thenReturn(observe);
        when(speakers.refresh(observe)).thenReturn(List.of(SPEAKER));
        when(coverage.refresh(observe)).thenReturn(LiveVoiceScope.WATCHED, LiveVoiceScope.EVERYONE);

        job.refresh();
        job.refresh();

        InOrder order = inOrder(network);
        order.verify(network).publish(List.of(SPEAKER), false);
        order.verify(network).publish(List.of(SPEAKER), true);
    }
}
