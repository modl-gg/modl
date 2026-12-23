package gg.modl.minecraft.core.voice;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceExemptionsTest {
    private final RecordingVoicePlayers players = new RecordingVoicePlayers();
    private final VoiceExemptions exemptions = new VoiceExemptions(players);
    private final UUID player = UUID.randomUUID();

    @Test
    void thePermissionNodeExemptsAPlayerUntilItIsTakenAway() {
        players.granted.add(player + " " + VoiceExemptions.NODE);
        exemptions.refresh(player);
        assertTrue(exemptions.isExempt(player));

        players.granted.clear();
        exemptions.refresh(player);
        assertFalse(exemptions.isExempt(player));
    }

    @Test
    void theBackendFlagExemptsAPlayerAndAReplacedListLiftsTheOthers() {
        UUID other = UUID.randomUUID();
        exemptions.flagged(other, true);

        exemptions.replaceFlags(Collections.singletonList(player));

        assertTrue(exemptions.isExempt(player));
        assertFalse(exemptions.isExempt(other));
    }

    @Test
    void leavingForgetsBothKindsOfExemption() {
        players.granted.add(player + " " + VoiceExemptions.NODE);
        exemptions.refresh(player);
        exemptions.flagged(player, true);

        exemptions.playerLeft(player);

        assertFalse(exemptions.isExempt(player));
    }
}
