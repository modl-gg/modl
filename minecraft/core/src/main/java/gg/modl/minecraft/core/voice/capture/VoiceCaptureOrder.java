package gg.modl.minecraft.core.voice.capture;

import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

@Value
@Builder
public class VoiceCaptureOrder {
    @NonNull UUID target;
    @NonNull String targetName;
    @NonNull VoiceCaptureReason reason;
    @NonNull VoiceCaptureView view;
    @Nullable UUID reporter;
    long untilMs;

    public static VoiceCaptureOrder report(UUID reporter, UUID target, String targetName, long nowMs) {
        return VoiceCaptureOrder.builder()
                .target(target)
                .targetName(targetName)
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT)
                .view(VoiceCaptureView.VOICE_CAPTURE_VIEW_REPORTER)
                .reporter(reporter)
                .untilMs(nowMs)
                .build();
    }

    public static VoiceCaptureOrder staff(UUID target, String targetName, boolean conversation, long nowMs) {
        return VoiceCaptureOrder.builder()
                .target(target)
                .targetName(targetName)
                .reason(VoiceCaptureReason.VOICE_CAPTURE_REASON_STAFF)
                .view(conversation ? VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION : VoiceCaptureView.VOICE_CAPTURE_VIEW_TARGET_ONLY)
                .untilMs(nowMs)
                .build();
    }
}
