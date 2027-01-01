package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.dto.response.PlayerPunishmentsPage;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.dto.response.PunishmentResponse;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentListCursor;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlayerHistoryServiceTest {
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final Instant NOW = Instant.parse("2026-12-31T12:00:00Z");

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PlayerStatusCalculator calculator = mock(PlayerStatusCalculator.class);
    private final PunishmentQueryService queries = mock(PunishmentQueryService.class);
    private final PlayerHistoryService history =
        new PlayerHistoryService(players, punishments, queries, mock(IssuerNameResolver.class), calculator);

    @BeforeEach
    void setUp() {
        when(players.findIdByMinecraftUuid(PLAYER.toString())).thenReturn(Optional.of("player-id"));
    }

    @Test
    void activePunishmentsComeFirstHoweverOldTheyAre() {
        PlayerPunishmentsPage first = firstPage(punishments(150), index -> index == 0);

        assertThat(first.punishments()).hasSize(100);
        assertThat(first.punishments()).extracting(PunishmentResponse::id).startsWith("P000", "P149", "P148");
    }

    @Test
    void waitingPunishmentsFollowTheActiveOnesAndBothAreCounted() {
        List<Punishment> stored = punishments(150);
        stored.get(3).setStarted(null);

        PlayerPunishmentsPage first = firstPage(stored, index -> index == 0);

        assertThat(first.punishments()).extracting(PunishmentResponse::id).startsWith("P000", "P003", "P149");
        assertThat(history.countCurrent(playerWith(stored))).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 99, 100, 130, 250})
    void everyPunishmentIsReachedHoweverManyAreActive(int active) {
        Set<String> seen = reachable(punishments(250), index -> index < active);

        assertThat(seen).hasSize(250);
    }

    @Test
    void aShortHistoryHasNoFurtherPage() {
        PlayerPunishmentsPage first = firstPage(punishments(100), index -> false);

        assertThat(first.punishments()).hasSize(100);
        assertThat(first.nextCursor()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "_", "x_1", "99999999999999999999_1", "1_x"})
    void aNoteCursorNobodyHandedOutIsRefused(String cursor) {
        assertThatThrownBy(() -> history.notes(server, PLAYER, cursor)).isInstanceOf(ValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "_", "x_1"})
    void aPunishmentCursorNobodyHandedOutIsRefused(String cursor) {
        assertThatThrownBy(() -> history.punishments(server, PLAYER, cursor)).isInstanceOf(ValidationException.class);
    }

    @Test
    void anUnknownPlayerHasNoHistory() {
        when(players.findIdByMinecraftUuid(PLAYER.toString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> history.notes(server, PLAYER, "1_1")).isInstanceOf(ResourceNotFoundException.class);
    }

    private PlayerPunishmentsPage firstPage(List<Punishment> stored, IntPredicate active) {
        when(queries.getPunishmentResponses(eq(server), any())).thenAnswer(call -> {
            List<Punishment> shown = call.getArgument(1);
            return shown.stream().map(PlayerHistoryServiceTest::response).toList();
        });
        when(calculator.isPunishmentActive(any())).thenAnswer(call -> active.test(indexOf(call.getArgument(0))));
        return history.firstPunishments(server, playerWith(stored));
    }

    private Set<String> reachable(List<Punishment> stored, IntPredicate active) {
        when(punishments.findNewestByPlayer(eq("player-id"), any(), eq(101))).thenAnswer(call -> {
            PunishmentListCursor after = call.getArgument(1);
            return stored.stream()
                .filter(punishment -> punishment.getIssued().toEpochMilli() < after.key())
                .sorted(Comparator.comparing(Punishment::getIssued).reversed())
                .limit(101)
                .toList();
        });
        PlayerPunishmentsPage page = firstPage(stored, active);
        Set<String> seen = new LinkedHashSet<>(idsOf(page));
        String cursor = page.nextCursor();
        while (cursor != null) {
            page = history.punishments(server, PLAYER, cursor);
            seen.addAll(idsOf(page));
            cursor = page.nextCursor();
        }
        return seen;
    }

    private static List<String> idsOf(PlayerPunishmentsPage page) {
        return page.punishments().stream().map(PunishmentResponse::id).toList();
    }

    private static List<Punishment> punishments(int count) {
        List<Punishment> punishments = new ArrayList<>();
        IntStream.range(0, count).forEach(index -> {
            Punishment punishment = PunishmentStore.draft("P%03d".formatted(index), 2, null, NOW, null);
            punishment.setIssued(NOW.plusSeconds(index));
            punishments.add(punishment);
        });
        return punishments;
    }

    private static Player playerWith(List<Punishment> stored) {
        return Player.builder().id("player-id").minecraftUuid(PLAYER).punishments(stored).build();
    }

    private static int indexOf(Punishment punishment) {
        return Integer.parseInt(punishment.getId().substring(1));
    }

    private static PunishmentResponse response(Punishment punishment) {
        PunishmentResponse response = mock(PunishmentResponse.class);
        when(response.id()).thenReturn(punishment.getId());
        return response;
    }
}
