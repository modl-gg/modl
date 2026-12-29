package gg.modl.backend.livemoderation.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.repository.InstanceRepository;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.repository.LiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class WatchServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final UUID STEVE = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final PunishmentIssuer ALICE = PunishmentIssuer.staff("Alice", "staff-alice");

    private final InstanceRepository instance = mock(InstanceRepository.class);
    private final LiveWatchRepository watches = mock(LiveWatchRepository.class);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final MinecraftIssuerAuthorizer authorizer = mock(MinecraftIssuerAuthorizer.class);
    private final IssuerNameResolver names = mock(IssuerNameResolver.class);
    private final LogService audit = mock(LogService.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final Server server = TestServers.server("server", "owner@example.com");
    private WatchService service;

    @BeforeEach
    void setUp() {
        service = new WatchService(instance, watches, players, authorizer, names, audit, new ImmediateUnitOfWork(), clock);
        Player steve = Player.builder()
            .id("p1")
            .minecraftUuid(STEVE)
            .usernames(new ArrayList<>(List.of(new UsernameEntry("Steve", NOW))))
            .build();
        when(players.findByMinecraftUuid(STEVE.toString(), PlayerParts.USERNAMES)).thenReturn(Optional.of(steve));
    }

    @Test
    void aWatchStoresTheExpiryAndIsAudited() {
        WatchEntry entry = service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(24, "  toxic in voice  "));

        ArgumentCaptor<LiveWatchRow> row = ArgumentCaptor.forClass(LiveWatchRow.class);
        verify(watches).put(row.capture());
        assertThat(row.getValue()).isEqualTo(new LiveWatchRow("p1", STEVE.toString(), "toxic in voice", "Alice", NOW,
            NOW.plus(Duration.ofHours(24))));
        assertThat(entry.username()).isEqualTo("Steve");
        verify(audit).recordStaffAction(eq(server), any(), eq("Watched player Steve for 24 hours: toxic in voice"));
    }

    @Test
    void theDurationAndReasonAreChecked() {
        assertThatThrownBy(() -> service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(0, "reason")))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(73, "reason")))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(1, "   ")))
            .isInstanceOf(ValidationException.class);
        verify(watches, never()).put(any());
    }

    @Test
    void theDailyLimitIsCountedPerStaffIdFromStoredAddsSinceTheStartOfTheDay() {
        clock.advance(Duration.ofHours(3));
        Instant dayStart = Instant.parse("2026-12-01T00:00:00Z");
        when(watches.countAddsSince("staff-alice", dayStart)).thenReturn(WatchService.MAX_ADDS_PER_STAFF_PER_DAY - 1);

        service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(1, "reason"));

        verify(watches).recordAdd("staff-alice", clock.instant(), clock.instant().plus(WatchService.QUOTA_RETENTION));
        when(watches.countAddsSince("staff-alice", dayStart)).thenReturn(WatchService.MAX_ADDS_PER_STAFF_PER_DAY);
        assertThatThrownBy(() -> service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(1, "reason")))
            .isInstanceOf(ConflictException.class)
            .extracting("machineCode").isEqualTo(LiveModerationFailures.LIVE_WATCH_LIMIT);
        verify(watches).put(any());
    }

    @Test
    void anAddLocksTheInstanceRowBeforeItCounts() {
        service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(1, "reason"));

        InOrder order = inOrder(instance, watches);
        order.verify(instance).lockForUpdate();
        order.verify(watches).countActive(NOW);
        order.verify(watches).countAddsSince(eq("staff-alice"), any());
        order.verify(watches).put(any());
    }

    @Test
    void theOwnerWithoutAStaffRecordIsLimitedByName() {
        service.addFromPanel(server, PunishmentIssuer.staff("Admin", null), STEVE.toString(), new WatchRequest(1, "reason"));

        verify(watches).countAddsSince(eq("Admin"), any());
        verify(watches).recordAdd(eq("Admin"), any(), any());
    }

    @Test
    void aFullWatchListRefusesNewPlayersButRenewsWatchedOnes() {
        when(watches.countActive(NOW)).thenReturn(WatchService.MAX_WATCHED);

        assertThatThrownBy(() -> service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(1, "reason")))
            .isInstanceOf(ConflictException.class)
            .extracting("machineCode").isEqualTo(LiveModerationFailures.LIVE_WATCH_FULL);
        verify(watches, never()).recordAdd(any(), any(), any());

        when(watches.exists("p1", NOW)).thenReturn(true);
        service.addFromPanel(server, ALICE, STEVE.toString(), new WatchRequest(1, "reason"));
        verify(watches).put(any());
    }

    @Test
    void aMinecraftIssuerNeedsTheWatchPermissionAndTheConsoleIsNamedConsole() {
        service.addFromMinecraft(server, MinecraftIssuer.of(null, true), STEVE.toString(), new WatchRequest(2, "reason"));

        verify(authorizer).requirePermission(eq(server), any(), eq(PermissionService.VOICE_WATCH));
        ArgumentCaptor<LiveWatchRow> row = ArgumentCaptor.forClass(LiveWatchRow.class);
        verify(watches).put(row.capture());
        assertThat(row.getValue().addedBy()).isEqualTo(WatchService.CONSOLE);
    }

    @Test
    void anUnknownPlayerIsNotFound() {
        String unknown = UUID.randomUUID().toString();
        when(players.findByMinecraftUuid(unknown, PlayerParts.USERNAMES)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addFromPanel(server, ALICE, unknown, new WatchRequest(1, "reason")))
            .isInstanceOf(ResourceNotFoundException.class);
        verify(watches, never()).recordAdd(any(), any(), any());
        assertThatThrownBy(() -> service.remove(server, "Alice", unknown)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void removingAWatchIsAudited() {
        when(watches.remove("p1")).thenReturn(true);

        service.remove(server, "Alice", STEVE.toString());

        verify(audit).recordStaffAction(eq(server), any(), eq("Stopped watching player Steve"));
    }
}
