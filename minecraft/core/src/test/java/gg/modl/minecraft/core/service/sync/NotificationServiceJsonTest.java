package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.connection.PanelUrl;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.NotificationAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class NotificationServiceJsonTest {
    @Test
    void anInvalidReportedNameOpensTheTicketAndKeepsTheHoverEscaped() {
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

        JsonObject link = JsonParser.parseString(platform.lastStaffJsonBroadcast())
                .getAsJsonObject()
                .getAsJsonArray("extra")
                .get(0)
                .getAsJsonObject();
        assertEquals("[New \"ticket\"\\notice\nnext]", link.get("text").getAsString());
        assertEquals("open_url", link.getAsJsonObject("clickEvent").get("action").getAsString());
        assertEquals("Report \"subject\"\\line\nnext\n\nFirst reply \"quoted\"\\line\nnext",
                link.getAsJsonObject("hoverEvent").get("value").getAsString());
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

        JsonObject link = JsonParser.parseString(platform.lastStaffJsonBroadcast())
                .getAsJsonObject()
                .getAsJsonArray("extra")
                .get(0)
                .getAsJsonObject();
        assertEquals("run_command", link.getAsJsonObject("clickEvent").get("action").getAsString());
        assertEquals("/target Steve", link.getAsJsonObject("clickEvent").get("value").getAsString());
        String targetHint = localeManager.getMessageWithRawValues("staff_notifications.click_to_target",
                Collections.singletonMap("player", "Steve"));
        assertEquals("Cheating\n\n" + targetHint, link.getAsJsonObject("hoverEvent").get("value").getAsString());
    }

    @Test
    void liveAndPendingDeliveriesUseTheSameTicketReplyTemplate() throws Exception {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        LocaleManager localeManager = new LocaleManager();
        CachedProfileRegistry registry = new CachedProfileRegistry();
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), localeManager, PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);
        SyncResponse.PlayerNotification notification = new SyncResponse.PlayerNotification(
                "reply-1", "Staff replied to your ticket", "TICKET_REPLY", playerUuid.toString(), null, 1L);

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

        assertEquals(localeManager.getMessage("notification.ticket_reply",
                Collections.singletonMap("message", "Staff replied to your ticket")), live);
        assertEquals(live, platform.sentMessages().get(1).message());
    }

    @Test
    void aWarningIsShownWithTheWarningMessageLiveAndAfterJoining() throws Exception {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        LocaleManager localeManager = new LocaleManager();
        CachedProfileRegistry registry = new CachedProfileRegistry();
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), localeManager, PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);
        Map<String, Object> data = new HashMap<>();
        data.put("issuer", "Moderator");
        data.put("reason", "&cspam <red>now");
        SyncResponse.PlayerNotification notification = new SyncResponse.PlayerNotification(
                "warning-1", "You have received a warning", NotificationService.WARNING_TYPE, playerUuid.toString(), data, 1L);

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
        String expected = localeManager.getMessage("warn.player_message", values)
                .replace("{reason}", "＆cspam <red>now");
        assertEquals(expected, platform.sentMessages().get(0).message());
        assertEquals(expected, platform.sentMessages().get(1).message());
        assertTrue(platform.sentJsonMessages().isEmpty());
    }

    @Test
    void aPlayerNotificationWithoutTargetIsNeitherDeliveredNorQueued() {
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(playerUuid, "Alex", true));
        CachedProfileRegistry registry = new CachedProfileRegistry();
        CachedProfile profile = registry.createProfile(playerUuid, PlayerConnection.of(new Object()));
        NotificationService service = new NotificationService(platform, TestHttpClients.connected(new AcknowledgingClient()),
                new Cache(registry), new RecordingPluginLogger(), new LocaleManager(), PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(registry)), false);

        service.processPlayerNotification(new SyncResponse.PlayerNotification(
                "broadcast-1", "Hello everyone", "TICKET_REPLY", "", null, 1L));
        service.processPlayerNotification(new SyncResponse.PlayerNotification(
                "broadcast-2", "Hello everyone", "TICKET_REPLY", null, null, 1L));

        assertTrue(platform.sentMessages().isEmpty());
        assertTrue(platform.sentJsonMessages().isEmpty());
        assertTrue(profile.getPendingNotifications().isEmpty());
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

        JsonObject click = JsonParser.parseString(platform.lastStaffJsonBroadcast())
                .getAsJsonObject()
                .getAsJsonArray("extra")
                .get(0)
                .getAsJsonObject()
                .getAsJsonObject("clickEvent");
        assertEquals("open_url", click.get("action").getAsString());
        assertEquals("https://panel.example.com/panel/tickets/CHAT-1", click.get("value").getAsString());
    }

    private static NotificationService service(FakePlatform platform, LocaleManager localeManager) {
        return new NotificationService(
                platform,
                null,
                null,
                null,
                localeManager,
                PanelUrl.of("https://panel.example.com"),
                new StaffAudiences(uuid -> true, new Cache(new CachedProfileRegistry())),
                false
        );
    }
}
