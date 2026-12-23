package gg.modl.voice.recording;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MicActivityMeterTest {
    private static final UUID OPEN_MIC = TestVoice.uuid(1);
    private static final UUID TALKER = TestVoice.uuid(2);

    @Test
    void continuousTransmissionIsCountedOncePerFiveMinutesAndNormalSpeechIsNot() {
        MicActivityMeter meter = new MicActivityMeter();
        List<DisruptiveEpisode> episodes = new ArrayList<>();
        for (long at = 0; at < 400_000; at += 20) {
            meter.onPacket(OPEN_MIC, 120, at);
            if ((at / 5_000) % 2 == 0) meter.onPacket(TALKER, 60, at);
            if (at % 1_000 == 0) episodes.addAll(meter.drain(at));
        }

        assertEquals(2, episodes.size());
        for (DisruptiveEpisode episode : episodes) {
            assertEquals(OPEN_MIC, episode.getSpeaker());
            assertTrue(episode.getContinuousMs() >= MicActivityMeter.CONTINUOUS_MS);
            assertTrue(Math.abs(episode.getBytesPerSecond() - 6_000) <= 5, "bytes per second " + episode.getBytesPerSecond());
        }
        assertEquals(60_000, episodes.get(0).getContinuousMs());
        assertEquals(episodes.get(0).getStartedAtMs(), episodes.get(1).getStartedAtMs());
    }

    @Test
    void aRunThatEndedIsReportedOnceAndItsSpeakerIsForgottenAfterTheInterval() {
        MicActivityMeter meter = new MicActivityMeter();
        for (long at = 0; at < 70_000; at += 20) meter.onPacket(OPEN_MIC, 120, at);

        assertEquals(1, meter.drain(71_000).size());
        assertTrue(meter.drain(372_000).isEmpty());
        assertTrue(meter.drain(673_000).isEmpty());
        assertEquals(0, meter.trackedSpeakers());
    }
}
