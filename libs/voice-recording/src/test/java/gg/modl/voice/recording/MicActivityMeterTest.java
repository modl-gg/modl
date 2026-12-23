package gg.modl.voice.recording;

import org.junit.jupiter.api.Test;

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
        long t = 0;
        for (long at = t; at < t + 400_000; at += 20) meter.onPacket(OPEN_MIC, 120, at);
        for (long at = t; at < t + 400_000; at += 20) {
            if ((at / 5_000) % 2 == 0) meter.onPacket(TALKER, 60, at);
        }

        List<DisruptiveEpisode> first = meter.drain(t + 61_000);
        assertEquals(1, first.size());
        assertEquals(OPEN_MIC, first.get(0).getSpeaker());
        assertTrue(first.get(0).getContinuousMs() >= MicActivityMeter.CONTINUOUS_MS);
        assertEquals(6_000, first.get(0).getBytesPerSecond());
        assertTrue(meter.drain(t + 200_000).isEmpty());
        assertEquals(1, meter.drain(t + 400_000).size());
    }
}
