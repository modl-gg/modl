package gg.modl.voice.recording;

import gg.modl.voice.format.VoiceLimits;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ContextTracks {
    private ContextTracks() {
    }

    static List<SelectedTrack> mostSpoken(List<SelectedTrack> context, int maxContextSpeakers) {
        List<SelectedTrack> sorted = new ArrayList<>(context);
        sorted.sort(Comparator.comparingLong(SelectedTrack::speechMs).reversed()
                .thenComparing(track -> track.speaker().uuid()));
        int limit = Math.max(0, Math.min(maxContextSpeakers, VoiceLimits.MAX_TRACKS - 2));
        return sorted.size() > limit ? new ArrayList<>(sorted.subList(0, limit)) : sorted;
    }
}
