package gg.modl.backend.player.sync;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.player.notification.PlayerNotificationView;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.PendingTwoFactorDelivery;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.service.PlayerDataUtils;
import gg.modl.backend.player.service.PlayerPresence;
import gg.modl.backend.punishment.enforcement.EnforcedPunishmentChoice;
import gg.modl.backend.punishment.enforcement.MuteChannelResolver;
import gg.modl.backend.punishment.enforcement.MuteChannelRules;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentMapper;

@Service
@Slf4j
@RequiredArgsConstructor
public class MinecraftSyncService {
    private static final long DEFAULT_SYNC_WINDOW_SECONDS = 30;
    static final Duration COMMIT_OVERLAP = Duration.ofSeconds(10);

    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PlayerRepository playerRepository;
    private final PunishmentRepository punishmentRepository;
    private final StaffRepository staffRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentPromotion punishmentPromotion;
    private final IssuerNameResolver issuerNameResolver;
    private final SyncStaffEventService syncStaffEventService;
    private final SyncActiveStaffService syncActiveStaffService;
    private final PublicUrls publicUrls;
    private final PlayerNotificationLinks playerNotificationLinks;
    private final PlayerPresence playerPresence;
    private final MuteChannelRules muteChannelRules;

    public SyncResult sync(
        Server server,
        @Nullable String lastSyncTimestamp,
        List<OnlinePlayerInput> onlinePlayers,
        @Nullable String serverName
    ) {
        Instant now = Instant.ofEpochMilli(clock.millis());
        Set<String> onlineUuids = collectOnlineUuids(onlinePlayers);

        playerPresence.reconcile(server, onlineUuids, serverName, clock.instant());

        Instant lastSync = parseLastSync(lastSyncTimestamp, now);

        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        MuteChannelResolver channels = muteChannelRules.forRequest(types);
        SyncPunishments punishments = new SyncPunishments(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        List<PlayerNotificationView> playerNotifications = new ArrayList<>();

        List<Player> players = onlineUuids.isEmpty() ? List.of() : playerRepository.findByMinecraftUuids(onlineUuids);
        if (!players.isEmpty()) {
            loadSyncPunishments(players, lastSync, now);
            promoteWaitingPunishments(server, players, lastSync, now);

            Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPlayers(server, players);
            Map<String, List<PlayerNotification>> notifications =
                playerRepository.findNotifications(players.stream().map(Player::getId).toList());

            for (Player player : players) {
                collectPlayerPunishments(player, channels, lastSync, resolvedIssuers, punishments);
                collectPlayerNotifications(player, notifications.getOrDefault(player.getId(), List.of()), playerNotifications);
            }
        }

        List<StaffNoticeView> staffNotifications = syncStaffEventService.collectStaffEvents(server, lastSync, types, punishments.recentlyModified());

        Map<String, String> onlinePlayerIps = new HashMap<>();
        if (onlinePlayers != null) {
            for (OnlinePlayerInput onlinePlayer : onlinePlayers) {
                if (onlinePlayer.uuid() != null && onlinePlayer.ipAddress() != null) {
                    onlinePlayerIps.put(UuidUtils.normalize(onlinePlayer.uuid()), onlinePlayer.ipAddress());
                }
            }
        }

        List<ActiveStaffMemberView> activeStaffMembers = syncActiveStaffService.getActiveStaffMembers(server, onlinePlayerIps);

        Long staffPermissionsUpdatedAt = server.getStaffPermissionsUpdatedAt() != null
            ? server.getStaffPermissionsUpdatedAt().toEpochMilli()
            : null;
        Long punishmentTypesUpdatedAt = server.getPunishmentTypesUpdatedAt() != null
            ? server.getPunishmentTypesUpdatedAt().toEpochMilli()
            : null;
        List<Staff2faVerificationView> staff2faVerifications = collectStaff2faVerifications();

        SyncDataView data = new SyncDataView(
            punishments.pending(),
            punishments.recentlyModified(),
            playerNotifications,
            staffNotifications,
            activeStaffMembers,
            staffPermissionsUpdatedAt,
            punishmentTypesUpdatedAt,
            staff2faVerifications,
            publicUrls.panel(),
            punishments.inForce()
        );

        return new SyncResult(watermark(lastSync, now).toString(), data);
    }

    static Instant watermark(Instant lastSync, Instant now) {
        Instant overlapped = now.minus(COMMIT_OVERLAP);
        return overlapped.isAfter(lastSync) ? overlapped : lastSync;
    }

    private void loadSyncPunishments(List<Player> players, Instant lastSync, Instant now) {
        Map<String, List<Punishment>> byPlayerId =
            punishmentRepository.findSyncRelevant(players.stream().map(Player::getId).toList(), lastSync, now);
        for (Player player : players) {
            player.setPunishments(new ArrayList<>(byPlayerId.getOrDefault(player.getId(), List.of())));
        }
    }

    private void promoteWaitingPunishments(Server server, List<Player> players, Instant lastSync, Instant now) {
        List<Player> promotedPlayers = new ArrayList<>();
        for (Player player : players) {
            if (!punishmentPromotion.promote(server, player).isEmpty()) {
                promotedPlayers.add(player);
            }
        }
        if (!promotedPlayers.isEmpty()) {
            loadSyncPunishments(promotedPlayers, lastSync, now);
        }
    }

    private void collectPlayerPunishments(
        Player player,
        MuteChannelResolver channels,
        Instant lastSync,
        Map<String, String> resolvedIssuers,
        SyncPunishments collected
    ) {
        String uuid = player.getMinecraftUuid().toString();
        String username = PlayerDataUtils.extractLatestUsername(player.getUsernames());
        Set<ResolvedCategory> endedSinceLastSync = EnumSet.noneOf(ResolvedCategory.class);

        for (Punishment punishment : player.getPunishments()) {
            boolean recentlyModified = punishment.getModifications()
                .stream()
                .anyMatch(mod -> mod.date() != null && mod.date().isAfter(lastSync)
                                 && PunishmentModificationType.changesEnforcement(mod.type()));
            if (recentlyModified) {
                collected.recentlyModified().add(new SyncPunishmentEntry(uuid, username,
                    PunishmentMapper.toSimplePunishment(punishment, channels.types(), statusCalculator, resolvedIssuers,
                        channels.enforced(punishment))));
            }
            boolean endedRecently = punishment.getModifications()
                .stream()
                .anyMatch(mod -> mod.date() != null
                                 && mod.date().isAfter(lastSync)
                                 && PunishmentModificationType.endsEnforcement(mod.type()));
            if (endedRecently) {
                endedSinceLastSync.add(statusCalculator.getEffectiveCategory(punishment));
            }
        }

        List<InForceEntries.Delivered> delivered = new ArrayList<>();
        for (EnforcedPunishmentChoice.Enforced enforced : EnforcedPunishmentChoice.select(player.getPunishments(),
            statusCalculator, channels, player.data().lastLogin())) {
            Punishment punishment = enforced.punishment();
            SimplePunishmentView view = PunishmentMapper.toSimplePunishment(punishment, channels.types(), statusCalculator,
                resolvedIssuers, enforced.channels());
            if (needsDelivery(punishment, statusCalculator.getEffectiveCategory(punishment), lastSync, endedSinceLastSync)) {
                collected.pending().add(new SyncPunishmentEntry(uuid, username, view));
            }
            delivered.add(new InForceEntries.Delivered(enforced, view));
        }
        collected.inForce().add(InForceEntries.of(uuid, username, delivered));
    }

    private static boolean needsDelivery(Punishment punishment, ResolvedCategory category, Instant lastSync,
                                         Set<ResolvedCategory> endedSinceLastSync) {
        return punishment.getStarted() == null
            || punishment.getIssued().isAfter(lastSync)
            || endedSinceLastSync.contains(category);
    }

    private record SyncPunishments(List<SyncPunishmentEntry> pending, List<SyncPunishmentEntry> recentlyModified,
                                   List<SyncInForceView> inForce) {
    }

    private void collectPlayerNotifications(Player player, List<PlayerNotification> pending,
                                            List<PlayerNotificationView> playerNotifications) {
        String uuid = player.getMinecraftUuid().toString();
        for (PlayerNotification notification : pending) {
            playerNotifications.add(playerNotificationLinks.forDelivery(notification, uuid));
        }
    }

    private @Nullable List<Staff2faVerificationView> collectStaff2faVerifications() {
        List<Staff> pendingStaff = staffRepository.findWithPendingTwoFactorDelivery();
        if (pendingStaff.isEmpty()) {
            return null;
        }
        List<Staff2faVerificationView> verifications = pendingStaff.stream()
            .filter(staff -> staff.getAssignedMinecraftUuid() != null && staff.getTwoFactorSessionIp() != null)
            .map(staff -> new Staff2faVerificationView(staff.getAssignedMinecraftUuid(), staff.getTwoFactorSessionIp()))
            .toList();
        List<PendingTwoFactorDelivery> delivered = pendingStaff.stream().map(PendingTwoFactorDelivery::of).toList();
        unitOfWork.write(() -> staffRepository.clearPendingTwoFactorDelivery(delivered));
        return verifications;
    }

    private Instant parseLastSync(@Nullable String lastSyncTimestamp, Instant now) {
        Instant fallback = now.minusSeconds(DEFAULT_SYNC_WINDOW_SECONDS);
        if (lastSyncTimestamp == null || lastSyncTimestamp.isBlank()) {
            return fallback;
        }
        try {
            return withinKnownTime(Instant.parse(lastSyncTimestamp), now);
        } catch (DateTimeParseException e) {
            log.warn("Invalid lastSyncTimestamp during sync; falling back to default window");
            return fallback;
        }
    }

    private static Instant withinKnownTime(Instant value, Instant now) {
        if (value.isBefore(Instant.EPOCH)) {
            return Instant.EPOCH;
        }
        return value.isAfter(now) ? now.minus(COMMIT_OVERLAP) : value;
    }

    private Set<String> collectOnlineUuids(List<OnlinePlayerInput> onlinePlayers) {
        Set<String> onlineUuids = new HashSet<>();
        if (onlinePlayers != null && onlinePlayers.size() > RequestValidationLimits.SYNC_ONLINE_PLAYERS_MAX) {
            throw new ValidationException("A sync can list at most " + RequestValidationLimits.SYNC_ONLINE_PLAYERS_MAX
                + " online players", "INVALID_ARGUMENT");
        }
        if (onlinePlayers != null) {
            for (OnlinePlayerInput onlinePlayer : onlinePlayers) {
                if (onlinePlayer.uuid() != null) {
                    onlineUuids.add(UuidUtils.normalize(onlinePlayer.uuid()));
                }
            }
        }
        return onlineUuids;
    }

    public record OnlinePlayerInput(String uuid, String username, String ipAddress) {
    }
}
