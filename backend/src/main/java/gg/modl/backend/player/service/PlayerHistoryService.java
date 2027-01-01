package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.dto.response.PlayerNotesPage;
import gg.modl.backend.player.dto.response.PlayerPunishmentsPage;
import gg.modl.backend.player.repository.PlayerNoteCursor;
import gg.modl.backend.player.repository.PlayerNotePage;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentListCursor;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerHistoryService {
    static final int PAGE_SIZE = 100;
    private static final Comparator<Punishment> NEWEST_FIRST =
        Comparator.comparing(Punishment::getIssued).thenComparing(Punishment::getId).reversed();

    private final PlayerRepository playerRepository;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentQueryService punishmentQueryService;
    private final IssuerNameResolver issuerNameResolver;
    private final PlayerStatusCalculator statusCalculator;

    public PlayerNotesPage notes(Server server, UUID minecraftUuid, String cursor) {
        return notes(server, playerIdOf(minecraftUuid), PlayerHistoryCursors.note(cursor));
    }

    public PlayerPunishmentsPage punishments(Server server, UUID minecraftUuid, String cursor) {
        List<Punishment> found = punishmentRepository.findNewestByPlayer(
            playerIdOf(minecraftUuid), PlayerHistoryCursors.punishment(cursor), PAGE_SIZE + 1);
        List<Punishment> shown = found.size() > PAGE_SIZE ? found.subList(0, PAGE_SIZE) : found;
        String next = found.size() > PAGE_SIZE ? cursorAfter(shown.getLast()) : null;
        return new PlayerPunishmentsPage(punishmentQueryService.getPunishmentResponses(server, shown), next);
    }

    PlayerNotesPage firstNotes(Server server, Player player) {
        return notes(server, player.getId(), null);
    }

    PlayerPunishmentsPage firstPunishments(Server server, Player player) {
        List<Punishment> all = player.getPunishments();
        List<Punishment> shown = all.stream()
            .sorted(Comparator.comparing(this::standing).thenComparing(NEWEST_FIRST))
            .limit(PAGE_SIZE)
            .toList();
        return new PlayerPunishmentsPage(punishmentQueryService.getPunishmentResponses(server, shown),
            shown.size() < all.size() ? cursorAfterFirst(shown.getLast()) : null);
    }

    int countCurrent(Player player) {
        return (int) player.getPunishments().stream().filter(punishment -> standing(punishment) != Standing.PAST).count();
    }

    private String cursorAfterFirst(Punishment last) {
        return standing(last) == Standing.PAST ? cursorAfter(last) : PlayerHistoryCursors.encode(PlayerHistoryCursors.NEWEST_PUNISHMENT);
    }

    private Standing standing(Punishment punishment) {
        if (statusCalculator.isPunishmentActive(punishment)) {
            return Standing.ACTIVE;
        }
        return punishment.getStarted() == null && !punishment.hasEndedEnforcement() ? Standing.WAITING : Standing.PAST;
    }

    private PlayerNotesPage notes(Server server, String playerId, @Nullable PlayerNoteCursor after) {
        PlayerNotePage page = playerRepository.newestNotes(playerId, after, PAGE_SIZE);
        PlayerNoteCursor next = page.next();
        return new PlayerNotesPage(issuerNameResolver.withIssuerNames(server, page.notes()),
            next == null ? null : PlayerHistoryCursors.encode(next));
    }

    private static String cursorAfter(Punishment last) {
        return PlayerHistoryCursors.encode(new PunishmentListCursor(last.getIssued().toEpochMilli(), last.getId()));
    }

    private String playerIdOf(UUID minecraftUuid) {
        return playerRepository.findIdByMinecraftUuid(minecraftUuid.toString())
            .orElseThrow(() -> new ResourceNotFoundException("Player not found"));
    }

    private enum Standing {
        ACTIVE, WAITING, PAST
    }
}
