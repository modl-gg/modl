package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;

import java.util.Collections;
import java.util.List;

final class SelectedTrack {
    private final CapturedSpeaker speaker;
    private final VoiceTrackRole role;
    private final List<TimeSpan> included;

    SelectedTrack(CapturedSpeaker speaker, VoiceTrackRole role, List<TimeSpan> included) {
        this.speaker = speaker;
        this.role = role;
        this.included = Collections.unmodifiableList(Intervals.normalized(included));
    }

    CapturedSpeaker speaker() {
        return speaker;
    }

    VoiceTrackRole role() {
        return role;
    }

    List<TimeSpan> included() {
        return included;
    }

    long speechMs() {
        return Intervals.totalMs(included);
    }
}
