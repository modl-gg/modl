package gg.modl.backend.player.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.TextValues;
import gg.modl.backend.player.repository.LoginRecord;
import gg.modl.backend.player.repository.LoginUpdate;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.SessionReport;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlayerPresence {
    static final int SCOPED_INVALIDATION_LIMIT = 16;
    public static final Duration SETTLING = Duration.ofSeconds(30);

    private final UnitOfWork unitOfWork;
    private final PlayerRepository playerRepository;
    private final RealtimeEventPublisher realtime;

    public LoginRecord recordLogin(Server server, LoginUpdate update) {
        return unitOfWork.write(() -> {
            LoginRecord record = playerRepository.recordLogin(update);
            announceAfterCommit(server, List.of(update.minecraftUuid()));
            return record;
        });
    }

    public void withdrawRefusedLogin(Server server, String playerId, String minecraftUuid, Instant loggedInAt) {
        unitOfWork.write(() -> {
            if (playerRepository.withdrawRefusedLogin(playerId, loggedInAt)) {
                announceAfterCommit(server, List.of(minecraftUuid));
            }
        });
    }

    public void markOffline(Server server, String minecraftUuid, @Nullable Instant sessionStartedAt, Instant at) {
        unitOfWork.write(() -> {
            if (playerRepository.markOffline(minecraftUuid, sessionStartedAt, at)) {
                announceAfterCommit(server, List.of(minecraftUuid));
            }
        });
    }

    public void moveToServer(Server server, String minecraftUuid, String serverName) {
        unitOfWork.write(() -> {
            if (playerRepository.updateLastServer(minecraftUuid, serverName)) {
                announceAfterCommit(server, List.of(minecraftUuid));
            }
        });
    }

    public void reconcile(Server server, Set<String> presentUuids, @Nullable String serverName, Instant at) {
        String owner = TextValues.blankToNull(serverName);
        SessionReport report = new SessionReport(presentUuids, owner, at.minus(SETTLING), at);
        if (!playerRepository.hasSessionChanges(report)) {
            return;
        }
        unitOfWork.write(() -> {
            Set<String> changed = playerRepository.reconcileSessions(report);
            if (!changed.isEmpty()) {
                announceAfterCommit(server, changed);
            }
        });
    }

    private void announceAfterCommit(Server server, Collection<String> minecraftUuids) {
        List<String> changed = List.copyOf(minecraftUuids);
        unitOfWork.afterCommit(() -> announce(server, changed));
    }

    private void announce(Server server, List<String> minecraftUuids) {
        if (minecraftUuids.size() > SCOPED_INVALIDATION_LIMIT) {
            realtime.invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS);
            return;
        }
        for (String minecraftUuid : minecraftUuids) {
            realtime.invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, minecraftUuid);
        }
    }
}
