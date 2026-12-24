package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record SpokenLine(@Nullable String clipId, String speakerUuid, String lineKey, long startMs, long endMs, VoiceSegmentTrust trust) {
    public boolean kept() {
        return clipId != null;
    }

    public String keptClipId() {
        return Objects.requireNonNull(clipId, "The clip of this spoken line was not kept");
    }
}
