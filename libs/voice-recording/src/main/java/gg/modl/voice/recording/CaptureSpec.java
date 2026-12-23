package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoicePlugin;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

@Value
@Builder
public class CaptureSpec {
    @NonNull UUID target;
    @NonNull CaptureView view;
    @Nullable UUID reporter;
    int seconds;
    long untilMs;
    @NonNull VoiceCaptureReason reason;
    @NonNull String serverName;
    @NonNull String mcVersion;
    @NonNull VoicePlugin voicePlugin;
    int maxContextSpeakers;

    long fromMs() {
        return untilMs - seconds * 1000L;
    }
}
