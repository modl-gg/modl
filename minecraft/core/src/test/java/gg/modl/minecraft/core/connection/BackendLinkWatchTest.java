package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendLinkWatchTest {
    private static final String URL = "http://modl:8080";
    private static final String LOST = "Lost the connection to the modl server at http://modl:8080; reconnecting.";
    private static final String RESTORED = "Connected to the modl server at http://modl:8080.";

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final AtomicLong clock = new AtomicLong(1_000);
    private final BackendLinkWatch watch = new BackendLinkWatch(logger, () -> URL, clock::get);

    @Test
    void aRealtimeOutageLongerThanTheGraceIsAnnouncedOnceAndItsEndOnce() {
        watch.onConnected(true);

        watch.onDisconnected();
        clock.addAndGet(BackendLinkWatch.REALTIME_GRACE_MILLIS - 1);
        watch.onDisconnected();
        assertTrue(logger.warnings().isEmpty());

        clock.addAndGet(1);
        watch.onDisconnected();
        clock.addAndGet(30_000);
        watch.onDisconnected();
        assertEquals(Collections.singletonList(LOST), logger.warnings());

        watch.onConnected(false);
        watch.onConnected(false);
        assertEquals(Collections.singletonList(RESTORED), logger.infos());
    }

    @Test
    void aShortRealtimeDropPrintsNothing() {
        watch.onConnected(true);

        watch.onDisconnected();
        clock.addAndGet(3_000);
        watch.onDisconnected();
        watch.onConnected(false);
        clock.addAndGet(BackendLinkWatch.REALTIME_GRACE_MILLIS);
        watch.onDisconnected();

        assertTrue(logger.warnings().isEmpty());
        assertTrue(logger.infos().isEmpty());
    }

    @Test
    void realtimeAttemptsBeforeTheFirstConnectionDoNotCountAsALostConnection() {

        watch.onDisconnected();
        clock.addAndGet(60_000);
        watch.onDisconnected();

        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void realtimeClosesThatRefuseThisPluginVersionAreNotALostConnection() {
        watch.onConnected(true);

        watch.onDisconnected();
        clock.addAndGet(2_000);
        watch.refused();
        watch.onDisconnected();
        clock.addAndGet(60_000);
        watch.refused();
        watch.onDisconnected();
        watch.onConnected(false);

        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
        assertTrue(logger.infos().isEmpty(), logger.infos().toString());
    }

    @Test
    void aRefusalAfterAnAnnouncedOutageSaysTheServerIsReachedAgain() {
        watch.onConnected(true);
        watch.onDisconnected();
        clock.addAndGet(BackendLinkWatch.REALTIME_GRACE_MILLIS);
        watch.onDisconnected();

        watch.refused();

        assertEquals(Collections.singletonList(LOST), logger.warnings());
        assertEquals(Collections.singletonList(RESTORED), logger.infos());
    }

    @Test
    void afterARefusalSyncOutcomesDecideTheLink() {
        watch.onConnected(true);
        watch.refused();

        watch.unreachable();
        watch.answered();

        assertEquals(Collections.singletonList(LOST), logger.warnings());
        assertEquals(Collections.singletonList(RESTORED), logger.infos());
    }

    @Test
    void syncOutcomesAreIgnoredWhileRealtimeOwnsTheLink() {
        watch.onConnected(true);

        watch.unreachable();
        watch.unreachable();

        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void withoutRealtimeTheFirstUnreachableSyncIsAnnouncedAndTheNextAnswerEndsIt() {
        watch.unreachable();
        watch.unreachable();
        assertEquals(Collections.singletonList(LOST), logger.warnings());

        watch.answered();
        watch.answered();
        assertEquals(Collections.singletonList(RESTORED), logger.infos());
    }

    @Test
    void anEndedRealtimeSessionHandsTheLinkToSync() {
        watch.onConnected(true);
        watch.onTerminated(TerminationReason.DISABLED_BY_BACKEND);

        watch.unreachable();

        assertEquals(Collections.singletonList(LOST), logger.warnings());
    }

    @Test
    void realtimeResumedAfterARejectedKeyOwnsTheLinkAgain() {
        watch.onConnected(true);
        watch.onTerminated(TerminationReason.CREDENTIALS_REJECTED);
        watch.onConnected(false);

        watch.unreachable();

        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void aStoppedWatchStaysQuiet() {
        watch.stop();

        watch.unreachable();
        watch.answered();

        assertTrue(logger.warnings().isEmpty());
        assertTrue(logger.infos().isEmpty());
    }

    @Test
    void onlyFailuresWithoutAnAnswerFromModlCountAsUnreachable() {
        assertTrue(BackendReachability.isUnreachable(new TimeoutException()));
        assertTrue(BackendReachability.isUnreachable(new PanelUnavailableException("/sync", -1, "unreachable")));
        assertTrue(BackendReachability.isUnreachable(new PanelUnavailableException("/sync", 502, "bad gateway")));
        assertFalse(BackendReachability.isUnreachable(new PanelUnavailableException("/sync", 503, "moving", "DATABASE_MOVING")));
        assertFalse(BackendReachability.isUnreachable(new IllegalStateException("bad response")));
    }
}
