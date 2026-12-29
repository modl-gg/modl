package gg.modl.backend.player.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.proto.fixtures.NoticeFields;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SyncStaffEventServiceTest {
    private static final Instant LAST_SYNC = Instant.parse("2026-11-20T10:00:00Z");

    private final Server server = TestServers.server("server", "admin@example.com");
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PublicUrls urls = mock(PublicUrls.class);
    private SyncStaffEventService service;

    @BeforeEach
    void setUp() {
        when(urls.staffTicket(any())).thenAnswer(invocation -> "https://panel.example.com/panel/tickets/" + invocation.getArgument(0));
        when(tickets.findNewestCreatedSince(any(), anyInt())).thenReturn(List.of());
        when(punishments.findRecent(any(), anyInt())).thenReturn(List.of());
        StaffNotices notices = new StaffNotices(Clock.systemUTC(), urls, mock(PlayerStatusCalculator.class));
        service = new SyncStaffEventService(tickets, punishments, mock(IssuerNameResolver.class), notices);
    }

    @Test
    void aReportCarriesTheSameNoticeAsTheRealtimePush() {
        Ticket report = ticket("CHAT-1", TicketCategory.CHAT).reportedPlayer("Steve").build();
        when(tickets.findNewestCreatedSince(any(), anyInt())).thenReturn(List.of(report));
        when(tickets.firstReplies(List.of("CHAT-1"))).thenReturn(Map.of("CHAT-1",
            TicketReply.builder().id("r1").content("**spam** in chat").created(LAST_SYNC).build()));

        StaffNoticeView notice = onlyNotice(List.of());

        assertThat(notice.id()).isEqualTo("ticket_CHAT-1");
        assertThat(notice.type()).isEqualTo(StaffNoticeType.TICKET_CREATED);
        assertThat(notice.message()).isEqualTo("Alex: reported Steve (Chat)");
        assertThat(notice.data()).isEqualTo(Map.of(
            "ticketId", "CHAT-1",
            "creatorName", "Alex",
            "subject", "Chat Report",
            "firstReplyContent", "spam in chat",
            "ticketUrl", "https://panel.example.com/panel/tickets/CHAT-1",
            "ticketType", "chat",
            "reportedPlayer", "Steve",
            "category", "chat"));
    }

    @Test
    void aReportFromANamedServerCarriesEveryFieldThePluginReads() {
        Ticket report = ticket("PLAYER-1", TicketCategory.PLAYER).reportedPlayer("Steve")
            .data(new HashMap<>(Map.of("createdServer", "lobby"))).build();
        when(tickets.findNewestCreatedSince(any(), anyInt())).thenReturn(List.of(report));

        StaffNoticeView notice = onlyNotice(List.of());

        assertThat(notice.message()).isEqualTo("Alex on lobby: reported Steve (Gameplay)");
        assertThat(notice.data()).containsEntry("createdServer", "lobby");
        assertThat(notice.data().keySet())
            .containsExactlyInAnyOrderElementsOf(NoticeFields.staffNotice(StaffNoticeType.TICKET_CREATED.name()));
    }

    @Test
    void aStaffApplicationIsNotAnnouncedInGame() {
        when(tickets.findNewestCreatedSince(any(), anyInt()))
            .thenReturn(List.of(ticket("STAFF-1", TicketCategory.APPLICATION).build()));

        assertThat(service.collectStaffEvents(server, LAST_SYNC, types(), List.of())).isEmpty();
    }

    @Test
    void onlyPardonsSinceTheLastSyncAreAnnounced() {
        SyncPunishmentEntry pardonedBefore = pardoned("OLD", LAST_SYNC.minusSeconds(60));
        SyncPunishmentEntry pardonedSince = pardoned("NEW", LAST_SYNC.plusSeconds(60));

        StaffNoticeView notice = onlyNotice(List.of(pardonedBefore, pardonedSince));

        assertThat(notice.id()).isEqualTo("pardon_NEW");
        assertThat(notice.message()).isEqualTo("Admin: pardoned Steve's Manual Ban");
    }

    @Test
    void aPardonAtTheLastSyncIsAnnounced() {
        StaffNoticeView notice = onlyNotice(List.of(pardoned("EDGE", LAST_SYNC)));

        assertThat(notice.id()).isEqualTo("pardon_EDGE");
    }

    @Test
    void aPunishmentIssuedAtTheLastSyncIsAnnounced() {
        when(punishments.findRecent(LAST_SYNC, 50)).thenReturn(List.of(issued("EDGE", LAST_SYNC)));

        StaffNoticeView notice = onlyNotice(List.of());

        assertThat(notice.id()).isEqualTo("punishment_EDGE");
    }

    @Test
    void noticesComeOutOldestFirst() {
        when(tickets.findNewestCreatedSince(LAST_SYNC, 20)).thenReturn(List.of(
            ticket("SUPPORT-2", TicketCategory.SUPPORT).created(LAST_SYNC.plusSeconds(20)).build(),
            ticket("SUPPORT-1", TicketCategory.SUPPORT).created(LAST_SYNC.plusSeconds(10)).build()));
        when(punishments.findRecent(LAST_SYNC, 50)).thenReturn(List.of(
            issued("NEWER", LAST_SYNC.plusSeconds(20)),
            issued("OLDER", LAST_SYNC.plusSeconds(10))));

        List<StaffNoticeView> notices = service.collectStaffEvents(server, LAST_SYNC, types(), List.of());

        assertThat(notices).extracting(StaffNoticeView::id)
            .containsExactly("ticket_SUPPORT-1", "ticket_SUPPORT-2", "punishment_OLDER", "punishment_NEWER");
    }

    @Test
    void aTicketReadFailureFailsTheSync() {
        when(tickets.findNewestCreatedSince(any(), anyInt())).thenThrow(new DataAccessException("unavailable"));

        assertThatThrownBy(() -> service.collectStaffEvents(server, LAST_SYNC, types(), List.of()))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void aPunishmentReadFailureFailsTheSync() {
        when(punishments.findRecent(any(), anyInt())).thenThrow(new DataAccessException("unavailable"));

        assertThatThrownBy(() -> service.collectStaffEvents(server, LAST_SYNC, types(), List.of()))
            .isInstanceOf(DataAccessException.class);
    }

    private static PunishmentRecord issued(String id, Instant at) {
        Punishment punishment = new Punishment(id, 2, "Mod", null, PunishmentIssuerKind.STAFF, at, null,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>());
        return new PunishmentRecord("player-id", "11111111-2222-3333-4444-555555555555", "Steve", punishment, 0);
    }

    private StaffNoticeView onlyNotice(List<SyncPunishmentEntry> modified) {
        List<StaffNoticeView> notices = service.collectStaffEvents(server, LAST_SYNC, types(), modified);
        assertThat(notices).hasSize(1);
        return notices.getFirst();
    }

    private static Ticket.TicketBuilder ticket(String id, TicketCategory category) {
        return Ticket.builder().id(id).type(category).status(TicketStatus.OPEN).subject(category.getDisplayName())
            .creatorName("Alex").created(LAST_SYNC.plusSeconds(1)).updatedAt(LAST_SYNC.plusSeconds(1));
    }

    private static SyncPunishmentEntry pardoned(String id, Instant at) {
        SimplePunishmentView view = new SimplePunishmentView(id, "Manual Ban", "BAN", 2, 2, true, null, "reason",
            "Mod", LAST_SYNC.minusSeconds(600).toEpochMilli(), null,
            List.of(new SimplePunishmentView.Modification("MANUAL_PARDON", at.toEpochMilli(), 0L, "Admin")), false, MuteChannels.NONE, false);
        return new SyncPunishmentEntry("11111111-2222-3333-4444-555555555555", "Steve", view);
    }

    private static PunishmentTypeLookup types() {
        return new PunishmentTypeLookup(Map.of(), ordinal -> "Manual Ban", ordinal -> true);
    }
}
