package gg.modl.backend.ticket.service;

import static gg.modl.backend.ticket.TicketHarness.ACCESS_KEY;
import static gg.modl.backend.ticket.TicketHarness.reply;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import gg.modl.backend.ticket.repository.ListedTicket;
import gg.modl.backend.ticket.dto.request.MinecraftClaimTicketRequest;
import gg.modl.backend.ticket.dto.request.MinecraftCreateTicketRequest;
import gg.modl.backend.ticket.service.MinecraftTicketService.MinecraftTicketClaimStatus;
import gg.modl.backend.ticket.service.MinecraftTicketService.ReportOperationStatus;
import gg.modl.proto.modl.v1.PanelResource;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.junit.jupiter.api.io.TempDir;
import gg.modl.backend.ticket.content.TicketMessages;

class MinecraftTicketServiceTest {
    private static final String CLAIMER = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    private static final String OTHER = "11111111-2222-3333-4444-555555555555";
    private static final MinecraftIssuer CONSOLE = MinecraftIssuer.of(null, true);
    private static final MinecraftCredential MEMBER =
        MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "key-survival", "survival");

    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void createMinecraftTicketMapsPluginTypeAndPersistsReply(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            Ticket created = harness.minecraftService().createMinecraftTicket(server, new MinecraftCreateTicketRequest(
                CLAIMER.toUpperCase(Locale.ROOT), "PlayerOne", "chat", "Chat report", "reported bad chat", OTHER, "PlayerTwo",
                List.of("hello world"), List.of("report"), null, "survival", null, null), List.of(), Optional.empty());

            Ticket stored = harness.stored(created.getId());
            assertEquals(TicketCategory.CHAT, stored.getType());
            assertEquals(TicketPriority.NORMAL, stored.getPriority());
            assertEquals(CLAIMER, stored.getCreatorUuid());
            assertEquals("reported bad chat", stored.getReplies().getFirst().getContent());
            assertEquals(1, stored.getReplies().size());
            assertEquals(1, stored.getChatMessages().size());
            assertEquals("survival", stored.getData().get("createdServer"));
            verify(harness.realtime(), times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, created.getId());
        }
    }

    @SqlContractTest
    void aReplayLinkOfAnotherSiteIsKeptAsAStaffNote(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            MinecraftTicketService service = harness.minecraftService();
            for (String link : List.of("https://clips.example.com/watch?id=7", "https://replays.example.com/replay?id=abc")) {
                Ticket submitted = service.createMinecraftTicket(server, reportWithReplay(link), List.of(), Optional.empty());
                Ticket draft = service.createUnfinishedMinecraftTicket(server, reportWithReplay(link));

                for (Ticket created : List.of(submitted, draft)) {
                    List<TicketNote> notes = harness.stored(created.getId()).getNotes();
                    assertEquals(List.of("Replay: " + link), notes.stream().map(TicketNote::getText).toList());
                    assertNull(notes.getFirst().getIssuerName());
                    assertEquals(created.getCreated(), notes.getFirst().getDate());
                }
            }
        }
    }

    @SqlContractTest
    void aReplayOfThisPanelAndATextThatIsNoLinkLeaveNoNote(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            AttachableMedia replays = mock(AttachableMedia.class);
            when(replays.kind()).thenReturn(MediaKind.REPLAY);
            when(replays.find("known")).thenReturn(Optional.of(new AttachCandidate("known", MediaStatus.COMPLETE, null,
                new AttachCandidate.Unrecorded(), new AttachCandidate.Summary(null, 0, 0, SqlTestDatabase.START))));
            MinecraftTicketService service = harness.minecraftService(harness.evidence(List.of(replays)));
            for (String reference : List.of("https://panel.example.com/replay?id=known", "unknown", "javascript:alert(1)")) {
                Ticket created = service.createMinecraftTicket(server, reportWithReplay(reference), List.of(),
                    Optional.empty());

                assertEquals(List.of(), harness.stored(created.getId()).getNotes());
            }
        }
    }

    @SqlContractTest
    void aServerBehindAProxyCannotWriteAStaffNoteThroughItsReplayLink(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            MinecraftCreateTicketRequest request = new MinecraftCreateTicketRequest(null, null, "player", "Anticheat report", "Fly (x3)",
                OTHER, "PlayerTwo", null, null, null, "survival", "https://clips.example.com/a", "Anticheat");

            Ticket created = harness.minecraftService().createMinecraftTicket(server, request, List.of(), Optional.of(MEMBER));

            assertEquals(List.of(), harness.stored(created.getId()).getNotes());
        }
    }

    @SqlContractTest
    void aSubmittedReportAnnouncesItselfOnceAfterCommitAndNothingElseDoes(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            List<Object> published = new CopyOnWriteArrayList<>();
            MinecraftTicketService service = harness.minecraftService(mock(MinecraftIssuerAuthorizer.class), published::add);

            Ticket chat = service.createMinecraftTicket(server, new MinecraftCreateTicketRequest(CLAIMER, "PlayerOne", "chat",
                "Chat report", "bad chat", OTHER, "PlayerTwo", List.of("hello world"), null, null, "survival", null, null), List.of(), Optional.empty());
            Ticket player = service.createMinecraftTicket(server, automatedReport("player"), List.of(), Optional.empty());
            service.createMinecraftTicket(server, new MinecraftCreateTicketRequest(CLAIMER, "PlayerOne", "support", "Help",
                "help me", null, null, null, null, null, "survival", null, null), List.of(), Optional.empty());
            service.createUnfinishedMinecraftTicket(server, new MinecraftCreateTicketRequest(CLAIMER, "PlayerOne", "chat", null,
                null, OTHER, "PlayerTwo", List.of("draft"), null, null, "survival", null, null));

            assertEquals(List.of(new ReportTicketCreated(chat.getId()), new ReportTicketCreated(player.getId())), published);
        }
    }

    @SqlContractTest
    void aChangeMadeInGameRefreshesThePanelTicketViewsOnceAfterCommit(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1"), ticket("PLAYER-1").type(TicketCategory.PLAYER),
                ticket("CHAT-1").type(TicketCategory.CHAT));
            MinecraftTicketService service = harness.minecraftService();

            assertEquals(MinecraftTicketClaimStatus.SUCCESS, claim(harness, CLAIMER, ACCESS_KEY));
            service.dismissMinecraftReport(server, "PLAYER-1", CONSOLE, "Moderator", null);
            service.resolveMinecraftReport(server, "CHAT-1", CONSOLE, "Moderator", "Punished", "PUNISH01");

            for (String id : List.of("SUPPORT-1", "PLAYER-1", "CHAT-1")) {
                verify(harness.realtime(), times(1)).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
            }
            verify(harness.realtime(), times(3)).invalidatePanel(eq(server), any(), any());
        }
    }

    @SqlContractTest
    void anInGameRequestThatChangesNoTicketRefreshesNoPanel(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").creatorUuid(CLAIMER), ticket("BUG-1").type(TicketCategory.BUG),
                ticket("PLAYER-1").type(TicketCategory.PLAYER).status(TicketStatus.CLOSED).locked(true));
            MinecraftTicketService service = harness.minecraftService();

            service.createUnfinishedMinecraftTicket(server, new MinecraftCreateTicketRequest(
                CLAIMER, "PlayerOne", "support", null, null, null, null, null, null, null, "survival", null, null));
            assertEquals(MinecraftTicketClaimStatus.SUCCESS, claim(harness, CLAIMER, null));
            assertEquals(MinecraftTicketClaimStatus.ALREADY_LINKED, claim(harness, OTHER, ACCESS_KEY));
            service.dismissMinecraftReport(server, "BUG-1", CONSOLE, "Moderator", null);
            service.resolveMinecraftReport(server, "PLAYER-1", CONSOLE, "Moderator", "Punished", "PUNISH01");

            verify(harness.realtime(), never()).invalidatePanel(any(), any(), any());
        }
    }

    @SqlContractTest
    void anAutomatedReportHasNoPlayerCreatorSoTheReportedPlayerCannotReachIt(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            Ticket created = harness.minecraftService().createMinecraftTicket(server, automatedReport("player"), List.of(), Optional.empty());

            Ticket stored = harness.stored(created.getId());
            assertNull(stored.getCreatorUuid());
            assertEquals("Anticheat", stored.getCreatorName());
            assertEquals(OTHER, stored.getReportedPlayerUuid());
            assertEquals("Anticheat", stored.getReplies().getFirst().getName());
            assertNull(stored.getReplies().getFirst().getCreatorIdentifier());
            assertTrue(harness.minecraftService().getMinecraftTicketsByCreator(server, OTHER, 10).isEmpty());
            assertEquals(MinecraftTicketClaimStatus.NOT_FOUND, harness.minecraftService().claimMinecraftTicket(
                server, created.getId(), new MinecraftClaimTicketRequest(OTHER, "PlayerTwo", null)).status());
            assertEquals("Anticheat", stored.getData().get(Ticket.AUTOMATED_SOURCE));
            assertNull(harness.minecraftService().publicUrl(stored));
            assertEquals(MinecraftTicketClaimStatus.NOT_FOUND, harness.minecraftService().claimMinecraftTicket(
                server, created.getId(), new MinecraftClaimTicketRequest(OTHER, "PlayerTwo", stored.getPublicAccessKey())).status());
            assertNull(harness.stored(created.getId()).getCreatorUuid());
        }
    }

    @SqlContractTest
    void aTicketNamesExactlyOneAuthorAndOnlyPlayerReportsMayBeAutomated(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            MinecraftTicketService service = harness.minecraftService();
            List<MinecraftCreateTicketRequest> refused = List.of(
                automatedReport("support"),
                new MinecraftCreateTicketRequest(CLAIMER, "PlayerOne", "player", "Anticheat report", "Fly (x3)", OTHER,
                    "PlayerTwo", null, null, null, null, null, "Anticheat"),
                new MinecraftCreateTicketRequest(null, null, "player", "Report", "body", OTHER, "PlayerTwo", null, null,
                    null, null, null, null));

            for (MinecraftCreateTicketRequest request : refused) {
                assertThrows(ValidationException.class, () -> service.createMinecraftTicket(server, request, List.of(), Optional.empty()));
            }
            assertThrows(ValidationException.class, () -> service.createUnfinishedMinecraftTicket(server, automatedReport("player")));
        }
    }

    @SqlContractTest
    void theTicketViewsOfTheGameLeaveStaffNotesOut(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1")
                .notes(List.of(TicketNote.builder().text("informant is Alex").issuerName("Mod").date(TicketHarness.NOW).build()))
                .replies(List.of(reply("2").content("my question").build())));
            MinecraftTicketService service = harness.minecraftService();
            Ticket stored = harness.stored("SUPPORT-1");
            ListedTicket listed = harness.tickets().findListedByIds(List.of("SUPPORT-1")).getFirst();

            assertEquals(1, service.toTicketDetail(stored).replies().size());
            assertEquals("my question", service.toTicketDetail(stored).replies().getFirst().content());
            assertEquals("my question", service.toTicketLookupItem(listed).firstReplyContent());
            assertFalse(service.toTicketListItem(listed).hasStaffResponse());
            assertEquals(1, service.toTicketListItem(listed).replyCount());
        }
    }

    @SqlContractTest
    void claimRenamesMatchingNonStaffReplies(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").creatorName("Old Web User").replies(List.of(
                reply("1").name("Old Web User").build(),
                reply("2").name("Staff").staff(true).build())));

            var result = harness.minecraftService().claimMinecraftTicket(server, "SUPPORT-1",
                new MinecraftClaimTicketRequest(CLAIMER, "VerifiedPlayer", ACCESS_KEY));

            assertEquals(MinecraftTicketClaimStatus.SUCCESS, result.status());
            Ticket stored = harness.stored("SUPPORT-1");
            assertEquals(CLAIMER, stored.getCreatorUuid());
            assertEquals("VerifiedPlayer", stored.getCreatorName());
            assertEquals("VerifiedPlayer", stored.getReplies().getFirst().getName());
            assertEquals(CLAIMER, stored.getReplies().getFirst().getCreatorIdentifier());
            assertEquals("Staff", stored.getReplies().getLast().getName());
        }
    }

    @SqlContractTest
    void claimingAnUnlinkedTicketRequiresItsAccessKey(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1"));

            assertEquals(MinecraftTicketClaimStatus.NOT_FOUND, claim(harness, CLAIMER, null));
            assertEquals(MinecraftTicketClaimStatus.NOT_FOUND, claim(harness, CLAIMER, "not-the-key"));
            assertNull(harness.stored("SUPPORT-1").getCreatorUuid());
        }
    }

    @SqlContractTest
    void claimingALinkedTicketDoesNotRevealItWithoutTheKey(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").creatorUuid(CLAIMER));

            assertEquals(MinecraftTicketClaimStatus.SUCCESS, claim(harness, CLAIMER, null));
            assertEquals(MinecraftTicketClaimStatus.NOT_FOUND, claim(harness, OTHER, null));
            assertEquals(MinecraftTicketClaimStatus.ALREADY_LINKED, claim(harness, OTHER, ACCESS_KEY));
            assertEquals(CLAIMER, harness.stored("SUPPORT-1").getCreatorUuid());
        }
    }

    @SqlContractTest
    void anEmailProtectedTicketCannotBeClaimedWithTheLinkAlone(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").emailAuthEnabled(true).data(Map.of("creatorEmail", "player@example.com")));

            assertEquals(MinecraftTicketClaimStatus.NOT_FOUND, claim(harness, CLAIMER, ACCESS_KEY));

            when(harness.verificationService().validateToken(server, "SUPPORT-1", "verified")).thenReturn(true);
            assertEquals(MinecraftTicketClaimStatus.SUCCESS, claim(harness, CLAIMER, "verified"));
        }
    }

    @SqlContractTest
    void dismissClosesTheReportWithOneReply(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER));

            var result = harness.minecraftService().dismissMinecraftReport(
                server, "PLAYER-1", CONSOLE, "Moderator", "Insufficient evidence");

            assertEquals(ReportOperationStatus.SUCCESS, result.status());
            Ticket stored = harness.stored("PLAYER-1");
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertEquals(1, stored.getReplies().size());
            assertEquals("Moderator", stored.getReplies().getFirst().getName());
            assertEquals("staff", stored.getReplies().getFirst().getType());
            assertEquals("Insufficient evidence", stored.getData().get("dismissReason"));
            assertEquals(TicketHarness.NOW.toEpochMilli(), ((Number) stored.getData().get("dismissedAt")).longValue());
            verify(harness.notifications(), times(1)).notifyTicketReply(eq(server), any(), any());
            verify(harness.notifications(), times(1)).notifyTicketClosed(eq(server), any());
        }
    }

    @SqlContractTest
    void aClosedReportIsLeftAloneByEveryCloserEvenWithoutALock(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER).status(TicketStatus.CLOSED));

            var dismissed = harness.minecraftService().dismissMinecraftReport(
                server, "PLAYER-1", CONSOLE, "Moderator", "Insufficient evidence");
            var closed = harness.reportCloser().closeForAction(server, "PLAYER-1",
                TicketMessages.systemReply(new TicketAuthor("Moderator", null), "Closed", "Close", TicketHarness.NOW));
            harness.ticketService().closeTicketForPunishment(server, "PLAYER-1", OTHER, new TicketAuthor("Moderator", null));

            assertEquals(ReportOperationStatus.SUCCESS, dismissed.status());
            assertEquals("PLAYER-1", dismissed.ticket().getId());
            assertTrue(closed.isEmpty());
            Ticket stored = harness.stored("PLAYER-1");
            assertTrue(stored.getReplies().isEmpty());
            assertEquals(0, stored.getVersion());
            assertTrue(stored.getData() == null || !stored.getData().containsKey("dismissReason"));
            verifyNoInteractions(harness.notifications());
            verify(harness.realtime(), never()).invalidatePanel(any(), any(), any());
        }
    }

    @SqlContractTest
    void aLoadedReportIsClosedOnlyInsideTheCallersUnit(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER));
            Ticket loaded = harness.stored("PLAYER-1");

            assertThrows(IllegalStateException.class, () -> harness.reportCloser().closeLoadedInCallerUnit(server, loaded,
                TicketMessages.systemReply(new TicketAuthor("Moderator", null), "Closed", "Close", TicketHarness.NOW), Map.of()));

            Ticket stored = harness.stored("PLAYER-1");
            assertEquals(TicketStatus.OPEN, stored.getStatus());
            assertEquals(0, stored.getVersion());
            assertTrue(stored.getReplies().isEmpty());
        }
    }

    @SqlContractTest
    void resolveAndDismissRefuseAppealsAndOtherNonReportTickets(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("APPEAL-1").type(TicketCategory.APPEAL), ticket("SUPPORT-1"), ticket("BUG-1").type(TicketCategory.BUG));
            MinecraftTicketService service = harness.minecraftService();

            for (String id : List.of("APPEAL-1", "SUPPORT-1", "BUG-1")) {
                assertEquals(ReportOperationStatus.NOT_FOUND, service.dismissMinecraftReport(server, id, CONSOLE, "Moderator", null).status(), id);
                assertEquals(ReportOperationStatus.NOT_FOUND,
                    service.resolveMinecraftReport(server, id, CONSOLE, "Moderator", "Punished", "PUNISH01").status(), id);
                Ticket stored = harness.stored(id);
                assertEquals(TicketStatus.OPEN, stored.getStatus(), id);
                assertTrue(stored.getReplies().isEmpty(), id);
            }
            verifyNoInteractions(harness.notifications());
        }
    }

    @SqlContractTest
    void aStaffMemberWithoutTheClosePermissionChangesNoReport(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER));
            MinecraftIssuer helper = MinecraftIssuer.of("staff-1", false);
            MinecraftIssuerAuthorizer refusing = mock(MinecraftIssuerAuthorizer.class);
            doThrow(new ForbiddenException("denied")).when(refusing)
                .requirePermission(server, helper, PermissionService.TICKET_CLOSE_ALL);
            MinecraftTicketService service = harness.minecraftService(refusing);

            assertThrows(ForbiddenException.class, () -> service.dismissMinecraftReport(server, "PLAYER-1", helper, "Helper", null));
            assertThrows(ForbiddenException.class,
                () -> service.resolveMinecraftReport(server, "PLAYER-1", helper, "Helper", "Punished", "PUNISH01"));
            assertEquals(TicketStatus.OPEN, harness.stored("PLAYER-1").getStatus());
        }
    }

    @SqlContractTest
    void aChatReportCanBeResolved(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("CHAT-1").type(TicketCategory.CHAT));

            assertEquals(ReportOperationStatus.SUCCESS,
                harness.minecraftService().resolveMinecraftReport(server, "CHAT-1", CONSOLE, "Moderator", "Punished", "PUNISH01").status());
            Ticket stored = harness.stored("CHAT-1");
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertEquals("staff", stored.getReplies().getFirst().getType());
            assertTrue(stored.getReplies().getFirst().isStaff());
        }
    }

    @SqlContractTest
    void listsAcceptUppercaseUuids(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(
                ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(CLAIMER),
                ticket("SUPPORT-1").creatorUuid(CLAIMER));
            MinecraftTicketService service = harness.minecraftService();

            assertEquals(1, service.getMinecraftTicketsByCreator(server, CLAIMER.toUpperCase(Locale.ROOT), 25).size());
            assertEquals(1, service.getMinecraftReportsForPlayer(server, CLAIMER.toUpperCase(Locale.ROOT), "open", null, 10).size());
        }
    }

    @SqlContractTest
    void reportsAgainstAPlayerCoverEveryStatusAndNeverAnotherPlayer(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(
                ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER),
                ticket("PLAYER-2").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER).status(TicketStatus.CLOSED),
                ticket("PLAYER-3").type(TicketCategory.PLAYER).reportedPlayerUuid(CLAIMER));
            MinecraftTicketService service = harness.minecraftService();

            assertEquals(2, service.reportsAgainst(OTHER.toUpperCase(Locale.ROOT), 10).size());
            assertEquals("INVALID_ARGUMENT", assertThrows(ValidationException.class,
                () -> service.reportsAgainst(" ", 10)).getMachineCode());
            assertEquals("INVALID_ARGUMENT", assertThrows(ValidationException.class,
                () -> service.getMinecraftReportsForPlayer(server, "", "all", null, 10)).getMachineCode());
        }
    }

    @SqlContractTest
    void listStatusFiltersAcceptAllAndAliasesAndRefuseUnknownValues(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(
                ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER),
                ticket("PLAYER-2").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER).status(TicketStatus.CLOSED));
            MinecraftTicketService service = harness.minecraftService();

            assertEquals(2, service.getMinecraftReports(server, null, null, 10).size());
            assertEquals(2, service.getMinecraftReports(server, "ALL", null, 10).size());
            assertEquals(1, service.getMinecraftReports(server, "Open", null, 10).size());
            assertEquals(1, service.getMinecraftReports(server, "closed", null, 10).size());
            assertEquals(1, service.getMinecraftReportsForPlayer(server, OTHER, "resolved", null, 10).size());
            assertEquals(2, service.getMinecraftTickets(server, "all", "player", 10).size());

            ValidationException reports = assertThrows(ValidationException.class,
                () -> service.getMinecraftReports(server, "Pending-Review", null, 10));
            ValidationException forPlayer = assertThrows(ValidationException.class,
                () -> service.getMinecraftReportsForPlayer(server, OTHER, "Pending-Review", null, 10));
            ValidationException tickets = assertThrows(ValidationException.class,
                () -> service.getMinecraftTickets(server, "Pending-Review", null, 10));
            for (ValidationException refusal : List.of(reports, forPlayer, tickets)) {
                assertEquals("INVALID_ARGUMENT", refusal.getMachineCode());
            }
        }
    }

    @SqlContractTest
    void reportListsHoldOnlyTheRequestedKindOfReport(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(
                ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER),
                ticket("CHAT-1").type(TicketCategory.CHAT).reportedPlayerUuid(OTHER),
                ticket("CHAT-2").type(TicketCategory.CHAT).reportedPlayerUuid(CLAIMER));
            MinecraftTicketService service = harness.minecraftService();

            assertEquals(3, service.getMinecraftReports(server, "open", null, 10).size());
            assertEquals(Set.of("CHAT-1", "CHAT-2"), ids(service.getMinecraftReports(server, "open", "chat", 10)));
            assertEquals(Set.of("PLAYER-1"), ids(service.getMinecraftReportsForPlayer(server, OTHER, "all", "player", 10)));
        }
    }

    @SqlContractTest
    void aReportWithoutAReporterNameSendsNone(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(
                ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(OTHER),
                ticket("CHAT-1").type(TicketCategory.CHAT).reportedPlayerUuid(OTHER).creatorName("Reporter"));
            MinecraftTicketService service = harness.minecraftService();

            assertNull(service.getMinecraftReports(server, "open", "player", 10).getFirst().reporterName());
            assertEquals("Reporter", service.getMinecraftReports(server, "open", "chat", 10).getFirst().reporterName());
        }
    }

    @SqlContractTest
    void aHiddenTicketIsNeitherListedForItsAuthorNorLinked(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").creatorUuid(CLAIMER), ticket("SUPPORT-2").creatorUuid(CLAIMER).hidden(true));
            MinecraftTicketService service = harness.minecraftService();

            assertEquals(List.of("SUPPORT-1"),
                service.getMinecraftTicketsByCreator(server, CLAIMER, 10).stream().map(Ticket::getId).toList());
            assertNull(service.publicUrl(harness.stored("SUPPORT-2")));
        }
    }

    @SqlContractTest
    void onlyADismissedReportTellsTheClosureListener(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).creatorName("Reporter"),
                ticket("PLAYER-2").type(TicketCategory.PLAYER), ticket("PLAYER-3").type(TicketCategory.PLAYER)
                    .status(TicketStatus.CLOSED).locked(true));
            MinecraftTicketService service = harness.minecraftService();

            service.dismissMinecraftReport(server, "PLAYER-1", CONSOLE, "Console", null);
            service.resolveMinecraftReport(server, "PLAYER-2", CONSOLE, "Console", "Punished", "PUNISH01");
            service.dismissMinecraftReport(server, "PLAYER-3", CONSOLE, "Console", null);

            verify(harness.closures(), atLeastOnce()).closedWithoutAction(
                new ClosedTicket("PLAYER-1", TicketCategory.PLAYER, "Reporter"),
                new PunishmentIssuer("Console", null, PunishmentIssuerKind.CONSOLE));
            verifyNoMoreInteractions(harness.closures());
        }
    }

    private static Set<String> ids(List<MinecraftReportView> reports) {
        return reports.stream().map(MinecraftReportView::id).collect(Collectors.toSet());
    }

    private static MinecraftCreateTicketRequest reportWithReplay(String replayUrl) {
        return new MinecraftCreateTicketRequest(CLAIMER, "PlayerOne", "player", "Player report", "flying", OTHER, "PlayerTwo",
            null, null, null, "survival", replayUrl, null);
    }

    private static MinecraftCreateTicketRequest automatedReport(String type) {
        return new MinecraftCreateTicketRequest(null, null, type, "Anticheat report", "Fly (x3)", OTHER, "PlayerTwo",
            null, null, null, "survival", null, "Anticheat");
    }

    private MinecraftTicketClaimStatus claim(TicketHarness harness, String uuid, String key) {
        return harness.minecraftService().claimMinecraftTicket(
            server, "SUPPORT-1", new MinecraftClaimTicketRequest(uuid, "Player", key)).status();
    }

    private TicketHarness start(DialectTarget target) {
        return TicketHarness.start(target, dataDirectory, new RetryInjection());
    }
}
