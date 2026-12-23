package gg.modl.minecraft.core.evidence;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class EvidenceCapture {
    public static final int MAX_VOICE_CLIPS = 4;
    public static final EvidenceCapture NONE = new EvidenceCapture(null, Collections.<String>emptyList());

    @Nullable String replayUrl;
    List<String> voiceClipIds;

    public EvidenceCapture(@Nullable String replayUrl, List<String> voiceClipIds) {
        this.replayUrl = replayUrl;
        this.voiceClipIds = Collections.unmodifiableList(new ArrayList<>(voiceClipIds));
    }
}
