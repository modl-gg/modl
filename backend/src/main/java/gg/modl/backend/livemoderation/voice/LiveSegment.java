package gg.modl.backend.livemoderation.voice;

import com.google.protobuf.ByteString;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.voice.format.OpusTrackInfo;
import gg.modl.voice.format.TimeSpan;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record LiveSegment(
    String speakerUuid,
    String serverName,
    Instant startedAt,
    int durationMs,
    OpusTrackInfo track,
    ByteString oggOpus,
    List<TimeSpan> spans,
    VoicePlugin plugin,
    String minecraftVersion,
    @Nullable String uploaderKeyId,
    ServerKeyScope uploaderScope,
    Instant receivedAt
) {
    public LiveSegment {
        spans = List.copyOf(spans);
    }

    public long speechMs() {
        return SpeechSpans.totalMs(spans);
    }

    public Instant endedAt() {
        return startedAt.plusMillis(durationMs);
    }
}
