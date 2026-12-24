package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.voice.recording.VoiceCapture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class VoiceRefusalsTest {
    @Test
    void everyRecorderRefusalHasAWireOutcome() {
        for (VoiceCapture.Refusal refusal : VoiceCapture.Refusal.values()) {
            assertNotEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED, VoiceRefusals.outcomeOf(refusal), refusal.name());
        }
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_HEARD, VoiceRefusals.outcomeOf(VoiceCapture.Refusal.NOT_HEARD));
    }
}
