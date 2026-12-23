package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

public final class ContextSpeakers {
    private ContextSpeakers() {
    }

    public static List<String> quietestBeyond(VoiceClipManifest manifest, Set<String> alreadyRemoved, int limit) {
        List<String> quietestFirst = quietestFirst(manifest.getTracksList(), VoiceTrack::getSpeakerUuid,
                track -> track.getRole() == VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT,
                track -> Integer.toUnsignedLong(track.getSpeechMs()), alreadyRemoved);
        int excess = quietestFirst.size() - Math.max(0, limit);
        return excess <= 0 ? Collections.<String>emptyList() : new ArrayList<>(quietestFirst.subList(0, excess));
    }

    public static <T, K> List<K> quietestFirst(Collection<T> tracks, Function<T, K> speaker, Predicate<T> context,
                                               ToLongFunction<T> speechMs, Set<K> excluded) {
        Map<K, Long> speech = new LinkedHashMap<>();
        for (T track : tracks) {
            K id = speaker.apply(track);
            if (context.test(track) && !excluded.contains(id)) speech.merge(id, speechMs.applyAsLong(track), Long::sum);
        }
        List<Map.Entry<K, Long>> ordered = new ArrayList<>(speech.entrySet());
        ordered.sort(Map.Entry.comparingByValue());
        List<K> speakers = new ArrayList<>(ordered.size());
        for (Map.Entry<K, Long> entry : ordered) speakers.add(entry.getKey());
        return speakers;
    }
}
