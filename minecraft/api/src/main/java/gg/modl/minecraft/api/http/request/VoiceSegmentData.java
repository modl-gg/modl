package gg.modl.minecraft.api.http.request;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;

@Value
@Builder
public class VoiceSegmentData {
    @NonNull UUID speaker;
    @NonNull String serverName;
    long startedAtMs;
    int durationMs;
    @NonNull ByteBuffer oggOpus;
    @NonNull List<SpeechSpan> spans;
    @NonNull String voicePluginKind;
    @NonNull String voicePluginVersion;
    @NonNull String minecraftVersion;

    @Value
    public static class SpeechSpan {
        int startMs;
        int endMs;
    }
}
