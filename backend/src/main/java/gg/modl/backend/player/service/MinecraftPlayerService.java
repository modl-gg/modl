package gg.modl.backend.player.service;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.infrastructure.util.PaginationHelper;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.player.PlayerService;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.request.AcknowledgeNotificationsRequest;
import gg.modl.backend.player.dto.request.OnlinePlayerPage;
import gg.modl.backend.player.dto.response.AcknowledgeResult;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.dto.response.OnlinePlayersResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.player.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.player.dto.response.PardonResult;
import gg.modl.backend.player.dto.response.PlayerReportsResult;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.player.dto.response.SimpleActionResult;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MinecraftPlayerService {
    private static final int REPORT_LIMIT = 50;
    private static final long MILLIS_PER_SECOND = 1000L;

    private final PlayerService playerService;
    private final PlayerRepository playerRepository;
    private final TicketRepository ticketRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final IssuerNameResolver issuerNameResolver;
    private final MinecraftIssuerAuthorizer issuerAuthorizer;
    private final Clock clock;
    private final MinecraftPunishmentViews punishmentViews;
    private final PlayerWarnings playerWarnings;
    private final PlayerPresence playerPresence;

    private Optional<Player> findPlayerByUuid(String uuid, PlayerParts... parts) {
        return playerRepository.findByMinecraftUuid(UuidUtils.normalize(uuid), parts);
    }

    public SimpleActionResult updateServer(Server server, String minecraftUuid, String serverName) {
        playerPresence.moveToServer(server, UuidUtils.normalize(minecraftUuid), serverName);
        return new SimpleActionResult(true);
    }

    public OnlinePlayersResult getOnlinePlayers(Server server, OnlinePlayerPage page) {
        List<Player> found = playerRepository.findOnline(page.afterPlayerId(), page.size() + 1);
        boolean hasMore = found.size() > page.size();
        List<Player> shown = hasMore ? found.subList(0, page.size()) : found;
        Instant now = clock.instant();
        List<Map<String, Object>> players = shown
            .stream()
            .map(player -> {
                long totalPlaytimeMs = player.data().playtimeSecondsAt(now) * MILLIS_PER_SECOND;

                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("uuid", player.getMinecraftUuid().toString());
                entry.put("username", PlayerDataUtils.extractLatestUsername(player.getUsernames()));
                entry.put("joinedAt", player.data().lastLogin());
                entry.put("totalPlaytimeMs", totalPlaytimeMs);
                return entry;
            })
            .toList();

        return new OnlinePlayersResult(players, hasMore ? shown.getLast().getId() : null);
    }

    public CreateNoteResult createNote(Server server, String uuid, PlayerNoteKind kind, String text, @Nullable String issuerName,
                                       MinecraftIssuer issuer) {
        issuerAuthorizer.requirePermission(server, issuer, PlayerNotePermission.requiredFor(kind));
        Player player = findPlayerByUuid(uuid).orElse(null);
        if (player == null) {
            return new CreateNoteResult.NotFound("Player not found");
        }

        NoteEntry note = NoteEntry.builder()
            .id(EntityIds.next())
            .text(text)
            .kind(kind)
            .date(clock.instant())
            .issuerName(issuer.isConsole() ? issuerName : null)
            .issuerId(issuer.staffId())
            .build();
        switch (kind) {
            case NOTE -> playerRepository.addNote(player.getId(), note);
            case WARNING -> playerWarnings.issue(server, player, note);
        }

        return new CreateNoteResult.Created("Note added");
    }

    public AcknowledgeResult acknowledgeNotifications(Server server, AcknowledgeNotificationsRequest request) {
        return acknowledgeNotifications(server, request.playerUuid(), request.notificationIds(), request.acknowledgedAt());
    }

    public AcknowledgeResult acknowledgeNotifications(
        Server server,
        String playerUuid,
        List<String> notificationIds,
        @Nullable String acknowledgedAt
    ) {
        Player player = findPlayerByUuid(playerUuid).orElse(null);
        if (player == null) {
            return new AcknowledgeResult("No player found, nothing to acknowledge");
        }

        int acknowledged = playerRepository.acknowledgeNotifications(player.getId(), notificationIds);
        return new AcknowledgeResult("Acknowledged " + acknowledged + " notification(s)");
    }

    public PaginatedPunishmentsResult getPlayerPunishments(Server server, String uuid, int page, int limit) {
        Player player = findPlayerByUuid(uuid, PlayerParts.PUNISHMENTS).orElse(null);
        if (player == null) {
            return new PaginatedPunishmentsResult.NotFound("Player not found");
        }

        PunishmentTypeLookup types = PunishmentTypeLookup.of(server, punishmentTypeService);
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPlayers(server, List.of(player));

        List<PunishmentView> allPunishments = player.getPunishments()
            .stream()
            .sorted(Comparator.comparing(Punishment::getIssued).thenComparing(Punishment::getId).reversed())
            .map(p -> punishmentViews.of(p, types, resolvedIssuers))
            .toList();

        PaginationHelper.PageResult<PunishmentView> result = PaginationHelper.paginate(allPunishments, page, limit);
        return new PaginatedPunishmentsResult.Found(result.items(), result.totalCount(), result.page(), result.hasMore());
    }

    public PaginatedNotesResult getPlayerNotes(Server server, String uuid, int page, int limit) {
        Player player = findPlayerByUuid(uuid, PlayerParts.NOTES).orElse(null);
        if (player == null) {
            return new PaginatedNotesResult.NotFound("Player not found");
        }

        List<NoteEntry> newestFirst = player.getNotes()
            .stream()
            .sorted((a, b) -> b.getDate().compareTo(a.getDate()))
            .toList();
        PaginationHelper.PageResult<NoteEntry> result = PaginationHelper.paginate(newestFirst, page, limit);
        List<Map<String, Object>> notes = issuerNameResolver.withIssuerNames(server, result.items())
            .stream()
            .map(note -> {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", note.getId());
                entry.put("text", note.getText());
                entry.put("date", note.getDate());
                entry.put("issuerName", note.getIssuerName());
                entry.put("issuerId", note.getIssuerId());
                entry.put("kind", note.getKind());
                return entry;
            })
            .toList();

        return new PaginatedNotesResult.Found(notes, result.totalCount(), result.page(), result.hasMore());
    }

    public PlayerReportsResult getPlayerReports(Server server, String uuid) {
        List<Map<String, Object>> reports = ticketRepository.findReportedPlayerTickets(UuidUtils.normalize(uuid), REPORT_LIMIT)
            .stream()
            .map(ticket -> {
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("id", ticket.getId());
                report.put("type", ticket.getType() != null ? ticket.getType().getId() : null);
                report.put("reporterName", ticket.getCreatorName());
                report.put("reporterUuid", ticket.getCreatorUuid());
                report.put("subject", ticket.getSubject());
                report.put("status", ticket.getStatus() != null ? ticket.getStatus().getId() : null);
                report.put("priority", ticket.getPriority() != null ? ticket.getPriority().getId() : null);
                report.put("createdAt", ticket.getCreated());
                return report;
            })
            .toList();

        return new PlayerReportsResult(reports);
    }

    public PardonResult pardonPlayer(Server server, String playerName, @Nullable String punishmentType,
                                     @Nullable String issuerName, MinecraftIssuer issuer, @Nullable String reason) {
        issuerAuthorizer.requirePermission(server, issuer, MinecraftModification.PARDON.permission());
        Player player = playerService.findBestByUsername(server, playerName, PlayerParts.PUNISHMENTS).orElse(null);
        if (player == null) {
            return new PardonResult.PlayerNotFound("Player not found");
        }

        ResolvedCategory expected = PardonTargets.categoryOf(punishmentType);
        List<Punishment> targets = player.getPunishments().stream()
            .filter(punishment -> !punishment.hasEndedEnforcement())
            .filter(punishment -> statusCalculator.isPunishmentActive(punishment) || punishment.hasUnstartedStatus())
            .filter(punishment -> PardonTargets.matches(punishment, expected))
            .toList();

        int pardoned = targets.isEmpty()
                       ? 0
                       : punishmentLifecycleService.pardonPunishments(server, player, targets, issuerName, issuer.staffId(),
                           reason == null ? null : CappedText.of(reason, RequestValidationLimits.PLAYER_MODIFICATION_REASON_MAX_LENGTH));

        return new PardonResult.Pardoned(
            pardoned > 0,
            pardoned,
            pardoned > 0
                ? "Pardoned " + pardoned + " punishment(s)"
                : "No punishments found to pardon"
        );
    }
}
