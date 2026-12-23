package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.voice.recording.VoicePacketFlags;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VoicePacketFlagsParityTest {
    @Test
    void theTapFlagsAreTheRecorderFlags() {
        assertEquals(VoicePacketFlags.NONE, VoiceEvidenceTap.PLAIN);
        assertEquals(VoicePacketFlags.WHISPER, VoiceEvidenceTap.WHISPER);
        assertEquals(VoicePacketFlags.ENCRYPTED, VoiceEvidenceTap.ENCRYPTED);
        assertEquals(VoicePacketFlags.STEREO, VoiceEvidenceTap.STEREO);
    }
}
