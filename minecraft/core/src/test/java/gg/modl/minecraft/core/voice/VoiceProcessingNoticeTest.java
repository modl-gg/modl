package gg.modl.minecraft.core.voice;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceProcessingNoticeTest {
    private final RecordingVoicePlayers players = new RecordingVoicePlayers();
    private final VoiceProcessingNotice notice = new VoiceProcessingNotice(players, new FixedVoiceTexts());
    private final UUID player = UUID.randomUUID();

    @Test
    void nothingIsSentAndNobodyIsAdmittedWhileNothingProcessesVoice() {
        notice.connected(player);

        assertTrue(players.messages.isEmpty());
        assertFalse(notice.admitted(player));
    }

    @Test
    void aPlayerIsAdmittedOnlyOnceTheNoticeWasDispatchedToThem() {
        players.runImmediately = false;
        notice.setActive(true);

        notice.connected(player);
        assertFalse(notice.admitted(player));

        players.runScheduled();
        assertTrue(notice.admitted(player));
        assertEquals(1, players.messages.size());
    }

    @Test
    void turningProcessingOnTellsEveryoneAlreadyInVoiceOnce() {
        UUID other = UUID.randomUUID();
        notice.connected(player);
        notice.connected(other);

        notice.setActive(true);
        notice.setActive(true);
        notice.disconnected(player);
        notice.connected(player);

        assertEquals(2, players.messages.size());
        assertTrue(notice.admitted(player));
        assertTrue(notice.admitted(other));
    }

    @Test
    void leavingTheServerEndsTheSessionSoTheNextOneIsToldAgain() {
        notice.setActive(true);
        notice.connected(player);

        notice.playerLeft(player);
        assertFalse(notice.admitted(player));
        notice.connected(player);

        assertEquals(2, players.messages.size());
    }

    @Test
    void aPlayerWhoLeftBeforeTheNoticeWentOutIsNotAdmitted() {
        players.runImmediately = false;
        notice.setActive(true);
        notice.connected(player);

        notice.playerLeft(player);
        players.runScheduled();

        assertFalse(notice.admitted(player));
    }
}
