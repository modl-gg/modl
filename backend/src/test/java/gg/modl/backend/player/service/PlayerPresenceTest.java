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
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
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
import org.junit.jupiter.api.Test;

class PlayerPresenceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final String PLAYER_ID = "player0000000001";
    private static final String UUID_TEXT = "11111111-2222-3333-4444-555555555555";

    private final Server server = TestServers.server("server", "admin@example.com");
    private final DirectUnitOfWork unitOfWork = new DirectUnitOfWork();
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
    private final PlayerPresence presence = new PlayerPresence(unitOfWork, players, realtime);

    @Test
    void aLoginRefreshesThePlayerWindowOnlyAfterItCommits() {
        when(players.recordLogin(any())).thenReturn(new LoginRecord(PLAYER_ID, false));
        List<Boolean> publishedInsideTheUnit = new ArrayList<>();
        doAnswer(invocation -> {
            publishedInsideTheUnit.add(unitOfWork.inWrite());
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
        when(players.markOffline(UUID_TEXT, NOW)).thenReturn(true);
        presence.markOffline(server, UUID_TEXT, NOW);
        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, UUID_TEXT);

        String alreadyOffline = UUID.randomUUID().toString();
        presence.markOffline(server, alreadyOffline, NOW);
        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, alreadyOffline);
    }

    @Test
    void aServerSwitchRefreshesThePlayerWindow() {
        when(players.updateLastServer(UUID_TEXT, "survival")).thenReturn(true);

        presence.moveToServer(server, UUID_TEXT, "survival");

        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, UUID_TEXT);
    }

    @Test
    void absentPlayersAreRefreshedOneByOneUpToTheLimit() {
        Set<String> absent = uuids(PlayerPresence.SCOPED_INVALIDATION_LIMIT);
        when(players.findOnlineUuids("lobby")).thenReturn(absent);
        when(players.markOfflineAll(absent, NOW)).thenReturn(absent.size());

        presence.markAbsentOffline(server, Set.of(), "lobby", NOW);

        absent.forEach(uuid -> verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS, uuid));
        verify(realtime, never()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS);
    }

    @Test
    void manyAbsentPlayersRefreshEveryPlayerViewOnce() {
        Set<String> absent = uuids(PlayerPresence.SCOPED_INVALIDATION_LIMIT + 1);
        when(players.findOnlineUuids(null)).thenReturn(absent);
        when(players.markOfflineAll(absent, NOW)).thenReturn(absent.size());

        presence.markAbsentOffline(server, Set.of(), " ", NOW);

        verify(realtime).invalidatePanel(server, PanelResource.PANEL_RESOURCE_PLAYERS);
        verify(realtime, never()).invalidatePanel(eq(server), eq(PanelResource.PANEL_RESOURCE_PLAYERS), anyString());
    }

    @Test
    void absentPlayersThatAnotherRequestAlreadyMarkedOfflineRefreshNothing() {
        String left = UUID.randomUUID().toString();
        when(players.findOnlineUuids("lobby")).thenReturn(Set.of(left));

        presence.markAbsentOffline(server, Set.of(), "lobby", NOW);

        verify(players).markOfflineAll(Set.of(left), NOW);
        verifyNoInteractions(realtime);
    }

    @Test
    void nobodyAbsentTakesNoWriterAndRefreshesNothing() {
        String stays = UUID.randomUUID().toString();
        when(players.findOnlineUuids("lobby")).thenReturn(Set.of(stays));

        presence.markAbsentOffline(server, Set.of(stays), "lobby", NOW);

        assertThat(unitOfWork.committedWrites()).isZero();
        verifyNoInteractions(realtime);
    }

    private static LoginUpdate login() {
        return new LoginUpdate(UUID_TEXT, "Steve", null, null, "lobby", null, NOW);
    }

    private static Set<String> uuids(int count) {
        return IntStream.range(0, count)
            .mapToObj(index -> UUID.randomUUID().toString())
            .collect(Collectors.toCollection(HashSet::new));
    }
}
