package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.voice.VoiceLogs.HeardSegment;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class SpeechContext {
    static final int MAX_SPEAKERS = 1_024;
    static final Duration NEIGHBOUR_WITHIN = Duration.ofMinutes(2);

    private final Map<String, Remembered> bySpeaker = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Remembered> eldest) {
            return size() > MAX_SPEAKERS;
        }
    };

    synchronized List<HeardSegment> toLog(String speakerUuid, HeardSegment heard, boolean flagged) {
        Remembered before = neighbour(speakerUuid, heard);
        List<HeardSegment> logged = new ArrayList<>(2);
        if (flagged && before != null && !before.logged()) {
            logged.add(before.segment());
        }
        boolean follows = before != null && before.flagged();
        if (flagged || follows) {
            logged.add(heard);
        }
        bySpeaker.put(speakerUuid, new Remembered(heard, flagged, flagged || follows));
        return List.copyOf(logged);
    }

    private @Nullable Remembered neighbour(String speakerUuid, HeardSegment heard) {
        Remembered before = bySpeaker.get(speakerUuid);
        if (before == null) {
            return null;
        }
        Duration apart = Duration.between(before.segment().startedAt(), heard.startedAt()).abs();
        return apart.compareTo(NEIGHBOUR_WITHIN) <= 0 ? before : null;
    }

    synchronized void clear() {
        bySpeaker.clear();
    }

    private record Remembered(HeardSegment segment, boolean flagged, boolean logged) {
    }
}
