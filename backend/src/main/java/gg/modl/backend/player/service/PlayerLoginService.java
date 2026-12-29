package gg.modl.backend.player.service;

import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.dto.response.PlayerJoinResult;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.notification.PlayerNotificationView;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.enforcement.DeliveredPunishments;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.service.AltBlockingParents;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerLoginService {
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final MaintenanceOperations maintenance;
    private final PlayerRepository playerRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final AltBlockingParents altBlockingParents;
    private final DeliveredPunishments deliveredPunishments;
    private final LoginEnforcement loginEnforcement;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final PlayerPresence playerPresence;
    private final PlayerNotificationLinks playerNotificationLinks;

    public LoginCheckResult check(Server server, MinecraftLogin login) {
        if (maintenance.active(MaintenanceKind.DATABASE_MOVE)) {
            throw new DatabaseUnavailableException(DatabaseUnavailableException.Reason.MOVING);
        }
        Instant now = clock.instant();
        Standing standing = unitOfWork.read(() -> standing(login, now));
        if (!standing.mayRefuse()) {
            return new LoginCheckResult(deliveredPunishments.of(server, standing.player().getPunishments()),
                deliveredPunishments.pendingStatWipes(standing.player(), login.username()), standing.firstSeen());
        }
        Player enforced = loginEnforcement.enforce(server, login, Presence.NONE, now).player();
        Delivered delivered = startOnArrival(server, login, enforced,
            deliveredPunishments.of(server, enforced.getPunishments()), ResolvedCategory.BAN);
        return new LoginCheckResult(delivered.views(), deliveredPunishments.pendingStatWipes(delivered.player(), login.username()),
            standing.firstSeen());
    }

    public PlayerJoinResult join(Server server, MinecraftLogin login) {
        Instant now = clock.instant();
        LoginEnforcement.Enforced enforced = loginEnforcement.enforce(server, login, Presence.OPEN, now);
        String playerId = enforced.record().playerId();
        boolean created = enforced.record().created();
        List<SimplePunishmentView> views = deliveredPunishments.of(server, enforced.player().getPunishments());
        if (DeliveredPunishments.refusal(views).isPresent()) {
            playerPresence.withdrawRefusedLogin(server, playerId, login.playerUuid().toString(), now);
            Delivered delivered = startOnArrival(server, login, enforced.player(), views, ResolvedCategory.BAN);
            return new PlayerJoinResult(created, delivered.views(), List.of(), null, null);
        }
        Delivered delivered = startOnArrival(server, login, enforced.player(), views, ResolvedCategory.MUTE);
        return new PlayerJoinResult(created, delivered.views(), pendingNotifications(playerId, login.playerUuid().toString()), now,
            playerRepository.firstSeenAt(playerId).orElse(null));
    }

    public void disconnect(Server server, String minecraftUuid, @Nullable Instant sessionStartedAt) {
        playerPresence.markOffline(server, minecraftUuid, sessionStartedAt, clock.instant());
    }

    private Standing standing(MinecraftLogin login, Instant now) {
        Optional<String> playerId = playerRepository.findIdByMinecraftUuid(login.playerUuid().toString());
        if (playerId.isEmpty()) {
            Player unknown = Player.builder().minecraftUuid(login.playerUuid()).build();
            return new Standing(unknown, !altBlockingParents.atAddress(null, login.ip(), now).isEmpty(), now);
        }
        Player player = loginEnforcement.standing(playerId.get(), login.playerUuid(), login.username());
        boolean mayRefuse = holdsBan(player.getPunishments())
            || !altBlockingParents.amongLinked(player.getId(), now).isEmpty()
            || !altBlockingParents.atAddress(player.getId(), login.ip(), now).isEmpty();
        return new Standing(player, mayRefuse, playerRepository.firstSeenAt(playerId.get()).orElse(null));
    }

    private boolean holdsBan(List<Punishment> punishments) {
        return punishments.stream().anyMatch(punishment ->
            statusCalculator.getEffectiveCategory(punishment) == ResolvedCategory.BAN
                && statusCalculator.isPunishmentActiveOrUnstarted(punishment));
    }

    private Delivered startOnArrival(Server server, MinecraftLogin login, Player player, List<SimplePunishmentView> views,
                                     ResolvedCategory category) {
        List<String> unstarted = views.stream()
            .filter(view -> category.name().equals(view.category()) && !view.started())
            .map(SimplePunishmentView::id)
            .toList();
        if (unstarted.isEmpty()) {
            return new Delivered(player, views);
        }
        unstarted.forEach(id -> punishmentLifecycleService.acknowledgePunishment(server, login.playerUuid(), id, true));
        Player current = loginEnforcement.standing(player.getId(), login.playerUuid(), login.username());
        return new Delivered(current, deliveredPunishments.of(server, current.getPunishments()));
    }

    private List<PlayerNotificationView> pendingNotifications(String playerId, String playerUuid) {
        return playerRepository.findNotifications(List.of(playerId))
            .getOrDefault(playerId, List.of())
            .stream()
            .map(notification -> playerNotificationLinks.forDelivery(notification, playerUuid))
            .toList();
    }

    private record Standing(Player player, boolean mayRefuse, @Nullable Instant firstSeen) {
    }

    private record Delivered(Player player, List<SimplePunishmentView> views) {
    }
}
