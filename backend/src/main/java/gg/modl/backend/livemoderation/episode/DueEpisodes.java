package gg.modl.backend.livemoderation.episode;

import java.util.List;

public record DueEpisodes(List<EpisodeCandidate> opening, List<EpisodeCandidate> heldBack) {
    public DueEpisodes {
        opening = List.copyOf(opening);
        heldBack = List.copyOf(heldBack);
    }
}
