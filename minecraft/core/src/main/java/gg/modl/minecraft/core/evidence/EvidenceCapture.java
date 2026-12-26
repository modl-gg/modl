package gg.modl.minecraft.core.evidence;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class EvidenceCapture {
    public static final EvidenceCapture NONE = new EvidenceCapture(null, Collections.<String>emptyList());

    @Nullable String replayId;
    List<String> voiceClipIds;

    public EvidenceCapture(@Nullable String replayId, List<String> voiceClipIds) {
        this.replayId = replayId;
        this.voiceClipIds = Collections.unmodifiableList(new ArrayList<>(voiceClipIds));
    }
}
