package gg.modl.backend.player.data.punishment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PunishmentOptionChangeTest {
    @ParameterizedTest
    @EnumSource(PunishmentToggleOption.class)
    void everyToggleRoundTripsThroughItsModificationType(PunishmentToggleOption option) {
        for (boolean enabled : new boolean[] {true, false}) {
            PunishmentOptionChange change = new PunishmentOptionChange(option, enabled);

            assertThat(change.modificationType().optionChange()).isEqualTo(change);
        }
    }

    @ParameterizedTest
    @EnumSource(PunishmentToggleOption.class)
    void onlyTheVoiceToggleChangesMuteChannels(PunishmentToggleOption option) {
        assertThat(new PunishmentOptionChange(option, true).changesMuteChannels())
            .isEqualTo(option == PunishmentToggleOption.VOICE);
    }
}
