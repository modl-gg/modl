package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

final class VoiceClipRefusals {
    private static final List<VoiceCaptureOutcome> MOST_TELLING_FIRST = Collections.unmodifiableList(Arrays.asList(
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_UPLOAD_FAILED,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_WRITER_BUSY,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_MEMORY_BUDGET,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TOO_LARGE,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_EXEMPT,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_HEARD,
            VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED));

    private VoiceClipRefusals() {
    }

    static VoiceCaptureOutcome mostTelling(Collection<VoiceClipOutcome> outcomes) {
        if (outcomes.isEmpty()) return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED;
        for (VoiceCaptureOutcome telling : MOST_TELLING_FIRST) {
            for (VoiceClipOutcome outcome : outcomes) {
                if (outcome.getOutcome() == telling) return telling;
            }
        }
        return VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED;
    }

    static String key(VoiceCaptureOutcome outcome) {
        return "voiceclip.refused." + reason(outcome);
    }

    private static String reason(VoiceCaptureOutcome outcome) {
        switch (outcome) {
            case VOICE_CAPTURE_OUTCOME_NOT_BUFFERED:
                return "not_buffered";
            case VOICE_CAPTURE_OUTCOME_NOT_HEARD:
                return "not_heard";
            case VOICE_CAPTURE_OUTCOME_EXEMPT:
                return "exempt";
            case VOICE_CAPTURE_OUTCOME_NO_VOICE_PLUGIN:
                return "no_voice_plugin";
            case VOICE_CAPTURE_OUTCOME_MEMORY_BUDGET:
                return "memory_budget";
            case VOICE_CAPTURE_OUTCOME_WRITER_BUSY:
                return "writer_busy";
            case VOICE_CAPTURE_OUTCOME_TOO_LARGE:
                return "too_large";
            case VOICE_CAPTURE_OUTCOME_UPLOAD_FAILED:
                return "upload_failed";
            case VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED:
                return "no_server_connected";
            case VOICE_CAPTURE_OUTCOME_DISABLED:
                return "disabled";
            case VOICE_CAPTURE_OUTCOME_TIMED_OUT:
                return "timed_out";
            case VOICE_CAPTURE_OUTCOME_FAILED:
            case VOICE_CAPTURE_OUTCOME_UNSPECIFIED:
            case UNRECOGNIZED:
                return "failed";
            case VOICE_CAPTURE_OUTCOME_CAPTURED:
            default:
                throw new IllegalArgumentException("Not a refusal: " + outcome);
        }
    }
}
