package gg.modl.minecraft.core.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.NotificationAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestNotifications;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNotificationDedupeTest {
    private static final AbstractPlayer ALEX = new AbstractPlayer(UUID.randomUUID(), "Alex", true);
    private static final AbstractPlayer STEVE = new AbstractPlayer(UUID.randomUUID(), "Steve", true);

    private final FakePlatform platform = new FakePlatform();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final AcknowledgingClient client = new AcknowledgingClient();
    private final ManualScheduledExecutor scheduler = new ManualScheduledExecutor();
    private final NotificationService service = new NotificationService(platform, TestHttpClients.connected(client), cache,
            new RecordingPluginLogger(), new LocaleManager(), PanelUrl.of("https://panel.example.com"),
            new StaffAudiences(uuid -> true, cache), "target", false);

    @Test
    void aNoticePushedAndDeliveredAtTheJoinIsShownOnceAndAcknowledgedTwice() {
        platform.register(ALEX);
        service.setExecutor(scheduler);
        CachedProfile profile = registry.createProfile(ALEX.getUuid(), PlayerConnection.of(new Object()));
        profile.addNotification(notice(ALEX));

        service.processPlayerNotifications(Collections.singletonList(notice(ALEX)));
        service.deliverPendingNotifications(ALEX.getUuid());
        scheduler.advance(NotificationService.NOTIFICATION_INITIAL_DELAY_MS);
        scheduler.advance(NotificationService.NOTIFICATION_INITIAL_DELAY_MS);

        assertEquals(1, platform.sentTexts().size());
        assertEquals(Arrays.asList("n-1", "n-1"), client.acknowledged);
        assertTrue(profile.getPendingNotifications().isEmpty());
    }

    @Test
    void aNoticeThatIsPushedAgainIsShownOnce() {
        platform.register(ALEX);

        service.processPlayerNotifications(Collections.singletonList(notice(ALEX)));
        service.processPlayerNotifications(Collections.singletonList(notice(ALEX)));

        assertEquals(1, platform.sentTexts().size());
    }

    @Test
    void whatOneSyncShowsAPlayerIsAcknowledgedTogether() {
        platform.register(ALEX).register(STEVE);

        service.processPlayerNotifications(Arrays.asList(notice("n-1", ALEX), notice("n-1", STEVE), notice("n-2", ALEX)));

        assertEquals(Arrays.asList(Arrays.asList("n-1", "n-2"), Collections.singletonList("n-1")), client.requests);
    }

    @Test
    void aNoticeForAnOfflinePlayerIsStillShownLater() {
        service.processPlayerNotifications(Collections.singletonList(notice(ALEX)));
        assertTrue(client.acknowledged.isEmpty());

        platform.register(ALEX);
        service.processPlayerNotifications(Collections.singletonList(notice(ALEX)));

        assertEquals(1, platform.sentTexts().size());
        assertEquals(Collections.singletonList("n-1"), client.acknowledged);
    }

    @Test
    void theSameNoticeReachesEveryPlayerItIsFor() {
        platform.register(ALEX).register(STEVE);

        service.processPlayerNotifications(Collections.singletonList(notice(ALEX)));
        service.processPlayerNotifications(Collections.singletonList(notice(STEVE)));

        assertEquals(2, platform.sentTexts().size());
    }

    private static SyncResponse.PlayerNotification notice(AbstractPlayer player) {
        return notice("n-1", player);
    }

    private static SyncResponse.PlayerNotification notice(String id, AbstractPlayer player) {
        return TestNotifications.player(id, "Hello", "NOTICE", player.getUuid().toString(), null);
    }

    private static final class AcknowledgingClient extends FakeModlHttpClient {
        private final List<String> acknowledged = new ArrayList<>();
        private final List<List<String>> requests = new ArrayList<>();

        @Override
        public CompletableFuture<Void> acknowledgeNotifications(NotificationAcknowledgeRequest request) {
            acknowledged.addAll(request.getNotificationIds());
            requests.add(request.getNotificationIds());
            return CompletableFuture.completedFuture(null);
        }
    }
}
