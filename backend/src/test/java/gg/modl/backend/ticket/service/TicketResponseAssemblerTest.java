package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.backend.SwitchableStorageFixtures;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.backend.ticket.media.TicketMediaRepository;
import gg.modl.backend.ticket.media.TicketMediaViews;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TicketResponseAssemblerTest {
    private static final String KEY = "modl_instance/tickets/T-1/abc-shot.png";
    private static final String FORMER_BASE = "https://old.example.com/media";
    private static final String FORMER_LINK = FORMER_BASE + "/" + KEY;
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @TempDir
    Path root;

    @Test
    void storageLinksStoredWithAnOldOriginAreServedThroughTheStorageRoute() {
        StoredMediaLinks links = new StoredMediaLinks(SwitchableStorageFixtures.recognizingFormerBases(
            SwitchableStorageFixtures.stable(StorageType.LOCAL,
                new LocalObjectStorage(root, new UploadSigner(() -> "signing-key"), Clock.systemUTC())),
            List.of(FORMER_BASE)));
        TicketResponseAssembler assembler = new TicketResponseAssembler(mock(StaffRepository.class),
            mock(TicketPublicLinks.class), links,
            new TicketMediaViews(mock(TicketMediaRepository.class), List.of()), tickets -> Set.of());
        Map<String, Object> attachment = new LinkedHashMap<>();
        attachment.put("url", FORMER_LINK);
        attachment.put("name", "shot.png");
        Ticket ticket = Ticket.builder()
            .id("SUPPORT-1")
            .type(TicketCategory.SUPPORT)
            .status(TicketStatus.OPEN).created(NOW)
            .replies(new ArrayList<>(List.of(TicketReply.builder()
                .name("Steve")
                .content("![shot](" + FORMER_LINK + ")")
                .attachments(new ArrayList<>(List.of(attachment)))
                .build())))
            .notes(new ArrayList<>(List.of(TicketNote.builder()
                .text(FORMER_LINK)
                .attachments(new ArrayList<>(List.of(attachment)))
                .date(NOW)
                .build())))
            .formData(new LinkedHashMap<>(Map.of("evidence", FORMER_LINK)))
            .build();

        TicketResponse response = assembler.toTicketResponse(TestServers.server("server", "admin@example.com"), ticket);

        TicketReply reply = response.messages().getFirst();
        assertThat(reply.getContent()).isEqualTo("![shot](" + StoredObjectRoute.of(KEY) + ")");
        assertThat(reply.getAttachments()).containsExactly(Map.of("url", StoredObjectRoute.of(KEY), "name", "shot.png"));
        TicketNote note = response.notes().getFirst();
        assertThat(note.getText()).isEqualTo(StoredObjectRoute.of(KEY));
        assertThat(note.getAttachments()).containsExactly(Map.of("url", StoredObjectRoute.of(KEY), "name", "shot.png"));
        assertThat(response.formData()).containsEntry("evidence", StoredObjectRoute.of(KEY));
    }

    @Test
    void onlyATicketAPlayerCanOpenCarriesAPublicLink() {
        Ticket ticket = Ticket.builder().id("CHAT-1").type(TicketCategory.CHAT).status(TicketStatus.OPEN).created(NOW).build();
        TicketPublicLinks publicLinks = mock(TicketPublicLinks.class);
        when(publicLinks.of(ticket)).thenReturn("https://panel.example.com/ticket/CHAT-1");

        assertThat(publicUrlOf(ticket, publicLinks, Set.of())).isEqualTo("https://panel.example.com/ticket/CHAT-1");
        assertThat(publicUrlOf(ticket, publicLinks, Set.of("CHAT-1"))).isNull();
    }

    @Test
    void automodTicketsAndTicketsAServerFiledWithoutAPlayerAreAutomated() {
        TicketPublicLinks publicLinks = mock(TicketPublicLinks.class);
        Ticket website = Ticket.builder().id("PLAYER-1").type(TicketCategory.PLAYER).status(TicketStatus.OPEN).created(NOW).build();
        Ticket anticheat = Ticket.builder().id("PLAYER-2").type(TicketCategory.PLAYER).status(TicketStatus.OPEN).created(NOW)
            .data(Map.of(Ticket.AUTOMATED_SOURCE, "Anticheat")).build();

        assertThat(responseOf(website, publicLinks, Set.of()).automated()).isFalse();
        assertThat(responseOf(website, publicLinks, Set.of("PLAYER-1")).automated()).isTrue();
        assertThat(responseOf(anticheat, publicLinks, Set.of()).automated()).isTrue();
        assertThat(responseOf(anticheat, publicLinks, Set.of()).automod()).isFalse();
    }

    @Test
    void aPlayersMessagesShowTheHeadOfWhoeverOpenedTheTicket() {
        String uuid = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
        String head = "https://mc-heads.net/avatar/" + uuid + "/32";
        List<TicketReply> replies = List.of(
            TicketReply.builder().name("Notch").type("player").content("let me back in").build(),
            TicketReply.builder().name("Notch").type("user").avatar("https://old.example.com/face.png").content("hi").build(),
            TicketReply.builder().name("Admin").type("staff").staff(true).content("hello").build(),
            TicketReply.builder().name("System").type("system").content("closed").build());
        Ticket.TicketBuilder ticket = Ticket.builder().id("APPEAL-1").type(TicketCategory.APPEAL).status(TicketStatus.OPEN)
            .created(NOW).replies(replies);

        assertThat(avatarsOf(ticket.creatorUuid(uuid).build()))
            .containsExactly(head, head, null, null);
        assertThat(avatarsOf(ticket.creatorUuid(null).build())).containsOnlyNulls();
    }

    private static List<String> avatarsOf(Ticket ticket) {
        return responseOf(ticket, mock(TicketPublicLinks.class), Set.of()).messages().stream().map(TicketReply::getAvatar).toList();
    }

    private static String publicUrlOf(Ticket ticket, TicketPublicLinks publicLinks, Set<String> automodTickets) {
        return responseOf(ticket, publicLinks, automodTickets).publicUrl();
    }

    private static TicketResponse responseOf(Ticket ticket, TicketPublicLinks publicLinks, Set<String> automodTickets) {
        TicketResponseAssembler assembler = new TicketResponseAssembler(mock(StaffRepository.class), publicLinks,
            mock(StoredMediaLinks.class), new TicketMediaViews(mock(TicketMediaRepository.class), List.of()), tickets -> automodTickets);
        return assembler.toTicketResponse(TestServers.server("server", "admin@example.com"), ticket);
    }
}
