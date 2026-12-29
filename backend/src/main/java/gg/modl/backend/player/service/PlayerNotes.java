package gg.modl.backend.player.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PanelResource;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PlayerNotes {
    private final PlayerRepository playerRepository;
    private final UnitOfWork unitOfWork;
    private final RealtimeEventPublisher realtimePublisher;

    void add(Server server, Player player, NoteEntry note) {
        unitOfWork.write(() -> {
            playerRepository.addNote(player.getId(), note);
            unitOfWork.afterCommit(() -> realtimePublisher.invalidatePanel(
                server, PanelResource.PANEL_RESOURCE_PLAYERS, player.getMinecraftUuid().toString()));
        });
    }
}
