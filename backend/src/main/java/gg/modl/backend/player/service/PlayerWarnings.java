package gg.modl.backend.player.service;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.notification.PlayerNotificationType;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerWarnings {
    public static final String NOTIFICATION_TYPE = PlayerNotificationType.PLAYER_WARNING.name();
    public static final String ISSUER = "issuer";
    public static final String REASON = "reason";

    private final PlayerRepository playerRepository;
    private final PlayerNotes playerNotes;
    private final UnitOfWork unitOfWork;
    private final IssuerNameResolver issuerNameResolver;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final SyncProtoFactory syncProtoFactory;
    private final PlayerNotificationLinks notificationLinks;
    private final Clock clock;

    public void issue(Server server, Player player, NoteEntry warning) {
        String issuer = issuerNameResolver.resolve(warning.getIssuerId(), warning.getIssuerName(), server);
        PlayerNotification notice = notice(issuer, warning.getText());
        unitOfWork.write(() -> {
            playerNotes.add(server, player, warning);
            playerRepository.addNotification(player.getId(), notice);
            unitOfWork.afterCommit(() -> realtimeEventPublisher.pushPlayerNotifications(server,
                List.of(syncProtoFactory.toPlayerNotification(
                    notificationLinks.forDelivery(notice, player.getMinecraftUuid().toString())))));
        });
    }

    private PlayerNotification notice(String issuer, String reason) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(ISSUER, issuer);
        data.put(REASON, reason);
        return new PlayerNotification(EntityIds.next(), NOTIFICATION_TYPE,
            String.format("You have received a warning from %s. Reason: %s", issuer, reason), data, clock.instant());
    }
}
