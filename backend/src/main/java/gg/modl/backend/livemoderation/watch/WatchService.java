package gg.modl.backend.livemoderation.watch;

import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH;
import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH_ADDS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.repository.InstanceRepository;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.repository.LiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class WatchService {
    public static final int MAX_ADDS_PER_STAFF_PER_DAY = 20;
    public static final int MAX_WATCHED = 512;
    static final Duration QUOTA_RETENTION = Duration.ofDays(1);
    static final String CONSOLE = "Console";

    private final InstanceRepository instance;
    private final LiveWatchRepository watches;
    private final PlayerRepository players;
    private final MinecraftIssuerAuthorizer issuerAuthorizer;
    private final IssuerNameResolver issuerNames;
    private final LogService auditLog;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public WatchService(InstanceRepository instance, LiveWatchRepository watches, PlayerRepository players,
                        MinecraftIssuerAuthorizer issuerAuthorizer, IssuerNameResolver issuerNames, LogService auditLog,
                        UnitOfWork unitOfWork, Clock clock) {
        this.instance = instance;
        this.watches = watches;
        this.players = players;
        this.issuerAuthorizer = issuerAuthorizer;
        this.issuerNames = issuerNames;
        this.auditLog = auditLog;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public List<WatchEntry> list() {
        Instant now = clock.instant();
        return unitOfWork.read(() -> {
            List<LiveWatchRow> rows = watches.findActive(now, MAX_WATCHED);
            Map<String, Player> byId = players.findByIds(rows.stream().map(LiveWatchRow::playerId).toList(), PlayerParts.USERNAMES)
                .stream()
                .collect(Collectors.toMap(Player::getId, Function.identity()));
            return rows.stream()
                .map(row -> new WatchEntry(row.minecraftUuid(), usernameOf(byId.get(row.playerId())), row.reason(), row.addedBy(),
                    row.expiresAt()))
                .toList();
        });
    }

    public WatchEntry addFromPanel(Server server, PunishmentIssuer staff, String minecraftUuid, WatchRequest request) {
        return add(server, quotaKey(staff.id(), staff.name()), staff.name(), minecraftUuid, request);
    }

    public WatchEntry addFromMinecraft(Server server, MinecraftIssuer issuer, String minecraftUuid, WatchRequest request) {
        issuerAuthorizer.requirePermission(server, issuer, PermissionService.VOICE_WATCH);
        String staffId = issuer.staffId();
        String name = staffId == null ? CONSOLE : issuerNames.resolve(staffId, null, server);
        return add(server, quotaKey(staffId, CONSOLE), name, minecraftUuid, request);
    }

    public void remove(Server server, String staffName, String minecraftUuid) {
        Player removed = unitOfWork.write(() -> players.findByMinecraftUuid(minecraftUuid, PlayerParts.USERNAMES)
            .filter(player -> watches.remove(player.getId()))
            .orElse(null));
        if (removed == null) {
            throw new ResourceNotFoundException("This player is not watched");
        }
        auditLog.recordStaffAction(server, AuditActor.named(staffName), "Stopped watching player " + usernameOf(removed));
    }

    private WatchEntry add(Server server, String limitKey, String addedBy, String minecraftUuid, WatchRequest request) {
        if (request.hours() < WatchRequest.MIN_HOURS || request.hours() > WatchRequest.MAX_HOURS) {
            throw new ValidationException("Watch for 1 to 72 hours");
        }
        String reason = TextLimits.require(LIVE_WATCH.REASON, request.reason().strip());
        if (reason.isEmpty()) {
            throw new ValidationException("Give a reason");
        }
        Instant now = clock.instant();
        Instant expiresAt = now.plus(Duration.ofHours(request.hours()));
        Instant dayStart = LocalDate.ofInstant(now, clock.getZone()).atStartOfDay(clock.getZone()).toInstant();
        String by = TextLimits.require(LIVE_WATCH.ADDED_BY, addedBy);
        Player player = unitOfWork.write(() -> {
            instance.lockForUpdate();
            Player found = players.findByMinecraftUuid(minecraftUuid, PlayerParts.USERNAMES)
                .orElseThrow(() -> new ResourceNotFoundException("Player not found"));
            if (!watches.exists(found.getId(), now) && watches.countActive(now) >= MAX_WATCHED) {
                throw LiveModerationFailures.watchFull();
            }
            if (watches.countAddsSince(limitKey, dayStart) >= MAX_ADDS_PER_STAFF_PER_DAY) {
                throw LiveModerationFailures.watchLimit();
            }
            watches.recordAdd(limitKey, now, now.plus(QUOTA_RETENTION));
            watches.put(new LiveWatchRow(found.getId(), found.getMinecraftUuid().toString(), reason, by, now, expiresAt));
            return found;
        });
        auditLog.recordStaffAction(server, AuditActor.named(addedBy), "Watched player " + usernameOf(player) + " for "
            + request.hours() + (request.hours() == 1 ? " hour" : " hours") + ": " + reason);
        return new WatchEntry(player.getMinecraftUuid().toString(), usernameOf(player), reason, by, expiresAt);
    }

    private static String quotaKey(@Nullable String staffId, String name) {
        return TextLimits.require(LIVE_WATCH_ADDS.STAFF_KEY, staffId != null ? staffId : name);
    }

    private static String usernameOf(@Nullable Player player) {
        if (player == null || player.getUsernames() == null || player.getUsernames().isEmpty()) {
            return "";
        }
        UsernameEntry last = player.getUsernames().getLast();
        return last.username();
    }
}
