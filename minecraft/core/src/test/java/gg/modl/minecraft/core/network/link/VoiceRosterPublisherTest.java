package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceRosterPublisherTest {
    private final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    private final List<VoiceMuteRosterEvent> sent = new ArrayList<>();
    private final AtomicBoolean accepted = new AtomicBoolean(true);
    private final AtomicLong now = new AtomicLong(1_000);
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final VoiceRosterPublisher publisher = new VoiceRosterPublisher(roster, envelope -> sent.add(envelope.getVoiceMuteRoster()),
            accepted::get, now::get, logger);

    @Test
    void nothingIsSentWhenTheHubDidNotAcceptTheVoiceTopic() {
        accepted.set(false);
        roster.mute(UUID.randomUUID(), VoiceMuteRoster.PERMANENT);

        publisher.connected();
        publisher.tick();

        assertTrue(sent.isEmpty());
    }

    @Test
    void aConnectSendsTheRosterAndATickSendsItAgainOnlyAfterAChangeOrTheSnapshotInterval() {
        UUID player = UUID.randomUUID();
        roster.mute(player, 90_000);

        publisher.connected();
        publisher.tick();
        assertEquals(1, sent.size());
        assertEquals(player.toString(), sent.get(0).getEntries(0).getMinecraftUuid());
        assertEquals(90_000, sent.get(0).getEntries(0).getUntilMs());

        roster.unmute(player);
        publisher.tick();
        assertEquals(2, sent.size());
        assertEquals(0, sent.get(1).getEntriesCount());
        assertTrue(sent.get(1).getRevision() > sent.get(0).getRevision());

        now.addAndGet(VoiceRosterPublisher.SNAPSHOT_MILLIS);
        publisher.tick();
        assertEquals(3, sent.size());
    }

    @Test
    void aLostRosterIsSentAgainWhenTheHubAsks() {
        publisher.connected();
        publisher.resend();
        publisher.tick();
        publisher.tick();

        assertEquals(2, sent.size());
    }

    @Test
    void aLargeRosterIsSplitIntoPagesThatShareOneRevision() {
        for (int index = 0; index < VoiceRosterPublisher.PAGE_SIZE + 1; index++) roster.mute(UUID.randomUUID(), VoiceMuteRoster.PERMANENT);

        publisher.connected();

        assertEquals(2, sent.size());
        assertEquals(sent.get(0).getRevision(), sent.get(1).getRevision());
        assertEquals(2, sent.get(1).getPageCount());
        assertEquals(1, sent.get(1).getPage());
        assertFalse(sent.get(0).getEntries(0).hasUntilMs());
    }

    @Test
    void expiredMutesAreLeftOutAndTheEpochStaysTheSameForThisStart() {
        roster.mute(UUID.randomUUID(), now.get());

        publisher.connected();
        publisher.disconnected();
        publisher.connected();

        assertEquals(0, sent.get(0).getEntriesCount());
        assertEquals(publisher.epoch(), sent.get(1).getEpoch());
    }

    @Test
    void moreMutesThanSixteenPagesHoldAreCutWithOneWarning() {
        for (int index = 0; index < VoiceRosterPublisher.MAX_ENTRIES + 3; index++) roster.mute(UUID.randomUUID(), VoiceMuteRoster.PERMANENT);

        publisher.connected();
        now.addAndGet(VoiceRosterPublisher.SNAPSHOT_MILLIS);
        publisher.tick();

        assertEquals(VoiceRosterPublisher.MAX_PAGES * 2, sent.size());
        assertEquals(1, logger.warnings().size());
    }
}
