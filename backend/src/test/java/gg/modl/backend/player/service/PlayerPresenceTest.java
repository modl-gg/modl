package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.repository.LoginRecord;
import gg.modl.backend.player.repository.LoginUpdate;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.player.repository.SessionReport;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelResource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class PlayerPresenceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final String PLAYER_ID = "player0000000001";
    private static final String UUID_TEXT = "11111111-2222-3333-4444-555555555555";

    private final Server server = TestServers.server("server", "admin@example.com");
    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
    private final PlayerPresence presence = new PlayerPresence(unitOfWork, players, realtime);

    @Test
    void aLoginRefreshesThePlayerWindowOnlyAfterItCommits() {
        when(players.recordLogin(any())).thenReturn(new LoginRecord(PLAYER_ID, false));
        List<Boolean> publishedInsideTheUnit = new ArrayList<>();
        doAnswer(invocation -> {
            publishedInsideTheUnit.add(unitOfWork.insideWrite());
            return null;
        }).when(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, UUID_TEXT);

        LoginRecord record = presence.recordLogin(server, login());

        assertThat(record.playerId()).isEqualTo(PLAYER_ID);
        assertThat(publishedInsideTheUnit).containsExactly(false);
    }

    @Test
    void aLoginThatFailsRefreshesNothing() {
        when(players.recordLogin(any())).thenThrow(new IllegalStateException("database down"));

        assertThatThrownBy(() -> presence.recordLogin(server, login())).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(realtime);
    }

    @Test
    void aWithdrawnLoginRefreshesThePlayerWindow() {
        when(players.withdrawRefusedLogin(PLAYER_ID, NOW)).thenReturn(true);

        presence.withdrawRefusedLogin(server, PLAYER_ID, UUID_TEXT, NOW);

        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, UUID_TEXT);
    }

    @Test
    void aDisconnectRefreshesThePlayerWindowOnlyWhenASessionEnded() {
        when(players.markOffline(UUID_TEXT, null, NOW)).thenReturn(true);
        presence.markOffline(server, UUID_TEXT, null, NOW);
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, UUID_TEXT);

        String alreadyOffline = UUID.randomUUID().toString();
        presence.markOffline(server, alreadyOffline, null, NOW);
        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, alreadyOffline);
    }

    @Test
    void aServerSwitchRefreshesThePlayerWindow() {
        when(players.updateLastServer(UUID_TEXT, "survival")).thenReturn(true);

        presence.moveToServer(server, UUID_TEXT, "survival");

        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, UUID_TEXT);
    }

    @Test
    void playersWhoseSessionChangedAreRefreshedOneByOneUpToTheLimit() {
        Set<String> changed = uuids(PlayerPresence.SCOPED_INVALIDATION_LIMIT);
        SessionReport report = report(Set.of(), "lobby");
        when(players.hasSessionChanges(report)).thenReturn(true);
        when(players.reconcileSessions(report)).thenReturn(changed);

        presence.reconcile(server, Set.of(), "lobby", NOW);

        changed.forEach(uuid -> verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, uuid));
        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS);
    }

    @Test
    void manyChangedSessionsRefreshEveryPlayerViewOnce() {
        Set<String> changed = uuids(PlayerPresence.SCOPED_INVALIDATION_LIMIT + 1);
        SessionReport report = report(Set.of(), null);
        when(players.hasSessionChanges(report)).thenReturn(true);
        when(players.reconcileSessions(report)).thenReturn(changed);

        presence.reconcile(server, Set.of(), " ", NOW);

        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS);
        verify(realtime, never()).invalidatePanel(eq(server), eq(PanelResource.PANEL_RESOURCE_PLAYERS), anyString());
    }

    @Test
    void aReportSettlesOnlySessionsOlderThanTheSettlingWindow() {
        String present = UUID.randomUUID().toString();

        presence.reconcile(server, Set.of(present), "proxy", NOW);

        verify(players).hasSessionChanges(new SessionReport(Set.of(present), "proxy", NOW.minus(PlayerPresence.SETTLING), NOW));
    }

    @Test
    void sessionsAnotherRequestAlreadySettledRefreshNothing() {
        SessionReport report = report(Set.of(), "lobby");
        when(players.hasSessionChanges(report)).thenReturn(true);
        when(players.reconcileSessions(report)).thenReturn(Set.of());

        presence.reconcile(server, Set.of(), "lobby", NOW);

        verify(players).reconcileSessions(report);
        verifyNoInteractions(realtime);
    }

    @Test
    void aReportThatChangesNothingTakesNoWriterAndRefreshesNothing() {
        String stays = UUID.randomUUID().toString();
        when(players.hasSessionChanges(report(Set.of(stays), "lobby"))).thenReturn(false);

        presence.reconcile(server, Set.of(stays), "lobby", NOW);

        assertThat(unitOfWork.writes()).isZero();
        verify(players, never()).reconcileSessions(any());
        verifyNoInteractions(realtime);
    }

    private static SessionReport report(Set<String> present, @Nullable String serverName) {
        return new SessionReport(present, serverName, NOW.minus(PlayerPresence.SETTLING), NOW);
    }

    private static LoginUpdate login() {
        return new LoginUpdate(UUID_TEXT, "Steve", null, null, "lobby", null, NOW, Presence.OPEN);
    }

    private static Set<String> uuids(int count) {
        return IntStream.range(0, count)
            .mapToObj(index -> UUID.randomUUID().toString())
            .collect(Collectors.toCollection(HashSet::new));
    }
}
