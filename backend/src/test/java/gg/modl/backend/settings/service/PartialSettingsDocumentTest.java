package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.replay.settings.ReplaySettings;
import gg.modl.backend.replay.settings.ReplaySettingsStore;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PartialSettingsDocumentTest {
    private static final int WINDOW_SECONDS = 90;

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aReplayDocumentWithOneFieldKeepsTheOtherDefaults() {
        kit.store(SettingsType.REPLAYS.id(), Map.of("windowSeconds", WINDOW_SECONDS));
        ReplaySettings defaults = ReplaySettings.DEFAULTS;

        ReplaySettings read = new ReplaySettingsStore(kit.documents(), kit.unitOfWork()).versioned().data();

        assertThat(defaults.windowSeconds()).isNotEqualTo(WINDOW_SECONDS);
        assertThat(read).isEqualTo(new ReplaySettings(defaults.enabled(), defaults.recordEveryPlayer(), defaults.recordOnAnticheatFlag(),
            defaults.anticheatIntegration(), WINDOW_SECONDS, defaults.radiusBlocks(), defaults.memoryBudgetMb(), defaults.anticheatName(),
            null));
    }

    @Test
    void aVoiceDocumentWithOneFieldKeepsTheOtherDefaultsAndTurnsNoEvidenceOn() {
        kit.store(SettingsType.VOICE_CHAT.id(), Map.of("windowSeconds", WINDOW_SECONDS));
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;

        VoiceChatSettings read = new VoiceChatSettingsStore(kit.documents(), kit.unitOfWork()).versioned().data();

        assertThat(defaults.windowSeconds()).isNotEqualTo(WINDOW_SECONDS);
        assertThat(read).isEqualTo(new VoiceChatSettings(defaults.voiceMutes(), false, defaults.bufferEveryone(), WINDOW_SECONDS,
            defaults.contextSpeakers(), defaults.maxContextSpeakers(), defaults.memoryShareMb(), defaults.clipSeconds(),
            defaults.privacyContact(), null, null));
        assertThat(read.evidenceAcknowledged()).isFalse();
    }
}
