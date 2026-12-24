package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.voice.recording.VoiceCapture;

final class VoiceRefusals {
    private VoiceRefusals() {
    }

    static VoiceCaptureOutcome outcomeOf(VoiceCapture.Refusal refusal) {
        switch (refusal) {
            case DISABLED:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED;
            case EXEMPT:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_EXEMPT;
            case NOT_BUFFERED:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED;
            case NOT_HEARD:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_HEARD;
            case MEMORY_BUDGET:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_MEMORY_BUDGET;
            case WRITER_BUSY:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_WRITER_BUSY;
            case TOO_LARGE:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TOO_LARGE;
            case STOPPED:
            case UNREADABLE:
            case UNUPLOADABLE:
            case WRITE_FAILED:
                return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED;
        }
        throw new IllegalArgumentException("Unknown voice capture refusal " + refusal);
    }
}
