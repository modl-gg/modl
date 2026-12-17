package gg.modl.backend.player.service;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.repository.PlayerNotification;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerWarnings {
    public static final String NOTIFICATION_TYPE = "PLAYER_WARNING";
    public static final String ISSUER = "issuer";
    public static final String REASON = "reason";

    private final PlayerRepository playerRepository;
    private final UnitOfWork unitOfWork;
    private final IssuerNameResolver issuerNameResolver;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final SyncProtoFactory syncProtoFactory;
    private final Clock clock;

    public void issue(Server server, Player player, NoteEntry warning) {
        String issuer = issuerNameResolver.resolve(warning.getIssuerId(), warning.getIssuerName(), server);
        PlayerNotification notice = notice(player, issuer, warning.getText());
        unitOfWork.write(() -> {
            playerRepository.addNote(player.getId(), warning);
            playerRepository.addNotification(player.getId(), notice);
            unitOfWork.afterCommit(() -> realtimeEventPublisher.pushPlayerNotifications(server,
                List.of(syncProtoFactory.toPlayerNotification(PlayerNotificationView.fromPayload(notice.payload())))));
        });
    }

    private PlayerNotification notice(Player player, String issuer, String reason) {
        Instant now = clock.instant();
        String id = EntityIds.next();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(ISSUER, issuer);
        data.put(REASON, reason);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("type", NOTIFICATION_TYPE);
        payload.put("message", String.format("You have received a warning from %s. Reason: %s", issuer, reason));
        payload.put("timestamp", now.toEpochMilli());
        payload.put("targetPlayerUuid", player.getMinecraftUuid().toString());
        payload.put("data", data);
        return new PlayerNotification(id, Map.copyOf(payload), now);
    }
}
