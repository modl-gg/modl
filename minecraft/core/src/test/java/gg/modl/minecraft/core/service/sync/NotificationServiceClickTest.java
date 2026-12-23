package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.NotificationAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestNotifications;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class NotificationServiceClickTest {
    @Test
    void anInvalidReportedNameOpensTheTicketAndKeepsTheHoverLiteral() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager();
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "ticket\"\\id\nnext");
        data.put("subject", "Report \"subject\"\\line\nnext");
        data.put("firstReplyContent", "First reply \"quoted\"\\line\nnext");
        data.put("ticketType", "player");
        data.put("category", "player");
        data.put("reportedPlayer", "Target\"\\Name\nNext");
        SyncResponse.StaffNotification notification = new SyncResponse.StaffNotification(
                "notification-1",
                "TICKET_CREATED",
                "New \"ticket\"\\notice\nnext",
                data,
                1L
        );

        service.processStaffNotification(notification);

        ChatText broadcast = platform.lastStaffTextBroadcast();
        TextRun link = broadcast.runs().get(0);
        assertEquals("[New \"ticket\"\\noticenext]", broadcast.plainText());
        assertEquals(TextClick.Action.OPEN_URL, link.click().action());
        assertEquals("Report \"subject\"\\line\nnext\n\nFirst reply \"quoted\"\\line\nnext",
                link.hover().plainText());
    }

    @Test
    void aGameplayReportOnAValidNameTargetsThePlayer() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager();
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "PLAYER-1");
        data.put("subject", "Cheating");
        data.put("ticketType", "player");
        data.put("category", "player");
        data.put("reportedPlayer", "Steve");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "ticket_PLAYER-1", "TICKET_CREATED", "Alex: reported Steve", data, 1L));

        TextRun link = platform.lastStaffTextBroadcast().runs().get(0);
        assertEquals(TextClick.runCommand("/target Steve"), link.click());
        String targetHint = localeManager.text("staff_notifications.click_to_target",
                Collections.singletonMap("player", "Steve")).legacyText();
        assertEquals("Cheating\n\n" + targetHint, link.hover().plainText());
    }

    @Test
    void liveAndPendingDeliveriesUseTheSameTicketReplyTemplate() throws Exception {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        LocaleManager localeManager = new LocaleManager();
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), localeManager, PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);
        SyncResponse.PlayerNotification notification = TestNotifications.player(
                "reply-1", "Staff replied to your ticket", "TICKET_REPLY", playerUuid.toString(), null);

        service.processPlayerNotification(notification);
        String live = platform.lastMessage();

        registry.createProfile(playerUuid, PlayerConnection.of(new Object())).addNotification(notification);
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1);
        try {
            service.setExecutor(scheduler);
            service.deliverPendingNotifications(playerUuid);
            awaitMessages(platform, 2);
        } finally {
            scheduler.shutdownNow();
        }

        assertEquals(localeManager.text("notification.ticket_reply",
                Collections.singletonMap("message", "Staff replied to your ticket")).legacyText(), live);
        assertEquals(live, platform.sentMessages().get(1).message());
    }

    @Test
    void aWarningIsShownWithTheWarningMessageLiveAndAfterJoining() throws Exception {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        LocaleManager localeManager = new LocaleManager();
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), localeManager, PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);
        Map<String, Object> data = new HashMap<>();
        data.put("issuer", "Moderator");
        data.put("reason", "&cspam <red>now");
        SyncResponse.PlayerNotification notification = TestNotifications.player(
                "warning-1", "You have received a warning", "PLAYER_WARNING", playerUuid.toString(), data);

        service.processPlayerNotification(notification);
        registry.createProfile(playerUuid, PlayerConnection.of(new Object())).addNotification(notification);
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1);
        try {
            service.setExecutor(scheduler);
            service.deliverPendingNotifications(playerUuid);
            awaitMessages(platform, 2);
        } finally {
            scheduler.shutdownNow();
        }

        Map<String, String> values = new HashMap<>();
        values.put("issuer", "Moderator");
        String expected = localeManager.text("warn.player_message", values).legacyText()
                .replace("{reason}", "&cspam <red>now");
        assertEquals(expected, platform.sentMessages().get(0).message());
        assertEquals(expected, platform.sentMessages().get(1).message());
        assertEquals(2, platform.sentTexts().size());
    }

    @Test
    void aPlayerNotificationWithoutTargetIsNeitherDeliveredNorQueued() {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        CachedProfile profile = registry.createProfile(playerUuid, PlayerConnection.of(new Object()));
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), new LocaleManager(), PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);

        service.processPlayerNotification(TestNotifications.player(
                "broadcast-1", "Hello everyone", "TICKET_REPLY", "", null));
        service.processPlayerNotification(TestNotifications.player(
                "broadcast-2", "Hello everyone", "TICKET_REPLY", null, null));

        assertTrue(platform.sentMessages().isEmpty());
        assertTrue(platform.sentTexts().isEmpty());
        assertTrue(profile.getPendingNotifications().isEmpty());
    }

    @Test
    void anIssuedPunishmentIsRenderedFromItsFieldsInTheServerLocale() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager("de_DE");
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("issuer", "Mod<red>");
        data.put("action", "ban");
        data.put("player", "Steve");
        data.put("typeName", "Cheating");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "punishment_P1", "PUNISHMENT_ISSUED", "Mod: banned Steve (Cheating)", data, 1L));

        Map<String, Object> values = new HashMap<>();
        values.put("issuer", ChatText.value("Mod<red>"));
        values.put("player", ChatText.value("Steve"));
        values.put("type", ChatText.value("Cheating"));
        assertEquals(localeManager.text("staff_notices.punishment_issued.ban", values).legacyText(),
                platform.lastStaffTextBroadcast().legacyText());
    }

    @Test
    void aNoticeWithoutFieldsFallsBackToTheBackendMessage() {
        FakePlatform platform = new FakePlatform();
        NotificationService service = service(platform, new LocaleManager());

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "pardon_P1", "PUNISHMENT_PARDONED", "Admin: pardoned Steve's Cheating", null, 1L));

        assertEquals("[Admin: pardoned Steve's Cheating]", platform.lastStaffTextBroadcast().plainText());
    }

    @Test
    void anUnknownPlayerNotificationTypeShowsItsMessage() throws Exception {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        LocaleManager localeManager = new LocaleManager();
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), localeManager, PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);

        service.processPlayerNotification(TestNotifications.player(
                "imported-1", "Welcome back", "IMPORTED_KIND", playerUuid.toString(), null));

        assertEquals(localeManager.text("notification.notice",
                Collections.singletonMap("message", "Welcome back")).legacyText(), platform.lastMessage());
    }

    private static void awaitMessages(FakePlatform platform, int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (platform.sentMessages().size() < count) {
            if (System.nanoTime() > deadline) fail("expected " + count + " messages but got " + platform.sentMessages().size());
            Thread.sleep(20);
        }
    }

    private static final class AcknowledgingClient extends FakeModlHttpClient {
        @Override
        public CompletableFuture<Void> acknowledgeNotifications(NotificationAcknowledgeRequest request) {
            return CompletableFuture.completedFuture(null);
        }
    }

    @Test
    void aChatReportAlertOpensTheTicketInsteadOfTargetingThePlayer() {
        FakePlatform platform = new FakePlatform();
        NotificationService service = service(platform, new LocaleManager());
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "CHAT-1");
        data.put("ticketType", "chat");
        data.put("category", "chat");
        data.put("reportedPlayer", "Steve");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "ticket_CHAT-1", "TICKET_CREATED", "Alex: reported Steve (Chat)", data, 1L));

        assertEquals(TextClick.openUrl("https://panel.example.com/panel/tickets/CHAT-1"),
                platform.lastStaffTextBroadcast().runs().get(0).click());
    }

    @Test
    void aGameplayReportIsRenderedInTheServerLocaleAndEveryRunTargetsThePlayer() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager("de_DE");
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "PLAYER-1");
        data.put("creatorName", "Alex<red>");
        data.put("createdServer", "lobby");
        data.put("subject", "Cheating");
        data.put("ticketType", "player");
        data.put("category", "player");
        data.put("reportedPlayer", "Steve");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "ticket_PLAYER-1", "TICKET_CREATED", "Alex on lobby: reported Steve (Gameplay)", data, 1L));

        Map<String, Object> creator = new HashMap<>();
        creator.put("creator", ChatText.value("Alex<red>"));
        creator.put("server", ChatText.value("lobby"));
        Map<String, Object> values = new HashMap<>();
        values.put("creator", localeManager.text("staff_notices.creator_on_server", creator));
        values.put("player", ChatText.value("Steve"));
        values.put("kind", localeManager.text("staff_notices.report_kind_gameplay"));
        ChatText broadcast = platform.lastStaffTextBroadcast();
        assertEquals(localeManager.text("staff_notices.report_created", values).legacyText(), broadcast.legacyText());
        assertTrue(broadcast.plainText().contains("Alex<red>"));
        assertEveryRun(broadcast, TextClick.runCommand("/target Steve"));
        String targetHint = localeManager.text("staff_notifications.click_to_target",
                Collections.singletonMap("player", "Steve")).legacyText();
        for (TextRun run : broadcast.runs()) assertEquals("Cheating\n\n" + targetHint, run.hover().plainText());
    }

    @Test
    void aChatReportIsRenderedWithTheChatKind() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager("de_DE");
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "CHAT-1");
        data.put("creatorName", "Alex");
        data.put("ticketType", "chat");
        data.put("category", "chat");
        data.put("reportedPlayer", "Steve");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "ticket_CHAT-1", "TICKET_CREATED", "Alex: reported Steve (Chat)", data, 1L));

        Map<String, Object> values = new HashMap<>();
        values.put("creator", ChatText.value("Alex"));
        values.put("player", ChatText.value("Steve"));
        values.put("kind", localeManager.text("staff_notices.report_kind_chat"));
        ChatText broadcast = platform.lastStaffTextBroadcast();
        assertEquals(localeManager.text("staff_notices.report_created", values).legacyText(), broadcast.legacyText());
        assertEveryRun(broadcast, TextClick.openUrl("https://panel.example.com/panel/tickets/CHAT-1"));
    }

    @Test
    void aSupportTicketIsRenderedAsCreatedAndEveryRunOpensTheStaffTicket() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager("de_DE");
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("ticketId", "SUPPORT-1");
        data.put("creatorName", "Alex");
        data.put("subject", "Lost items");
        data.put("ticketType", "support");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "ticket_SUPPORT-1", "TICKET_CREATED", "Alex: created SUPPORT-1", data, 1L));

        Map<String, Object> values = new HashMap<>();
        values.put("creator", ChatText.value("Alex"));
        values.put("ticket", ChatText.value("SUPPORT-1"));
        ChatText broadcast = platform.lastStaffTextBroadcast();
        assertEquals(localeManager.text("staff_notices.ticket_created", values).legacyText(), broadcast.legacyText());
        assertEveryRun(broadcast, TextClick.openUrl("https://panel.example.com/panel/tickets/SUPPORT-1"));
        for (TextRun run : broadcast.runs()) assertEquals("Lost items", run.hover().plainText());
    }

    @Test
    void aPardonIsRenderedFromItsFieldsInTheServerLocale() {
        FakePlatform platform = new FakePlatform();
        LocaleManager localeManager = new LocaleManager("de_DE");
        NotificationService service = service(platform, localeManager);
        Map<String, Object> data = new HashMap<>();
        data.put("issuer", "Admin");
        data.put("player", "Steve");
        data.put("typeName", "Cheating");

        service.processStaffNotification(new SyncResponse.StaffNotification(
                "pardon_P1", "PUNISHMENT_PARDONED", "Admin: pardoned Steve's Cheating", data, 1L));

        Map<String, Object> values = new HashMap<>();
        values.put("issuer", ChatText.value("Admin"));
        values.put("player", ChatText.value("Steve"));
        values.put("type", ChatText.value("Cheating"));
        assertEquals(localeManager.text("staff_notices.punishment_pardoned", values).legacyText(),
                platform.lastStaffTextBroadcast().legacyText());
    }

    private static void assertEveryRun(ChatText text, TextClick click) {
        assertFalse(text.runs().isEmpty());
        for (TextRun run : text.runs()) assertEquals(click, run.click());
    }

    private static NotificationService service(FakePlatform platform, LocaleManager localeManager) {
        return new NotificationService(
                platform,
                null,
                null,
                null,
                localeManager,
                PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()))),
                false
        );
    }
}
