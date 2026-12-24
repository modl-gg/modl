package gg.modl.backend.voice.service;

import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public record TrackRemap(Map<Integer, Integer> kept, Set<Integer> removed) {
    public TrackRemap {
        kept = new TreeMap<>(kept);
        removed = new TreeSet<>(removed);
    }

    public static TrackRemap between(List<VoiceClipSpeaker> before, List<VoiceClipSpeaker> after) {
        Map<String, Integer> afterIndexes = new HashMap<>();
        after.forEach(speaker -> afterIndexes.put(speaker.speakerUuid(), speaker.trackIndex()));
        Map<Integer, Integer> kept = new TreeMap<>();
        Set<Integer> removed = new TreeSet<>();
        for (VoiceClipSpeaker speaker : before) {
            Integer next = afterIndexes.get(speaker.speakerUuid());
            if (next == null) {
                removed.add(speaker.trackIndex());
            } else {
                kept.put(speaker.trackIndex(), next);
            }
        }
        return new TrackRemap(kept, removed);
    }

    public boolean identity() {
        return removed.isEmpty() && kept.entrySet().stream().allMatch(entry -> entry.getKey().equals(entry.getValue()));
    }
}
