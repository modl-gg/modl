package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import java.util.List;

public record AutomodEpisodes(List<AutomodEpisodeRow> episodes, int droppedEpisodes) {
    public AutomodEpisodes {
        episodes = List.copyOf(episodes);
    }
}
