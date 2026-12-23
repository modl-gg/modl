package gg.modl.voice.recording;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

final class ViewSelection {
    private final List<SelectedTrack> tracks;
    private final VoiceCapture.@Nullable Refusal refusal;

    private ViewSelection(List<SelectedTrack> tracks, VoiceCapture.@Nullable Refusal refusal) {
        this.tracks = Collections.unmodifiableList(tracks);
        this.refusal = refusal;
    }

    static ViewSelection of(List<SelectedTrack> tracks) {
        return new ViewSelection(tracks, null);
    }

    static ViewSelection refused(VoiceCapture.Refusal refusal) {
        return new ViewSelection(Collections.emptyList(), refusal);
    }

    List<SelectedTrack> tracks() {
        return tracks;
    }

    VoiceCapture.@Nullable Refusal refusal() {
        return refusal;
    }
}
