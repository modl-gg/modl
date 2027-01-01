package gg.modl.backend.player.service;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.infrastructure.util.PaginationHelper;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.dto.request.AcknowledgeNotificationsRequest;
import gg.modl.backend.player.dto.request.OnlinePlayerPage;
import gg.modl.backend.player.dto.response.AcknowledgeResult;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.dto.response.OnlinePlayerView;
import gg.modl.backend.player.dto.response.OnlinePlayersResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.player.dto.response.PlayerNoteView;
import gg.modl.backend.player.dto.response.PlayerReportsResult;
import gg.modl.backend.player.notification.WaitingNotifications;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.punishment.dto.response.PardonResult;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.service.MinecraftModification;
import gg.modl.backend.punishment.service.PardonTargets;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.MinecraftPunishmentViews;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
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
    private final MinecraftTicketService minecraftTicketService;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final IssuerNameResolver issuerNameResolver;
    private final MinecraftIssuerAuthorizer issuerAuthorizer;
    private final Clock clock;
    private final MinecraftPunishmentViews punishmentViews;
    private final PlayerNotes playerNotes;
    private final StaffNoteRules staffNoteRules;
    private final PlayerWarnings playerWarnings;
    private final PlayerPresence playerPresence;
    private final WaitingNotifications waitingNotifications;

    private Optional<Player> findPlayerByUuid(String uuid, PlayerParts... parts) {
        return playerRepository.findByMinecraftUuid(UuidUtils.normalize(uuid), parts);
    }

    public void updateServer(Server server, String minecraftUuid, String serverName) {
        playerPresence.moveToServer(server, UuidUtils.normalize(minecraftUuid), serverName);
    }

    public OnlinePlayersResult getOnlinePlayers(Server server, OnlinePlayerPage page) {
        List<Player> found = playerRepository.findOnline(page.afterPlayerId(), page.size() + 1);
        boolean hasMore = found.size() > page.size();
        List<Player> shown = hasMore ? found.subList(0, page.size()) : found;
        Instant now = clock.instant();
        List<OnlinePlayerView> players = shown
            .stream()
            .map(player -> new OnlinePlayerView(
                player.getMinecraftUuid().toString(),
                PlayerDataUtils.extractLatestUsername(player.getUsernames()),
                player.data().lastLogin(),
                player.data().playtimeSecondsAt(now) * MILLIS_PER_SECOND))
            .toList();

        return new OnlinePlayersResult(players, hasMore ? shown.getLast().getId() : null);
    }

    public CreateNoteResult createNote(Server server, String uuid, PlayerNoteKind kind, String text, @Nullable String issuerName,
                                       MinecraftIssuer issuer) {
        issuerAuthorizer.requirePermission(server, issuer, PlayerNotePermission.requiredFor(kind));
        staffNoteRules.requireText(text);
        Player player = findPlayerByUuid(uuid).orElse(null);
        if (player == null) {
            return new CreateNoteResult.NotFound("Player not found");
        }
        String staffId = issuer.staffId();
        if (staffId != null) {
            staffNoteRules.countAgainstLimit(server, staffId);
        }

        NoteEntry note = NoteEntry.builder()
            .id(EntityIds.next())
            .text(text)
            .kind(kind)
            .date(clock.instant())
            .issuerName(issuer.isConsole() ? issuerName : null)
            .issuerId(staffId)
            .build();
        switch (kind) {
            case NOTE -> playerNotes.add(server, player, note);
            case WARNING -> playerWarnings.issue(server, player, note);
        }

        return new CreateNoteResult.Created("Note added");
    }

    public AcknowledgeResult acknowledgeNotifications(Server server, AcknowledgeNotificationsRequest request) {
        return acknowledgeNotifications(server, request.playerUuid(), request.notificationIds());
    }

    public AcknowledgeResult acknowledgeNotifications(Server server, String playerUuid, List<String> notificationIds) {
        Player player = findPlayerByUuid(playerUuid).orElse(null);
        if (player == null) {
            return new AcknowledgeResult("No player found, nothing to acknowledge");
        }

        int acknowledged = waitingNotifications.acknowledge(player.getId(), notificationIds);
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
            .map(punishmentViews.forRequest(types, resolvedIssuers))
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
        List<PlayerNoteView> notes = issuerNameResolver.withIssuerNames(server, result.items())
            .stream()
            .map(PlayerNoteView::of)
            .toList();

        return new PaginatedNotesResult.Found(notes, result.totalCount(), result.page(), result.hasMore());
    }

    public PlayerReportsResult getPlayerReports(Server server, String uuid) {
        return new PlayerReportsResult(
            minecraftTicketService.reportsAgainst(uuid, REPORT_LIMIT));
    }

    public PardonResult pardonPlayer(Server server, String playerName, @Nullable String punishmentType,
                                     @Nullable String issuerName, MinecraftIssuer issuer, @Nullable String reason) {
        issuerAuthorizer.requirePermission(server, issuer, MinecraftModification.PARDON.permission());
        Player player = playerService.findBestByUsername(playerName, PlayerParts.PUNISHMENTS).orElse(null);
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
