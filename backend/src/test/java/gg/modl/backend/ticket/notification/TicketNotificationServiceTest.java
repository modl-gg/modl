package gg.modl.backend.ticket.notification;

import static gg.modl.backend.ticket.TicketHarness.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.email.EmailHTMLTemplate;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.media.TicketMediaViews;
import gg.modl.backend.ticket.service.PlayerTicketVisibility;
import gg.modl.backend.ticket.service.TicketPublicLinks;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.ticket.settings.TicketFormSettingsService;
import gg.modl.proto.fixtures.NoticeFields;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class TicketNotificationServiceTest {
    private static final String CREATOR = "11111111-2222-3333-4444-555555555555";

    private final TicketFormSettingsService forms = mock(TicketFormSettingsService.class);
    private Set<String> automodTickets = Set.of();

    @Test
    void anInGameNotificationExpiresAfterTheConfiguredDays() {
        PlayerRepository players = knownPlayer();
        TicketNotificationService service = service(players, mock(EmailService.class), mock(RealtimeEventPublisher.class));

        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"),
            TicketHarness.ticket("A-1").creatorUuid(CREATOR).build());

        ArgumentCaptor<PlayerNotification> stored = ArgumentCaptor.forClass(PlayerNotification.class);
        verify(players).addNotification(eq("player-1"), stored.capture());
        assertEquals(NOW, stored.getValue().createdAt());
        assertEquals(TicketNotificationService.TICKET_CLOSED_TYPE, stored.getValue().type());
        assertEquals("Your ticket #A-1 has been closed", stored.getValue().message());
    }

    @Test
    void theStoredNotificationKeepsOnlyTheTicketPathAndThePushCarriesTheCurrentLink() {
        PlayerRepository players = knownPlayer();
        RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
        TicketNotificationService service = service(players, mock(EmailService.class), realtime);

        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"),
            TicketHarness.ticket("A-1").creatorUuid(CREATOR).build());

        String path = "/ticket/A-1?key=" + TicketHarness.ACCESS_KEY;
        ArgumentCaptor<PlayerNotification> stored = ArgumentCaptor.forClass(PlayerNotification.class);
        verify(players).addNotification(eq("player-1"), stored.capture());
        assertEquals(Map.of("ticketId", "A-1", PlayerNotificationLinks.TICKET_PATH, path), stored.getValue().data());
        verify(realtime).pushPlayerNotifications(any(), argThat(pushed -> pushed.size() == 1
            && pushedTicketUrl(pushed.getFirst()).equals("https://panel.example.com" + path)
            && !pushed.getFirst().getData().getFieldsMap().containsKey(PlayerNotificationLinks.TICKET_PATH)));
    }

    @Test
    void ticketNotificationsCarryExactlyTheFieldsThePluginReads() {
        PlayerRepository players = knownPlayer();
        RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
        TicketNotificationService service = service(players, mock(EmailService.class), realtime);
        Ticket ticket = TicketHarness.ticket("A-1").creatorUuid(CREATOR).build();

        service.notifyTicketReply(TestServers.server("server", "admin@example.com"), ticket,
            TicketReply.builder().id("r1").name("Mod").content("Hello").staff(true).created(NOW).build());
        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), ticket);

        ArgumentCaptor<List<SyncPlayerNotification>> pushed = ArgumentCaptor.captor();
        verify(realtime, Mockito.times(2)).pushPlayerNotifications(any(), pushed.capture());
        for (List<SyncPlayerNotification> notifications : pushed.getAllValues()) {
            SyncPlayerNotification notification = notifications.getFirst();
            assertEquals(Set.copyOf(NoticeFields.playerNotification(notification.getType())),
                notification.getData().getFieldsMap().keySet());
        }
        assertEquals(List.of(TicketNotificationService.TICKET_REPLY_TYPE, TicketNotificationService.TICKET_CLOSED_TYPE),
            pushed.getAllValues().stream().map(notifications -> notifications.getFirst().getType()).toList());
    }

    private static String pushedTicketUrl(SyncPlayerNotification notification) {
        return notification.getData().getFieldsMap().get("ticketUrl").getStringValue();
    }

    @Test
    void anAutomatedReportNotifiesNoPlayerWhenStaffReplyOrCloseIt() {
        PlayerRepository players = mock(PlayerRepository.class);
        EmailService emails = mock(EmailService.class);
        RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
        TicketNotificationService service = service(players, emails, realtime);
        Ticket automated = TicketHarness.ticket("PLAYER-1").type(TicketCategory.PLAYER)
            .creatorName("Anticheat").reportedPlayerUuid(CREATOR).build();

        service.notifyTicketReply(TestServers.server("server", "admin@example.com"), automated,
            TicketHarness.reply("2").type("staff").staff(true).content("confirmed").build());
        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), automated);

        verifyNoInteractions(players, emails, realtime);
    }

    @Test
    void theEmailedTranscriptLeavesStaffNotesOut() {
        EmailService emails = mock(EmailService.class);
        List<TicketReply> replies = List.of(
            TicketHarness.reply("1").content("my question").build(),
            TicketHarness.reply("3").type("staff").staff(true).content("our answer").build());
        List<TicketNote> notes = List.of(TicketNote.builder().text("informant is Alex").issuerName("Mod").date(NOW).build());

        service(mock(PlayerRepository.class), emails, mock(RealtimeEventPublisher.class)).notifyTicketClosed(
            TestServers.server("server", "admin@example.com"),
            TicketHarness.ticket("A-1").data(Map.of("creatorEmail", "player@example.com")).replies(replies).notes(notes).build());

        ArgumentCaptor<EmailHTMLTemplate.HTMLEmail> sent = ArgumentCaptor.forClass(EmailHTMLTemplate.HTMLEmail.class);
        verify(emails).send(eq("player@example.com"), sent.capture());
        String transcript = sent.getValue().body();
        assertTrue(transcript.contains("my question") && transcript.contains("our answer"));
        assertFalse(transcript.contains("informant is Alex"));
    }

    @Test
    void ticketEmailsCarryTheRawServerNameInTheSubjectAndEscapeTheBody() {
        EmailService emails = mock(EmailService.class);
        TicketNotificationService service = service(mock(PlayerRepository.class), emails, mock(RealtimeEventPublisher.class));
        Ticket ticket = TicketHarness.ticket("A-1").subject("R&D <b>question</b>")
            .data(Map.of("creatorEmail", "player@example.com"))
            .replies(List.of(TicketHarness.reply("1").content("<script>x</script>").build(), staffReply())).build();

        service.notifyTicketReply(TestServers.server("Tom & Jerry's", "admin@example.com"), ticket,
            TicketHarness.reply("2").name("Mod").type("staff").staff(true).content("a < b").build());
        service.notifyTicketClosed(TestServers.server("Tom & Jerry's", "admin@example.com"), ticket);

        ArgumentCaptor<EmailHTMLTemplate.HTMLEmail> sent = ArgumentCaptor.forClass(EmailHTMLTemplate.HTMLEmail.class);
        verify(emails, Mockito.times(2)).send(eq("player@example.com"), sent.capture());
        EmailHTMLTemplate.HTMLEmail reply = sent.getAllValues().getFirst();
        EmailHTMLTemplate.HTMLEmail transcript = sent.getAllValues().get(1);
        assertEquals("Tom & Jerry's | Someone replied to Ticket #A-1", reply.subject());
        assertEquals("Tom & Jerry's | Ticket #A-1 Transcript", transcript.subject());
        assertTrue(reply.body().contains("R&amp;D &lt;b&gt;question&lt;/b&gt;") && reply.body().contains("a &lt; b"));
        assertFalse(reply.body().contains("&amp;amp;"));
        assertTrue(transcript.body().contains("&lt;script&gt;x&lt;/script&gt;"));
        assertFalse(transcript.body().contains("<script>") || transcript.body().contains("&amp;lt;"));
    }

    @Test
    void anAppealsContactEmailReceivesTheTranscriptAndTheReply() {
        EmailService emails = mock(EmailService.class);
        TicketNotificationService service = service(mock(PlayerRepository.class), emails, mock(RealtimeEventPublisher.class));
        Ticket appeal = TicketHarness.ticket("APPEAL-1").type(TicketCategory.APPEAL)
            .data(Map.of("contactEmail", "player@example.com")).replies(List.of(staffReply())).build();

        service.notifyTicketReply(TestServers.server("server", "admin@example.com"), appeal, staffReply());
        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), appeal);

        verify(emails, Mockito.times(2)).send(eq("player@example.com"), any(EmailHTMLTemplate.HTMLEmail.class));
    }

    @Test
    void anAddressNamedOnlyInTheFormGetsNoMail() {
        EmailService emails = mock(EmailService.class);
        TicketNotificationService service = service(mock(PlayerRepository.class), emails, mock(RealtimeEventPublisher.class));
        Ticket ticket = TicketHarness.ticket("A-1").data(Map.of("email", "friend@example.com", "contact_email", "other@example.com"))
            .formData(Map.of("email", "friend@example.com")).replies(List.of(staffReply())).build();

        service.notifyTicketReply(TestServers.server("server", "admin@example.com"), ticket, staffReply());
        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), ticket);

        verifyNoInteractions(emails);
    }

    @Test
    void aFormWithoutEmailNotificationsSendsNoMailButStillNotifiesInGame() {
        PlayerRepository players = knownPlayer();
        EmailService emails = mock(EmailService.class);
        when(forms.getFormByType(any(), eq("support")))
            .thenReturn(TicketFormSettings.TicketForm.builder().allowEmailNotifications(false).build());
        TicketNotificationService service = service(players, emails, mock(RealtimeEventPublisher.class));
        Ticket ticket = TicketHarness.ticket("A-1").creatorUuid(CREATOR)
            .data(Map.of("creatorEmail", "player@example.com")).replies(List.of(staffReply())).build();

        service.notifyTicketReply(TestServers.server("server", "admin@example.com"), ticket, staffReply());
        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), ticket);

        verifyNoInteractions(emails);
        verify(players, Mockito.times(2)).addNotification(eq("player-1"), any());
    }

    @Test
    void aRecordItsPlayerCannotOpenNotifiesNobody() {
        PlayerRepository players = mock(PlayerRepository.class);
        EmailService emails = mock(EmailService.class);
        RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
        automodTickets = Set.of("AUTOMOD-1");
        TicketNotificationService service = service(players, emails, realtime);
        Map<String, Object> contact = Map.of("creatorEmail", "player@example.com");
        List<Ticket> invisible = List.of(
            TicketHarness.ticket("A-1").creatorUuid(CREATOR).data(contact).replies(List.of(staffReply())).hidden(true).build(),
            TicketHarness.ticket("AUTOMOD-1").creatorUuid(CREATOR).data(contact).replies(List.of(staffReply())).build());

        for (Ticket ticket : invisible) {
            service.notifyTicketReply(TestServers.server("server", "admin@example.com"), ticket, staffReply());
            service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), ticket);
        }

        verifyNoInteractions(players, emails, realtime);
    }

    @Test
    void aTicketNoStaffMemberAnsweredClosesWithoutMailButStillNotifiesInGame() {
        PlayerRepository players = knownPlayer();
        EmailService emails = mock(EmailService.class);
        TicketNotificationService service = service(players, emails, mock(RealtimeEventPublisher.class));
        Ticket ticket = TicketHarness.ticket("A-1").creatorUuid(CREATOR).data(Map.of("creatorEmail", "stranger@example.com"))
            .replies(List.of(
                TicketHarness.reply("1").content("buy cheap ranks").build(),
                TicketMessages.systemReply(new TicketAuthor("Mod", null), "Appeal status changed to Rejected.", "APPEAL_STATUS_REJECTED", NOW)))
            .notes(List.of(TicketNote.builder().text("spam").issuerName("Mod").date(NOW).build()))
            .build();

        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), ticket);

        verify(players).addNotification(eq("player-1"), any());
        verifyNoInteractions(emails);
    }

    @ParameterizedTest
    @EnumSource(value = AppealWorkflowStatus.class, names = {"APPROVED", "REJECTED"})
    void aDecidedAppealIsMailedWithoutAStaffReply(AppealWorkflowStatus decision) {
        EmailService emails = mock(EmailService.class);
        TicketNotificationService service = service(mock(PlayerRepository.class), emails, mock(RealtimeEventPublisher.class));

        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), unansweredAppeal(decision));
        verify(emails).send(eq("player@example.com"), any());

        service.notifyTicketClosed(TestServers.server("server", "admin@example.com"), unansweredAppeal(AppealWorkflowStatus.CLOSED));
        verifyNoMoreInteractions(emails);
    }

    private static Ticket unansweredAppeal(AppealWorkflowStatus status) {
        return TicketHarness.ticket("APPEAL-1").type(TicketCategory.APPEAL).appealWorkflowStatus(status)
            .data(Map.of("contactEmail", "player@example.com")).build();
    }

    private static TicketReply staffReply() {
        return TicketHarness.reply("answer").name("Mod").type("staff").staff(true).content("our answer").build();
    }

    private static PlayerRepository knownPlayer() {
        PlayerRepository players = mock(PlayerRepository.class);
        Player player = Player.builder().id("player-1").minecraftUuid(UUID.fromString(CREATOR)).build();
        when(players.findByMinecraftUuid(CREATOR)).thenReturn(Optional.of(player));
        return players;
    }

    private static UnitOfWork runningUnits() {
        UnitOfWork unitOfWork = mock(UnitOfWork.class);
        Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(unitOfWork).write(any(Runnable.class));
        return unitOfWork;
    }

    private TicketNotificationService service(PlayerRepository players, EmailService emails, RealtimeEventPublisher realtime) {
        PublicUrls urls = new PublicUrls(new InstanceProperties("https://panel.example.com", null, null, null, null, null),
            mock(InstanceContext.class), 8080);
        return new TicketNotificationService(players, runningUnits(), new MutableClock(NOW), emails,
            new PlayerTicketVisibility(tickets -> automodTickets), forms, new TicketPublicLinks(urls, mock(TicketMediaViews.class)),
            realtime, new SyncProtoFactory(), new PlayerNotificationLinks(urls));
    }
}
