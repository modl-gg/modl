package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.voice.VoiceLogs.DisruptiveMicrophone;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.voice.service.PlayerPlacements;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.backend.voice.service.VoicePlayerNames;
import gg.modl.proto.modl.v1.VoiceLogEntry;
import gg.modl.proto.modl.v1.VoiceLogKind;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MicrophoneActivityTest {
    private static final MinecraftCredential MEMBER = new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "key-lobby", "lobby");
    private static final String ELSEWHERE = "00000000-0000-4000-8000-000000000002";
    private static final String EXEMPT = "00000000-0000-4000-8000-000000000003";
    private static final String UNKNOWN = "00000000-0000-4000-8000-000000000004";

    private final MutableClock clock = new MutableClock(LiveVoiceFixtures.NOW);
    private final LiveModerationSettingsStore settings = mock(LiveModerationSettingsStore.class);
    private final PlayerPlacements placements = mock(PlayerPlacements.class);
    private final VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
    private final VoicePlayerNames names = mock(VoicePlayerNames.class);
    private final VoiceLogs logs = mock(VoiceLogs.class);
    private final LiveStats stats = new LiveStats(clock);
    private final MicrophoneActivity activity = new MicrophoneActivity(settings, placements, exemptions, names, logs, stats, clock);

    @BeforeEach
    void setUp() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.MEASURE));
        when(placements.placedOn(anyString(), eq("lobby"))).thenAnswer(call -> !ELSEWHERE.equals(call.getArgument(0)));
        when(exemptions.exemptAmong(anyCollection())).thenReturn(Set.of(EXEMPT));
        when(names.namesOf(anyCollection())).thenReturn(Map.of(SPEAKER, "Steve", EXEMPT, "Child"));
    }

    @Test
    void onlyPlacedKnownAndNonExemptPlayersAreLoggedAndCounted() {
        activity.record(MEMBER, List.of(entry(SPEAKER), entry(ELSEWHERE), entry(EXEMPT), entry(UNKNOWN)));

        verify(logs).disruptive(List.of(new DisruptiveMicrophone(SPEAKER, "Steve", "lobby", LiveVoiceFixtures.NOW.minusSeconds(70),
            LiveVoiceFixtures.NOW.minusSeconds(10))));
        assertThat(stats.lastHour(LiveStats.Counter.DISRUPTIVE_MICROPHONES)).isEqualTo(1);
    }

    @Test
    void activityIsRefusedWhileLiveVoiceIsOff() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.OFF));

        assertThatThrownBy(() -> activity.record(MEMBER, List.of(entry(SPEAKER))))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                failure -> assertThat(failure.getMachineCode()).isEqualTo(LiveModerationFailures.LIVE_VOICE_OFF));
        verifyNoInteractions(logs);
    }

    private static VoiceLogEntry entry(String uuid) {
        return VoiceLogEntry.newBuilder().setUuid(uuid).setServer("forged").setKind(VoiceLogKind.VOICE_LOG_KIND_DISRUPTIVE)
            .setStartedAt(LiveVoiceFixtures.NOW.minusSeconds(70).toEpochMilli()).setContinuousMs(60_000).setBytesPerSecond(4_000).build();
    }
}
