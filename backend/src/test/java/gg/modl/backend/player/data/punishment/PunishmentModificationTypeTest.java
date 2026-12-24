package gg.modl.backend.player.data.punishment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PunishmentModificationTypeTest {
    @Test
    void thePluginNamesExactlyTheseModificationTypes() {
        assertThat(Arrays.stream(PunishmentModificationType.values()).map(Enum::name))
            .containsExactlyInAnyOrder("MANUAL_PARDON", "APPEAL_ACCEPT", "APPEAL_REJECT", "APPEAL_DURATION_CHANGE", "SYSTEM_PARDON",
                "MANUAL_DURATION_CHANGE", "ROLLBACK", "SET_ALT_BLOCKING_TRUE", "SET_ALT_BLOCKING_FALSE", "SET_WIPING_TRUE",
                "SET_WIPING_FALSE", "AUTOMATED_CONFIRMED", "SET_VOICE_MUTE_TRUE", "SET_VOICE_MUTE_FALSE");
    }
}
