package gg.modl.minecraft.features.staffmode;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.score.ScoreFormat;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisplayScoreboard;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerResetScore;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerScoreboardObjective;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateScore;
import dev.simplix.cirrus.text.LegacyText;
import gg.modl.minecraft.core.text.ChatText;
import net.kyori.adventure.text.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PacketSidebar {
    private static final int SIDEBAR_DISPLAY_SLOT = 1;

    private final String objectiveName;
    private final Map<UUID, RenderedSidebar> rendered = new ConcurrentHashMap<>();

    public PacketSidebar(String objectiveName) {
        this.objectiveName = objectiveName;
    }

    public void show(UUID uuid, Object player, ScoreboardContent content) {
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || player == null) return;
        rendered.remove(uuid);
        send(api, player, objective(WrapperPlayServerScoreboardObjective.ObjectiveMode.CREATE, content.getTitle()));
        send(api, player, new WrapperPlayServerDisplayScoreboard(SIDEBAR_DISPLAY_SLOT, objectiveName));
        renderScores(api, uuid, player, content);
    }

    public void update(UUID uuid, Object player, ScoreboardContent content) {
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || player == null) return;
        RenderedSidebar previous = rendered.get(uuid);
        if (previous == null) {
            show(uuid, player, content);
            return;
        }
        if (!previous.title.equals(content.getTitle())) {
            send(api, player, objective(WrapperPlayServerScoreboardObjective.ObjectiveMode.UPDATE, content.getTitle()));
        }
        renderScores(api, uuid, player, content);
    }

    public void hide(UUID uuid, Object player) {
        rendered.remove(uuid);
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || player == null) return;
        send(api, player, new WrapperPlayServerScoreboardObjective(objectiveName,
                WrapperPlayServerScoreboardObjective.ObjectiveMode.REMOVE, Component.empty(), null));
    }

    public void forget(UUID uuid) {
        rendered.remove(uuid);
    }

    public void forgetAll() {
        rendered.clear();
    }

    private void renderScores(PacketEventsAPI<?> api, UUID uuid, Object player, ScoreboardContent content) {
        RenderedSidebar previous = rendered.get(uuid);
        Map<String, Integer> shown = previous == null ? Collections.emptyMap() : previous.scores;
        Map<String, Integer> scores = scoresOf(content);
        SidebarChanges changes = SidebarChanges.between(shown, scores);
        for (String entry : changes.getToRemove()) send(api, player, resetScore(api, entry));
        changes.getToSet().forEach((entry, score) -> send(api, player, new WrapperPlayServerUpdateScore(entry,
                WrapperPlayServerUpdateScore.Action.CREATE_OR_UPDATE_ITEM, objectiveName,
                score, null, ScoreFormat.blankScore())));
        rendered.put(uuid, new RenderedSidebar(content.getTitle(), scores));
    }

    private static Map<String, Integer> scoresOf(ScoreboardContent content) {
        List<String> entries = SidebarEntries.of(content.getLines());
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (int index = 0; index < entries.size(); index++) {
            scores.put(entries.get(index), content.getLines().get(index).getScore());
        }
        return scores;
    }

    private PacketWrapper<?> resetScore(PacketEventsAPI<?> api, String entry) {
        if (api.getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_20_3)) {
            return new WrapperPlayServerResetScore(entry, objectiveName);
        }
        return new WrapperPlayServerUpdateScore(entry, WrapperPlayServerUpdateScore.Action.REMOVE_ITEM,
                objectiveName, Optional.<Integer>empty());
    }

    private WrapperPlayServerScoreboardObjective objective(
            WrapperPlayServerScoreboardObjective.ObjectiveMode mode, ChatText title) {
        return new WrapperPlayServerScoreboardObjective(objectiveName, mode,
                LegacyText.deserialize(title.legacyText()),
                WrapperPlayServerScoreboardObjective.RenderType.INTEGER, ScoreFormat.blankScore());
    }

    private static void send(PacketEventsAPI<?> api, Object player, PacketWrapper<?> packet) {
        api.getPlayerManager().sendPacket(player, packet);
    }

    private static final class RenderedSidebar {
        private final ChatText title;
        private final Map<String, Integer> scores;

        private RenderedSidebar(ChatText title, Map<String, Integer> scores) {
            this.title = title;
            this.scores = scores;
        }
    }
}
