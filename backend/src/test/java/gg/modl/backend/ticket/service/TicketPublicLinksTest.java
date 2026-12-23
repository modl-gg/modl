package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketPublicLinksTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private Server server;
    private TicketMediaRepository ticketMedia;
    private TicketPublicLinks links;

    @BeforeEach
    void setUp() {
        InstanceContext instanceContext = mock(InstanceContext.class);
        server = TestServers.server("Server", "owner@example.com");
        when(instanceContext.instance()).thenReturn(server);
        ticketMedia = mock(TicketMediaRepository.class);
        links = new TicketPublicLinks(new PublicUrls(new InstanceProperties(null, null, null, null, null, null), instanceContext, 8080),
            ticketMedia);
    }

    @Test
    void anAttachedReplayFollowsTheCurrentAddress() {
        server.setPublicUrl("http://192.168.1.20:8080");
        Ticket ticket = Ticket.builder().id("T-1").build();

        server.setPublicUrl("https://panel.example.com");

        assertThat(links.replay(ticket, "r-1")).isEqualTo("https://panel.example.com/replay?id=r-1");
    }

    @Test
    void aLegacyLinkIsKeptAsStored() {
        Ticket external = Ticket.builder().id("T-3").replayUrl("https://cdn.example/replay.modlreplay").build();

        assertThat(links.replay(external, null)).isEqualTo("https://cdn.example/replay.modlreplay");
    }

    @Test
    void aTicketWithoutAReplayHasNoReplayLink() {
        assertThat(links.replay(Ticket.builder().id("T-4").build(), null)).isNull();
    }

    @Test
    void theLinksOfManyTicketsAreReadInOneQueryAndSkipVoiceClips() {
        server.setPublicUrl("https://panel.example.com");
        Ticket withReplay = Ticket.builder().id("T-1").build();
        Ticket voiceOnly = Ticket.builder().id("T-2").build();
        Ticket legacy = Ticket.builder().id("T-3").replayUrl("https://cdn.example/old.modlreplay").build();
        List<String> ids = List.of("T-1", "T-2", "T-3");
        when(ticketMedia.listByTickets(ids)).thenReturn(Map.of(
            "T-1", List.of(new TicketMedia("T-1", MediaKind.VOICE, "clip-1", NOW), new TicketMedia("T-1", MediaKind.REPLAY, "r-1", NOW)),
            "T-2", List.of(new TicketMedia("T-2", MediaKind.VOICE, "clip-2", NOW))));

        assertThat(links.replays(List.of(withReplay, voiceOnly, legacy))).isEqualTo(Map.of(
            "T-1", "https://panel.example.com/replay?id=r-1",
            "T-3", "https://cdn.example/old.modlreplay"));
        verify(ticketMedia).listByTickets(ids);
    }
}
