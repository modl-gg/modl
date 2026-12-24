package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceTrackRole;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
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

    @Nullable ViewSelection withoutQuietestContext() {
        int last = tracks.size() - 1;
        if (last < 0 || tracks.get(last).role() != VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT) return null;
        return of(new ArrayList<>(tracks.subList(0, last)));
    }

    boolean uses(CapturedSpeaker speaker) {
        for (SelectedTrack track : tracks) {
            if (track.speaker() == speaker) return true;
        }
        return false;
    }

    VoiceCapture.@Nullable Refusal refusal() {
        return refusal;
    }
}
