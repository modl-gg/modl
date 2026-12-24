package gg.modl.minecraft.core.voice;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MutedSpeakerNoticesTest {
    private final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    private final RecordingVoicePlayers players = new RecordingVoicePlayers();
    private final FixedVoiceTexts texts = new FixedVoiceTexts();
    private final AtomicLong now = new AtomicLong(10_000);
    private final MutedSpeakerNotices notices = new MutedSpeakerNotices(roster, players, texts, now::get);
    private final UUID player = UUID.randomUUID();

    @Test
    void aMutedSpeakerSeesTheNoticeAtMostOnceEveryThirtySecondsWithTheTimeLeft() {
        roster.mute(player, 70_000);

        notices.speakingWhileMuted(player);
        now.addAndGet(MutedSpeakerNotices.THROTTLE_MILLIS - 1);
        notices.speakingWhileMuted(player);
        now.addAndGet(1);
        notices.speakingWhileMuted(player);

        assertEquals(2, players.actionBars.size());
        assertEquals(60_000L, texts.remaining.get(0));
        assertEquals(70_000L - now.get(), texts.remaining.get(1));
    }

    @Test
    void aPermanentMuteShowsNoTimeLeftAndForgettingAPlayerResetsTheThrottle() {
        roster.mute(player, VoiceMuteRoster.PERMANENT);

        notices.speakingWhileMuted(player);
        notices.forget(player);
        notices.speakingWhileMuted(player);

        assertEquals(2, players.actionBars.size());
        assertEquals(Long.MAX_VALUE, texts.remaining.get(0));
    }

    @Test
    void theNoticeIsSentThroughThePlayersSchedulerNeverInline() {
        players.runImmediately = false;
        roster.mute(player, VoiceMuteRoster.PERMANENT);

        notices.speakingWhileMuted(player);
        assertEquals(0, players.actionBars.size());

        players.runScheduled();
        assertEquals(1, players.actionBars.size());
    }
}
