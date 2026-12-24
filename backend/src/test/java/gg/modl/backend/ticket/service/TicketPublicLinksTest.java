package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketPublicLinksTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String TARGET = "00000000-0000-4000-8000-000000000001";

    private final Map<String, AttachCandidate> replays = Map.of(
        "r-1", replay("r-1", MediaStatus.COMPLETE),
        "r-failed", replay("r-failed", MediaStatus.FAILED));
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
            new TicketMediaViews(ticketMedia, List.of(new FakeReplays(replays), new UnreadVoiceClips())));
    }

    @Test
    void anAttachedReplayFollowsTheCurrentAddress() {
        server.setPublicUrl("http://192.168.1.20:8080");
        Ticket ticket = Ticket.builder().id("T-1").build();

        server.setPublicUrl("https://panel.example.com");

        assertThat(links.replay(ticket, List.of(view("r-1", MediaStatus.COMPLETE)))).isEqualTo("https://panel.example.com/replay?id=r-1");
    }

    @Test
    void aLegacyLinkIsKeptAsStored() {
        Ticket external = Ticket.builder().id("T-3").replayUrl("https://cdn.example/replay.modlreplay").build();

        assertThat(links.replay(external, List.of())).isEqualTo("https://cdn.example/replay.modlreplay");
    }

    @Test
    void aTicketWithoutAReplayHasNoReplayLink() {
        assertThat(links.replay(Ticket.builder().id("T-4").build(), List.of())).isNull();
        assertThat(links.replay(Ticket.builder().id("T-5").build(), List.of(view("r-failed", MediaStatus.FAILED)))).isNull();
    }

    @Test
    void onlyATicketSomeoneCanOpenHasAPublicLink() {
        server.setPublicUrl("https://panel.example.com");
        Ticket website = Ticket.builder().id("T-6").publicAccessKey("key").build();
        Ticket automated = Ticket.builder().id("T-7").publicAccessKey("key")
            .data(Map.of(Ticket.AUTOMATED_SOURCE, "Anti-cheat")).build();

        assertThat(links.of(website)).startsWith("https://panel.example.com/ticket/T-6");
        assertThat(links.path(website)).startsWith("/ticket/T-6");
        assertThat(links.of(automated)).isNull();
        assertThat(links.path(automated)).isNull();
    }

    @Test
    void theLinksOfManyTicketsAreReadInOneQueryWithoutLoadingVoiceClipsAndSkipUnusableReplays() {
        server.setPublicUrl("https://panel.example.com");
        Ticket withReplay = Ticket.builder().id("T-1").build();
        Ticket voiceOnly = Ticket.builder().id("T-2").build();
        Ticket legacy = Ticket.builder().id("T-3").replayUrl("https://cdn.example/old.modlreplay").build();
        Ticket failed = Ticket.builder().id("T-4").build();
        Ticket missing = Ticket.builder().id("T-5").build();
        List<String> ids = List.of("T-1", "T-2", "T-3", "T-4", "T-5");
        when(ticketMedia.listByTickets(ids, EnumSet.of(MediaKind.REPLAY))).thenReturn(Map.of(
            "T-1", List.of(new TicketMedia("T-1", MediaKind.REPLAY, "r-1", NOW)),
            "T-4", List.of(new TicketMedia("T-4", MediaKind.REPLAY, "r-failed", NOW)),
            "T-5", List.of(new TicketMedia("T-5", MediaKind.REPLAY, "r-gone", NOW))));

        assertThat(links.replays(List.of(withReplay, voiceOnly, legacy, failed, missing))).isEqualTo(Map.of(
            "T-1", "https://panel.example.com/replay?id=r-1",
            "T-3", "https://cdn.example/old.modlreplay"));
        verify(ticketMedia).listByTickets(ids, EnumSet.of(MediaKind.REPLAY));
    }

    private static AttachCandidate replay(String id, MediaStatus status) {
        return new AttachCandidate(id, status, TARGET, new AttachCandidate.Unrecorded(),
            new AttachCandidate.Summary("Target", 2_000, 1, NOW));
    }

    private static TicketMediaView view(String id, MediaStatus status) {
        return new TicketMediaView(MediaKind.REPLAY, id, status, "Target", 2_000, 1, NOW);
    }

    private record UnreadVoiceClips() implements AttachableMedia {
        @Override
        public MediaKind kind() {
            return MediaKind.VOICE;
        }

        @Override
        public Optional<AttachCandidate> find(String mediaId) {
            throw new AssertionError("a replay link loaded a voice clip");
        }

        @Override
        public List<AttachCandidate> findAll(Collection<String> mediaIds) {
            throw new AssertionError("a replay link loaded voice clips");
        }
    }

    private record FakeReplays(Map<String, AttachCandidate> replays) implements AttachableMedia {
        @Override
        public MediaKind kind() {
            return MediaKind.REPLAY;
        }

        @Override
        public Optional<AttachCandidate> find(String mediaId) {
            return Optional.ofNullable(replays.get(mediaId));
        }

        @Override
        public List<AttachCandidate> findAll(Collection<String> mediaIds) {
            return mediaIds.stream().map(replays::get).filter(Objects::nonNull).toList();
        }
    }
}
