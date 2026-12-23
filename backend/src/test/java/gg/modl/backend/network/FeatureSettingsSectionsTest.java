package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.ReplaySettings;
import gg.modl.proto.modl.v1.VoiceSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeatureSettingsSectionsTest {
    private static final FeatureSettingsEvent KNOWN = FeatureSettingsEvent.newBuilder()
        .setVersion(4)
        .setReplays(ReplaySettings.newBuilder().setEnabled(true))
        .setVoice(VoiceSettings.newBuilder().setVersion(2))
        .build();

    @Test
    void aVoiceChangeKeepsTheReplaySection() {
        FeatureSettingsEvent voiceOnly = FeatureSettingsEvent.newBuilder()
            .setVoice(VoiceSettings.newBuilder().setVersion(3).setProcessingActive(true)).build();

        FeatureSettingsEvent merged = FeatureSettingsSections.newest(KNOWN, voiceOnly);

        assertThat(merged.getVersion()).isEqualTo(4);
        assertThat(merged.getReplays().getEnabled()).isTrue();
        assertThat(merged.getVoice().getVersion()).isEqualTo(3);
        assertThat(merged.getVoice().getProcessingActive()).isTrue();
    }

    @Test
    void anOlderSectionNeverReplacesANewerOne() {
        FeatureSettingsEvent stale = FeatureSettingsEvent.newBuilder()
            .setVersion(3)
            .setReplays(ReplaySettings.newBuilder().setEnabled(false))
            .setVoice(VoiceSettings.newBuilder().setVersion(1).setProcessingActive(true))
            .build();

        assertThat(FeatureSettingsSections.newest(KNOWN, stale)).isEqualTo(KNOWN);
    }

    @Test
    void theComposerJoinsEveryContribution() {
        FeatureSettingsComposer composer = new FeatureSettingsComposer(List.of(
            settings -> settings.setVersion(7).setReplays(ReplaySettings.newBuilder().setEnabled(true)),
            settings -> settings.setVoice(VoiceSettings.newBuilder().setVersion(5))));

        FeatureSettingsEvent current = composer.current();

        assertThat(current.getVersion()).isEqualTo(7);
        assertThat(current.getReplays().getEnabled()).isTrue();
        assertThat(current.getVoice().getVersion()).isEqualTo(5);
    }
}
