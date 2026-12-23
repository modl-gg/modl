package gg.modl.minecraft.core.voice.capture;

import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class VoiceClipOutcome {
    VoiceCaptureOutcome outcome;
    @Nullable String clipId;

    public static VoiceClipOutcome captured(String clipId) {
        return new VoiceClipOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED, clipId);
    }

    public static VoiceClipOutcome refused(VoiceCaptureOutcome outcome) {
        if (outcome == VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED) {
            throw new IllegalArgumentException("A captured outcome names its clip");
        }
        return new VoiceClipOutcome(outcome, null);
    }

    public static VoiceClipOutcome of(VoiceCaptureOutcome outcome, @Nullable String clipId) {
        return outcome == VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED && clipId != null
                ? captured(clipId)
                : refused(outcome == VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED
                        ? VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED : outcome);
    }

    public boolean isCaptured() {
        return clipId != null;
    }
}
