package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealtimeEndNoticeTest {
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final RealtimeEndNotice notice = new RealtimeEndNotice(logger);

    @Test
    void anEndedRealtimeSessionPrintsOneNoticeNamingTheReason() {
        notice.onTerminated(TerminationReason.DISABLED_BY_BACKEND);

        assertEquals(Collections.singletonList("[Realtime] The modl server ended live updates (realtime is disabled); "
                + "this server falls back to periodic sync until the plugin restarts."), logger.warnings());
    }

    @Test
    void aRejectedKeyIsLeftToTheLifecycleThatRetriesWithTheConfiguredKey() {
        notice.onTerminated(TerminationReason.CREDENTIALS_REJECTED);

        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void reconnectsAndDisconnectsPrintNothing() {
        notice.onConnected(true);
        notice.onDisconnected();
        notice.onResyncAdvised();
        notice.onReplaced();
        notice.onConnected(false);

        assertTrue(logger.warnings().isEmpty());
        assertTrue(logger.infos().isEmpty());
    }

    @Test
    void everyReasonHasADescription() {
        for (TerminationReason reason : TerminationReason.values()) {
            assertTrue(!reason.description().isEmpty() && !reason.description().endsWith("."), reason.name());
        }
    }
}
