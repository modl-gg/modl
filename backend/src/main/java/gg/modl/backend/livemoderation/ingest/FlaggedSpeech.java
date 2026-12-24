package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class FlaggedSpeech {
    static final int MAX_CLIPS = 256;

    private final Map<String, List<WindowLine>> byClip = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<WindowLine>> eldest) {
            return size() > MAX_CLIPS;
        }
    };

    public synchronized void remember(String clipId, List<WindowLine> lines) {
        byClip.put(clipId, List.copyOf(lines));
    }

    synchronized List<WindowLine> linesAround(EpisodeCandidate candidate, int limit) {
        List<WindowLine> lines = candidate.signals().stream()
            .map(signal -> signal.line().spoken())
            .filter(Objects::nonNull)
            .filter(SpokenLine::kept)
            .map(SpokenLine::keptClipId)
            .distinct()
            .flatMap(clipId -> byClip.getOrDefault(clipId, List.of()).stream())
            .toList();
        return lines.subList(Math.max(0, lines.size() - limit), lines.size());
    }
}
