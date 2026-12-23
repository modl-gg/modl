package gg.modl.backend.livemoderation.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.livemoderation.repository.LiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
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

class WatchServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final UUID STEVE = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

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
        service = new WatchService(watches, players, authorizer, names, audit, new ImmediateUnitOfWork(), clock);
        Player steve = Player.builder()
            .id("p1")
            .minecraftUuid(STEVE)
            .usernames(new ArrayList<>(List.of(new UsernameEntry("Steve", NOW))))
            .build();
        when(players.findByMinecraftUuid(STEVE.toString(), PlayerParts.USERNAMES)).thenReturn(Optional.of(steve));
        when(players.findByMinecraftUuid(STEVE.toString())).thenReturn(Optional.of(steve));
    }

    @Test
    void aWatchStoresTheExpiryAndIsAudited() {
        WatchEntry entry = service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(24, "  toxic in voice  "));

        ArgumentCaptor<LiveWatchRow> row = ArgumentCaptor.forClass(LiveWatchRow.class);
        verify(watches).put(row.capture());
        assertThat(row.getValue()).isEqualTo(new LiveWatchRow("p1", STEVE.toString(), "toxic in voice", "Alice", NOW,
            NOW.plus(Duration.ofHours(24))));
        assertThat(entry.username()).isEqualTo("Steve");
        verify(audit).recordStaffAction(eq(server), any(), eq("Watched player Steve for 24 hours"));
    }

    @Test
    void theDurationAndReasonAreChecked() {
        assertThatThrownBy(() -> service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(0, "reason")))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(73, "reason")))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(1, "   ")))
            .isInstanceOf(ValidationException.class);
        verify(watches, never()).put(any());
    }

    @Test
    void eachStaffMemberHasADailyLimitThatResetsTheNextDay() {
        for (int add = 0; add < WatchService.MAX_ADDS_PER_STAFF_PER_DAY; add++) {
            service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(1, "reason"));
        }

        assertThatThrownBy(() -> service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(1, "reason")))
            .isInstanceOf(ConflictException.class);
        service.addFromPanel(server, "Bob", STEVE.toString(), new WatchRequest(1, "reason"));

        clock.advance(Duration.ofDays(1));
        service.addFromPanel(server, "Alice", STEVE.toString(), new WatchRequest(1, "reason"));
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
        when(players.findByMinecraftUuid(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addFromPanel(server, "Alice", unknown, new WatchRequest(1, "reason")))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.remove(server, "Alice", unknown)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void removingAWatchIsAudited() {
        when(watches.remove("p1")).thenReturn(true);

        service.remove(server, "Alice", STEVE.toString());

        verify(audit).recordStaffAction(eq(server), any(), eq("Stopped watching player " + STEVE));
    }
}
