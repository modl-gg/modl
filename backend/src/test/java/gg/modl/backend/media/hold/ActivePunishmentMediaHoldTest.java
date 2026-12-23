package gg.modl.backend.media.hold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ActivePunishmentMediaHoldTest {
    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final Server server = TestServers.server("server", "admin@example.com");
    private TicketMediaRepository ticketMedia;
    private PunishmentRepository punishmentRepository;
    private ActivePunishmentMediaHold hold;

    @BeforeEach
    void setUp() {
        ticketMedia = mock(TicketMediaRepository.class);
        punishmentRepository = mock(PunishmentRepository.class);
        hold = new ActivePunishmentMediaHold(ticketMedia, punishmentRepository, new MutableClock(NOW));
    }

    @Test
    void mediaBehindAPunishmentThatIsInForceOrNotYetStartedIsKept() {
        List<String> replayIds = List.of("r-active", "r-expired", "r-unpunished");
        when(ticketMedia.ticketIdsByMediaId(MediaKind.REPLAY, replayIds))
            .thenReturn(Map.of("r-active", Set.of("T-1"), "r-expired", Set.of("T-2"), "r-unpunished", Set.of("T-3")));
        when(punishmentRepository.findTicketIdsHeldByActiveOrUnstarted(Set.of("T-1", "T-2", "T-3"), NOW)).thenReturn(Set.of("T-1"));

        assertThat(hold.held(server, MediaKind.REPLAY, replayIds)).containsExactly("r-active");
    }

    @Test
    void oneActivePunishmentIsEnoughWhenSeveralTicketsShareTheMedia() {
        when(ticketMedia.ticketIdsByMediaId(MediaKind.VOICE, List.of("v"))).thenReturn(Map.of("v", Set.of("T-1", "T-2")));
        when(punishmentRepository.findTicketIdsHeldByActiveOrUnstarted(Set.of("T-1", "T-2"), NOW)).thenReturn(Set.of("T-2"));

        assertThat(hold.held(server, MediaKind.VOICE, List.of("v"))).containsExactly("v");
    }

    @Test
    void mediaWithoutTicketsNeedsNoPunishmentLookup() {
        when(ticketMedia.ticketIdsByMediaId(MediaKind.REPLAY, List.of("r1"))).thenReturn(Map.of());

        assertThat(hold.held(server, MediaKind.REPLAY, List.of("r1"))).isEmpty();
        verifyNoInteractions(punishmentRepository);
    }
}
