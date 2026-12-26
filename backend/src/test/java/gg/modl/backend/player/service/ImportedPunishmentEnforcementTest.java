package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentData;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.repository.ImportedPunishment;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ImportedPunishmentEnforcementTest {
    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");
    private static final String ONLINE = "11111111-2222-3333-4444-555555555555";
    private static final String OFFLINE = "66666666-7777-8888-9999-000000000000";

    private final Server server = TestServers.server("server", "admin@example.com");
    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
    private final ImportedPunishmentEnforcement enforcement = new ImportedPunishmentEnforcement(unitOfWork, players, punishments,
        new PlayerStatusCalculator(mock(PunishmentTypeService.class), mock(OffenderThresholdSettingsService.class),
            Clock.fixed(NOW, ZoneOffset.UTC)),
        realtime);

    @Test
    void theImportedBansAndMutesInForceOfOnlinePlayersArePushedOnceTheUnitCommits() {
        when(players.findAllOnlineUuids()).thenReturn(Set.of(ONLINE));
        PunishmentRecord ban = record("ban", 2, ResolvedCategory.BAN, null, NOW.minus(Duration.ofDays(30)));
        PunishmentRecord mute = record("mute", 1, ResolvedCategory.MUTE, Duration.ofDays(1).toMillis(), NOW.minusSeconds(60));
        PunishmentRecord expired = record("expired", 2, ResolvedCategory.BAN, Duration.ofDays(1).toMillis(),
            NOW.minus(Duration.ofDays(10)));
        PunishmentRecord warning = record("warning", 6, ResolvedCategory.NONE, null, NOW.minusSeconds(60));
        when(punishments.findByIds(List.of("ban", "mute", "expired", "warning"))).thenReturn(List.of(ban, mute, expired, warning));

        unitOfWork.write(() -> {
            enforcement.enforceAfterCommit(server, List.of(imported(ONLINE, "ban"), imported(ONLINE, "mute"),
                imported(ONLINE, "expired"), imported(ONLINE, "warning"), imported(OFFLINE, "offline-ban")));
            verifyNoInteractions(players, punishments, realtime);
        });

        ArgumentCaptor<List<PunishmentRecord>> pushed = ArgumentCaptor.captor();
        verify(realtime).punishmentsTookEffect(eq(server), pushed.capture());
        assertThat(pushed.getValue()).containsExactly(ban, mute);
    }

    @Test
    void nothingIsReadOrPushedWhenNoImportedPlayerIsOnline() {
        when(players.findAllOnlineUuids()).thenReturn(Set.of(ONLINE));

        unitOfWork.write(() -> enforcement.enforceAfterCommit(server, List.of(imported(OFFLINE, "offline-ban"))));

        verify(punishments, never()).findByIds(anyList());
        verify(realtime, never()).punishmentsTookEffect(any(), anyList());
    }

    @Test
    void aUnitWithoutPunishmentsLooksUpNothing() {
        unitOfWork.write(() -> enforcement.enforceAfterCommit(server, List.of()));

        verifyNoInteractions(players, punishments, realtime);
    }

    @Test
    void aUnitThatFailsPushesNothing() {
        assertThatThrownBy(() -> unitOfWork.write(() -> {
            enforcement.enforceAfterCommit(server, List.of(imported(ONLINE, "ban")));
            throw new IllegalStateException("rolled back");
        })).hasMessage("rolled back");

        verifyNoInteractions(players, punishments, realtime);
    }

    private static ImportedPunishment imported(String uuid, String id) {
        return new ImportedPunishment(uuid, id);
    }

    private static PunishmentRecord record(String id, int ordinal, ResolvedCategory category, @Nullable Long duration,
                                           Instant started) {
        Map<String, Object> data = new HashMap<>();
        data.put(PunishmentData.ENFORCEMENT_CATEGORY, category.name());
        if (duration != null) {
            data.put(PunishmentData.DURATION, duration);
        }
        Punishment punishment = new Punishment(id, ordinal, "Console", null, PunishmentIssuerKind.CONSOLE, started, started,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), data);
        return new PunishmentRecord("player", ONLINE, "LbKickA", punishment, 1);
    }
}
