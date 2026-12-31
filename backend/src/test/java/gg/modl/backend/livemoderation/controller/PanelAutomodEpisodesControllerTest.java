package gg.modl.backend.livemoderation.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.livemoderation.episode.AutomodEpisodes;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.proto.modl.v1.AutomodChatEvidence;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PanelAutomodEpisodesControllerTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void aChatLineNamesItsPlayer() {
        assertThat(shown(EpisodeEvidence.chat(7, "BlazeBart", "wow ok", NOW, "lobby", true)).getUsername()).isEqualTo("BlazeBart");
    }

    @Test
    void aLineStoredBeforeNamesWereKeptStillLoads() {
        EpisodeEvidence stored = new JsonColumns().read(
            "{\"chatLogId\":7,\"text\":\"wow ok\",\"sentAt\":\"2026-01-01T00:00:00Z\",\"serverName\":\"lobby\",\"bySubject\":true,\"spoken\":null}",
            EpisodeEvidence.class);

        AutomodChatEvidence line = shown(stored);
        assertThat(line.getText()).isEqualTo("wow ok");
        assertThat(line.hasUsername()).isFalse();
    }

    private static AutomodChatEvidence shown(EpisodeEvidence line) {
        AutomodEpisodeRow episode = new AutomodEpisodeRow("e1", "CHAT-1", "p1", "1", EpisodeSource.CHAT, NOW, List.of(line), null,
            EpisodeDecision.PENDING, null, null, null, "f1");
        return PanelAutomodEpisodesController.toProto(new AutomodEpisodes(List.of(episode), 0)).getEpisodes(0).getEvidence(0).getChat();
    }
}
