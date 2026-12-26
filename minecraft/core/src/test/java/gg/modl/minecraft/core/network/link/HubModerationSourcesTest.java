package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationSnapshotListener;
import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubModerationSourcesTest {
    private static final long WINDOW = HubModerationSources.RETIRE_AFTER_MILLIS;

    private final List<String> events = new ArrayList<>();
    private final ManualScheduledExecutor scheduler = new ManualScheduledExecutor();
    private final HubModerationSources sources = new HubModerationSources(new RecordingModeration(), scheduler);

    @Test
    void aSourceTheHubNoLongerSendsIsRetiredAfterTheWindow() {
        heldFromAnEarlierConnection("proxy-old");

        sources.connected();
        sources.accept(state("proxy-new"));
        scheduler.advance(WINDOW - 1);
        assertEquals(Arrays.asList("up", "accept hub:proxy-new"), events);

        scheduler.advance(1);
        assertEquals(Arrays.asList("up", "accept hub:proxy-new", "retire hub:proxy-old"), events);
    }

    @Test
    void aSourceSentAgainWithinTheWindowStays() {
        heldFromAnEarlierConnection("proxy-1");

        sources.connected();
        sources.accept(state("proxy-2"));
        scheduler.advance(WINDOW - 1);
        sources.accept(state("proxy-1"));
        scheduler.advance(WINDOW * 2);

        assertEquals(Arrays.asList("up", "accept hub:proxy-2", "accept hub:proxy-1"), events);
    }

    @Test
    void nothingIsRetiredWhileNoCoreHasSentItsState() {
        heldFromAnEarlierConnection("proxy-1");

        sources.connected();
        scheduler.advance(WINDOW * 5);

        assertEquals(Collections.singletonList("up"), events);
    }

    @Test
    void aLostConnectionStopsTheWindowAndTheNextOneStartsItAgain() {
        heldFromAnEarlierConnection("proxy-old");

        sources.connected();
        sources.accept(state("proxy-new"));
        sources.disconnected();
        assertEquals(0, scheduler.queued());
        scheduler.advance(WINDOW * 5);
        assertTrue(retired().isEmpty());

        sources.connected();
        sources.accept(state("proxy-new"));
        scheduler.advance(WINDOW);
        assertEquals(Collections.singletonList("retire hub:proxy-old"), retired());
    }

    @Test
    void aSourceTheHubRetiredIsNotRetiredAgain() {
        heldFromAnEarlierConnection("proxy-old");

        sources.connected();
        sources.accept(state("proxy-new"));
        sources.accept(ModerationStateEvent.newBuilder().setSourceInstanceId("proxy-old").setRetired(true).build());
        scheduler.advance(WINDOW);

        assertEquals(Collections.singletonList("retire hub:proxy-old"), retired());
    }

    @Test
    void aSourceWhoseFirstPageArrivedStays() {
        heldFromAnEarlierConnection("proxy-1");

        sources.connected();
        sources.accept(state("proxy-1").toBuilder().setRevision(2).setPageCount(2).build());
        scheduler.advance(WINDOW);

        assertEquals(Collections.singletonList("up"), events);
    }

    @Test
    void aLinkThatEndedForGoodRetiresEverythingItHeldAndStopsTheWindow() {
        heldFromAnEarlierConnection("proxy-old");
        sources.connected();
        sources.accept(state("proxy-new"));
        events.clear();

        sources.ended();
        scheduler.advance(WINDOW * 2);

        assertEquals(new HashSet<>(Arrays.asList("retire hub:proxy-old", "retire hub:proxy-new")), new HashSet<>(retired()));
        assertEquals(3, events.size());
        assertEquals("down", events.get(2));
        assertEquals(0, scheduler.queued());
    }

    private void heldFromAnEarlierConnection(String instanceId) {
        sources.connected();
        sources.accept(state(instanceId));
        sources.disconnected();
        assertEquals(Arrays.asList("up", "accept hub:" + instanceId, "down"), events);
        events.clear();
    }

    private List<String> retired() {
        List<String> retired = new ArrayList<>();
        for (String event : events) {
            if (event.startsWith("retire ")) retired.add(event);
        }
        return retired;
    }

    private static ModerationStateEvent state(String instanceId) {
        return ModerationStateEvent.newBuilder().setSourceInstanceId(instanceId).setEpoch("e").setRevision(1).build();
    }

    private final class RecordingModeration implements ModerationSnapshotListener {
        @Override
        public void accept(String sourceId, ModerationSnapshot snapshot) {
            events.add("accept " + sourceId);
        }

        @Override
        public void retire(String sourceId) {
            events.add("retire " + sourceId);
        }

        @Override
        public void linkUp() {
            events.add("up");
        }

        @Override
        public void linkDown() {
            events.add("down");
        }
    }
}
