package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemberLinkNoticesTest {
    private static final String URL = "https://panel.example";
    private static final long LOST_DELAY = MemberLinkNotices.LOST_NOTICE_DELAY_MILLIS;
    private static final long RECONNECT_BACKOFF = 30_000;

    private final ManualScheduledExecutor scheduler = new ManualScheduledExecutor();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final MemberLinkNotices notices = new MemberLinkNotices(scheduler, logger, URL, "lobby", "lobby");

    @Test
    void theConsoleLinesNameTheServerAndTheFix() {
        assertEquals("[network] Connected to the modl network at https://panel.example as lobby.",
                MemberLinkNotices.connectedNotice(URL, "lobby"));
        assertEquals("[network] Connected to the modl network at https://panel.example.",
                MemberLinkNotices.connectedNotice(URL, ""));
        assertEquals("[network] Another server connected to the modl network as lobby with this server key, so this server was "
                + "disconnected; reconnecting in 60 seconds. Give every server its own key "
                + "(Panel > Settings > General > Minecraft servers > Add server).", MemberLinkNotices.replacedNotice("lobby"));
        assertEquals("[network] This server's key is named lobby, but server-name in server-features.yml is survival. "
                + "The modl network knows this server as lobby; use a key named after this server's name in the proxy config "
                + "and set server-name to the same name.", MemberLinkNotices.nameMismatchNotice("lobby", "survival"));
    }

    @Test
    void theLinesNameTheServerByItsKeyNotByItsServerName() {
        MemberLinkNotices borrowedKey = new MemberLinkNotices(scheduler, logger, URL, "lobby", "survival");

        borrowedKey.start();
        borrowedKey.connected();
        scheduler.runDue();
        borrowedKey.replaced();
        scheduler.runDue();

        assertEquals(Collections.singletonList(MemberLinkNotices.connectedNotice(URL, "lobby")), logger.infos());
        assertEquals(Arrays.asList(MemberLinkNotices.nameMismatchNotice("lobby", "survival"),
                MemberLinkNotices.replacedNotice("lobby")), logger.warnings());
    }

    @Test
    void aServerNameThatMatchesTheKeyIgnoringCaseOrIsUnsetPrintsNoMismatch() {
        new MemberLinkNotices(scheduler, logger, URL, "Lobby", "lobby").start();
        new MemberLinkNotices(scheduler, logger, URL, "lobby", "").start();
        new MemberLinkNotices(scheduler, logger, URL, null, "survival").start();
        scheduler.runDue();

        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void withoutAServerKeyTheNetworkKnowsTheServerByItsServerName() {
        MemberLinkNotices instanceKey = new MemberLinkNotices(scheduler, logger, URL, null, "survival");

        instanceKey.start();
        instanceKey.connected();
        scheduler.runDue();
        instanceKey.replaced();
        scheduler.runDue();

        assertEquals(Collections.singletonList(MemberLinkNotices.connectedNotice(URL, "survival")), logger.infos());
        assertEquals(Collections.singletonList(MemberLinkNotices.replacedNotice("survival")), logger.warnings());
    }

    @Test
    void anEmptyKeyNameCountsAsNoKey() {
        MemberLinkNotices unnamed = new MemberLinkNotices(scheduler, logger, URL, "", "");

        unnamed.start();
        unnamed.connected();
        scheduler.runDue();

        assertEquals(Collections.singletonList("[network] Connected to the modl network at https://panel.example."), logger.infos());
        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void aLinkThatNeverConnectedPrintsOnlyTheWebsocketNotice() {
        notices.start();
        for (int attempt = 0; attempt < 5; attempt++) {
            notices.disconnected();
            scheduler.advance(RECONNECT_BACKOFF);
        }

        assertEquals(Collections.singletonList(MemberLinkNotices.websocketNotice(URL, "no answer within 15 seconds")),
                logger.warnings());
        assertTrue(logger.infos().isEmpty());
    }

    @Test
    void anOutagePrintsTheLostNoticeOnceUntilTheNextConnection() {
        notices.start();
        notices.connected();
        scheduler.runDue();
        for (int attempt = 0; attempt < 5; attempt++) {
            notices.disconnected();
            scheduler.advance(RECONNECT_BACKOFF);
        }

        assertEquals(Collections.singletonList(MemberLinkNotices.lostNotice()), logger.warnings());

        notices.connected();
        scheduler.runDue();
        notices.disconnected();
        scheduler.advance(LOST_DELAY);

        String connected = MemberLinkNotices.connectedNotice(URL, "lobby");
        assertEquals(Arrays.asList(connected, connected), logger.infos());
        assertEquals(Arrays.asList(MemberLinkNotices.lostNotice(), MemberLinkNotices.lostNotice()), logger.warnings());
    }

    @Test
    void aReconnectWithinTheDelayPrintsNoLostNotice() {
        notices.start();
        notices.connected();
        scheduler.runDue();
        notices.disconnected();
        scheduler.advance(LOST_DELAY - 1);
        notices.connected();
        scheduler.advance(LOST_DELAY * 2);

        assertTrue(logger.warnings().isEmpty());
        assertEquals(Collections.singletonList(MemberLinkNotices.connectedNotice(URL, "lobby")), logger.infos());
    }

    @Test
    void callbacksFromTheWebsocketThreadRunInOrderOnTheScheduler() throws InterruptedException {
        notices.start();
        scheduler.runDue();
        Thread websocket = new Thread(() -> {
            notices.connected();
            notices.disconnected();
            notices.connected();
        });
        websocket.start();
        websocket.join();

        assertTrue(logger.infos().isEmpty());

        scheduler.advance(LOST_DELAY * 2);

        assertEquals(Collections.singletonList(MemberLinkNotices.connectedNotice(URL, "lobby")), logger.infos());
        assertTrue(logger.warnings().isEmpty());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aReplacedSessionPrintsOnlyTheReplacedNoticeAndTheNextConnectionIsAnnounced() {
        notices.start();
        notices.connected();
        scheduler.runDue();
        notices.disconnected();
        notices.replaced();
        scheduler.advance(LOST_DELAY * 2);

        assertEquals(Collections.singletonList(MemberLinkNotices.replacedNotice("lobby")), logger.warnings());

        notices.connected();
        scheduler.runDue();

        String connected = MemberLinkNotices.connectedNotice(URL, "lobby");
        assertEquals(Arrays.asList(connected, connected), logger.infos());
    }

    @Test
    void aStoppedLinkPrintsNothingMore() {
        notices.start();
        notices.connected();
        scheduler.runDue();
        notices.disconnected();
        scheduler.runDue();
        notices.stop();
        notices.connected();
        scheduler.advance(LOST_DELAY * 3);

        assertTrue(logger.warnings().isEmpty());
        assertEquals(Collections.singletonList(MemberLinkNotices.connectedNotice(URL, "lobby")), logger.infos());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aStopWithBothNoticesPendingPrintsNeither() {
        notices.connected();
        notices.start();
        notices.disconnected();
        scheduler.runDue();
        assertEquals(2, scheduler.queued());

        notices.stop();
        scheduler.advance(MemberLinkNotices.FIRST_CONNECT_NOTICE_DELAY_MILLIS * 2);

        assertTrue(logger.warnings().isEmpty());
        assertEquals(0, scheduler.queued());
    }

    @Test
    void aStopAfterTheSchedulerEndedStillCancelsThePendingNotices() {
        notices.start();
        scheduler.runDue();
        scheduler.shutdown();

        notices.stop();
        scheduler.advance(MemberLinkNotices.FIRST_CONNECT_NOTICE_DELAY_MILLIS * 2);

        assertTrue(logger.warnings().isEmpty());
        assertEquals(0, scheduler.queued());
    }
}
