package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.Freeze;
import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationState;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModerationStateSenderTest {
    private final List<ModerationStateEvent> sent = new ArrayList<>();
    private final AtomicBoolean pagesAccepted = new AtomicBoolean(true);
    private final AtomicBoolean connected = new AtomicBoolean(true);
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final ModerationStateSender sender = new ModerationStateSender(
            envelope -> connected.get() && sent.add(envelope.getModerationState()), pagesAccepted::get, logger);

    @Test
    void everyFrozenPlayerIsSentWhenTheHubReadsPages() {
        sender.publish(frozen(ModerationPages.PAGE_ENTRIES + 1));

        assertEquals(2, sent.size());
        assertEquals(1, sent.get(1).getFrozenCount());
        assertEquals(1, sent.get(1).getPage());
        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void aHubThatReadsNoPagesGetsTheFirstOnesAndTheConsoleSaysSoOnce() {
        pagesAccepted.set(false);

        sender.publish(frozen(ModerationPages.PAGE_ENTRIES + 1));
        sender.resend();

        assertEquals(2, sent.size());
        assertEquals(ModerationPages.PAGE_ENTRIES, sent.get(0).getFrozenCount());
        assertEquals(0, sent.get(0).getPageCount());
        assertEquals(1, logger.warnings().size());
    }

    @Test
    void aStatePublishedWhileDisconnectedIsSentOnTheNextConnection() {
        sender.resend();
        connected.set(false);
        sender.publish(frozen(3));
        assertTrue(sent.isEmpty());

        connected.set(true);
        sender.resend();

        assertEquals(3, sent.get(0).getFrozenCount());
    }

    @Test
    void theChoiceAboutVanishedDeathsTravelsAndAnOlderProxyHidesThem() {
        ModerationState announcing = new ModerationState(Collections.emptyMap(), Collections.emptyMap(), false);

        sender.publish(new ModerationSnapshot("epoch", 1, announcing));

        assertFalse(ModerationStateProtos.fromProto(sent.get(0)).getState().isVanishedDeathsHidden());
        ModerationStateEvent fromOlderProxy = ModerationStateEvent.newBuilder().setEpoch("epoch").setRevision(1).build();
        assertTrue(ModerationStateProtos.fromProto(fromOlderProxy).getState().isVanishedDeathsHidden());
    }

    private static ModerationSnapshot frozen(int players) {
        Map<UUID, Freeze> frozen = new LinkedHashMap<>();
        for (int index = 0; index < players; index++) frozen.put(UUID.randomUUID(), new Freeze(UUID.randomUUID(), index));
        return new ModerationSnapshot("epoch", 1, new ModerationState(frozen, Collections.emptyMap()));
    }
}
