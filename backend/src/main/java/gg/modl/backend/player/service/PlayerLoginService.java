package gg.modl.backend.player.service;

import gg.modl.backend.database.DatabaseUnavailableException;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.dto.response.PlayerJoinResult;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.repository.VoiceExemptionRepository;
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
    private final VoiceExemptionRepository voiceExemptions;

    public LoginCheckResult check(Server server, MinecraftLogin login) {
        if (maintenance.active(MaintenanceKind.DATABASE_MOVE)) {
            throw new DatabaseUnavailableException(DatabaseUnavailableException.Reason.MOVING);
        }
        Instant now = clock.instant();
        Standing standing = unitOfWork.read(() -> standing(login, now));
        if (!standing.mayRefuse()) {
            return new LoginCheckResult(deliveredPunishments.of(server, standing.player().getPunishments()),
                deliveredPunishments.pendingStatWipes(standing.player(), login.username()), standing.voiceExempt());
        }
        Player enforced = loginEnforcement.enforce(server, login, Presence.NONE, now).player();
        Delivered delivered = startRefusingBan(server, login, enforced, deliveredPunishments.of(server, enforced.getPunishments()));
        return new LoginCheckResult(delivered.views(), deliveredPunishments.pendingStatWipes(delivered.player(), login.username()),
            standing.voiceExempt());
    }

    public PlayerJoinResult join(Server server, MinecraftLogin login) {
        Instant now = clock.instant();
        LoginEnforcement.Enforced enforced = loginEnforcement.enforce(server, login, Presence.OPEN, now);
        String playerId = enforced.record().playerId();
        boolean created = enforced.record().created();
        List<SimplePunishmentView> views = deliveredPunishments.of(server, enforced.player().getPunishments());
        if (DeliveredPunishments.refusal(views).isPresent()) {
            playerPresence.withdrawRefusedLogin(server, playerId, login.playerUuid().toString(), now);
            Delivered delivered = startRefusingBan(server, login, enforced.player(), views);
            return new PlayerJoinResult(created, delivered.views(), List.of(), null, false);
        }
        boolean voiceExempt = unitOfWork.read(() -> voiceExemptions.isExempt(login.playerUuid().toString()));
        return new PlayerJoinResult(created, views, pendingNotifications(playerId, login.playerUuid().toString()), now, voiceExempt);
    }

    public void disconnect(Server server, String minecraftUuid, @Nullable Instant sessionStartedAt) {
        playerPresence.markOffline(server, minecraftUuid, sessionStartedAt, clock.instant());
    }

    private Standing standing(MinecraftLogin login, Instant now) {
        Optional<String> playerId = playerRepository.findByMinecraftUuid(login.playerUuid().toString()).map(Player::getId);
        if (playerId.isEmpty()) {
            Player unknown = Player.builder().minecraftUuid(login.playerUuid()).build();
            return new Standing(unknown, !altBlockingParents.atAddress(null, login.ip(), now).isEmpty(), false);
        }
        Player player = loginEnforcement.standing(playerId.get(), login.playerUuid(), login.username());
        boolean mayRefuse = holdsBan(player.getPunishments())
            || !altBlockingParents.amongLinked(player.getId(), now).isEmpty()
            || !altBlockingParents.atAddress(player.getId(), login.ip(), now).isEmpty();
        return new Standing(player, mayRefuse, voiceExemptions.isExempt(login.playerUuid().toString()));
    }

    private boolean holdsBan(List<Punishment> punishments) {
        return punishments.stream().anyMatch(punishment ->
            statusCalculator.getEffectiveCategory(punishment) == ResolvedCategory.BAN
                && statusCalculator.isPunishmentActiveOrUnstarted(punishment));
    }

    private Delivered startRefusingBan(Server server, MinecraftLogin login, Player player, List<SimplePunishmentView> views) {
        Optional<SimplePunishmentView> refusal = DeliveredPunishments.refusal(views);
        if (refusal.isEmpty() || refusal.get().started()) {
            return new Delivered(player, views);
        }
        punishmentLifecycleService.acknowledgePunishment(server, login.playerUuid(), refusal.get().id(), true);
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

    private record Standing(Player player, boolean mayRefuse, boolean voiceExempt) {
    }

    private record Delivered(Player player, List<SimplePunishmentView> views) {
    }
}
